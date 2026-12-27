#!/usr/bin/env python3
"""Interactive `acli setup` menu smoke test driven through a real PTY.

Usage: python3 setup-menu-smoke.py /absolute/path/to/bin/acli

Verifies the guided menu works without a terminal dependency:
- create-new-project flow via prompts (selections, preview, confirm y)
- cancel path writes nothing
- re-run reconfiguration removes a selection safely
- extended state-management option selection/switch (`orbit` add, `orbit` -> `molecule`)
- backend option flows (`firebase` add, `firebase` -> `supabase` switch, backend remove to `none`)
- non-TTY invocation refuses instead of prompting
"""

import os
import pty
import re
import select
import shutil
import subprocess
import sys
import tempfile
import time

ANSI = re.compile(r"\x1b\[[0-9;]*m")


def strip_ansi(text):
    return ANSI.sub("", text)


def run_pty(cli, args, steps, timeout=180):
    env = dict(os.environ)
    env.setdefault("TERM", "xterm-256color")
    pid, fd = pty.fork()
    if pid == 0:
        os.execve(cli, [cli] + args, env)
    buffer = ""
    sent = 0
    deadline = time.time() + timeout
    try:
        while time.time() < deadline:
            ready, _, _ = select.select([fd], [], [], 1)
            if not ready:
                continue
            try:
                chunk = os.read(fd, 4096)
            except OSError:
                break
            if not chunk:
                break
            buffer += chunk.decode(errors="replace")
            if sent < len(steps) and steps[sent][0] in strip_ansi(buffer):
                os.write(fd, steps[sent][1])
                sent += 1
    finally:
        try:
            os.close(fd)
        except OSError:
            pass
    _, status = os.waitpid(pid, 0)
    exit_code = os.waitstatus_to_exitcode(status) if hasattr(os, "waitstatus_to_exitcode") else (status >> 8)
    return exit_code, strip_ansi(buffer).replace("\r", ""), sent


def read(path):
    with open(path, encoding="utf-8") as handle:
        return handle.read()


def main():
    if len(sys.argv) != 2:
        print("usage: setup-menu-smoke.py /absolute/path/to/bin/acli", file=sys.stderr)
        return 2
    cli = os.path.abspath(sys.argv[1])
    if not os.path.isfile(cli):
        print(f"CLI not found: {cli}", file=sys.stderr)
        return 2
    work = tempfile.mkdtemp(prefix="acli-menu-smoke-")
    try:
        target = os.path.join(work, "InteractiveApp")
        create_steps = [
            ("Project name", b"InteractiveApp\n"),
            ("Package [default", b"com.example.menu\n"),
            ("Application ID [default", b"\n"),
            ("Language [default", b"\n"),
            ("UI toolkit [default", b"\n"),
            ("Database (none, room, datastore)", b"2\n"),
            ("Networking (none, retrofit, ktor)", b"2\n"),
            ("Dependency injection (none, hilt, koin)", b"2\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"2\n"),
            ("Backend (none, firebase, supabase)", b"\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], create_steps)
        assert code == 0, f"create flow exited {code}:\n{out[-2000:]}"
        assert sent == len(create_steps), f"answered {sent}/{len(create_steps)} prompts:\n{out[-2000:]}"
        assert "Mode: create" in out, out[-2000:]
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=viewmodel, backend=none" in out, out[-2000:]
        assert "Applied " in out, out[-2000:]
        config = read(os.path.join(target, "acli.yaml"))
        for expected in (
            "version: 4",
            "structure:",
            "database: room",
            "networking: retrofit",
            "di: hilt",
            "stateManagement: viewmodel",
            "backend: none",
        ):
            assert expected in config, f"acli.yaml missing {expected!r}:\n{config}"
        for relative in (
            "app/src/main/kotlin/com/example/menu/data/local/AppDatabase.kt",
            "app/src/main/kotlin/com/example/menu/data/remote/ApiClient.kt",
            "app/src/main/kotlin/com/example/menu/AppApplication.kt",
            "app/src/main/kotlin/com/example/menu/presentation/AppViewModel.kt",
        ):
            assert os.path.isfile(os.path.join(target, relative)), f"missing {relative}"
        print("interactive create + setup selections: PASS")

        view_model = os.path.join(target, "app/src/main/kotlin/com/example/menu/presentation/AppViewModel.kt")
        cancel_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"1\n"),
            ("Backend (none, firebase, supabase)", b"\n"),
            ("Apply these setup changes?", b"n\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], cancel_steps)
        assert code == 0 and sent == len(cancel_steps), f"cancel flow answered {sent}:\n{out[-2000:]}"
        assert "Mode: reconfigure" in out, out[-2000:]
        assert "Setup cancelled; no changes were written" in out, out[-2000:]
        assert os.path.isfile(view_model), "cancel flow deleted AppViewModel.kt"
        assert "stateManagement: viewmodel" in read(os.path.join(target, "acli.yaml")), "cancel flow changed acli.yaml"
        print("interactive reconfigure cancel (no writes): PASS")

        apply_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"1\n"),
            ("Backend (none, firebase, supabase)", b"\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], apply_steps)
        assert code == 0 and sent == len(apply_steps), f"reconfigure flow answered {sent}:\n{out[-2000:]}"
        assert "Mode: reconfigure" in out, out[-2000:]
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=none, backend=none" in out, out[-2000:]
        assert not os.path.exists(view_model), "reconfigure flow kept AppViewModel.kt"
        assert "stateManagement: none" in read(os.path.join(target, "acli.yaml")), "reconfigure flow did not update acli.yaml"
        print("interactive reconfigure apply (remove selection): PASS")

        orbit_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"3\n"),
            ("Backend (none, firebase, supabase)", b"\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], orbit_steps)
        assert code == 0 and sent == len(orbit_steps), f"orbit add flow answered {sent}:\n{out[-2000:]}"
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=orbit, backend=none" in out, out[-2000:]
        assert "stateManagement: orbit" in read(os.path.join(target, "acli.yaml")), "orbit add flow did not update acli.yaml"
        presentation = os.path.join(target, "app/src/main/kotlin/com/example/menu/presentation")
        assert os.path.isfile(os.path.join(presentation, "AppOrbitViewModel.kt")), "missing AppOrbitViewModel.kt"
        assert not os.path.exists(os.path.join(presentation, "AppViewModel.kt")), "orbit add flow kept AppViewModel.kt"
        print("interactive reconfigure (extended option orbit add): PASS")

        molecule_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"4\n"),
            ("Backend (none, firebase, supabase)", b"\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], molecule_steps)
        assert code == 0 and sent == len(molecule_steps), f"molecule switch flow answered {sent}:\n{out[-2000:]}"
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=molecule, backend=none" in out, out[-2000:]
        assert "stateManagement: molecule" in read(os.path.join(target, "acli.yaml")), "molecule switch flow did not update acli.yaml"
        assert os.path.isfile(os.path.join(presentation, "AppPresenter.kt")), "missing AppPresenter.kt"
        assert not os.path.exists(os.path.join(presentation, "AppOrbitViewModel.kt")), "molecule switch flow kept AppOrbitViewModel.kt"
        print("interactive reconfigure (switch orbit -> molecule): PASS")

        backend_dir = os.path.join(target, "app/src/main/kotlin/com/example/menu/data/backend")
        firebase_provider = os.path.join(backend_dir, "FirebaseProvider.kt")
        firebase_repository = os.path.join(backend_dir, "FirebaseSampleRepository.kt")
        supabase_provider = os.path.join(backend_dir, "SupabaseProvider.kt")
        supabase_repository = os.path.join(backend_dir, "SupabaseSampleRepository.kt")

        firebase_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"\n"),
            ("Backend (none, firebase, supabase)", b"2\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], firebase_steps)
        assert code == 0 and sent == len(firebase_steps), f"firebase add flow answered {sent}:\n{out[-2000:]}"
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=molecule, backend=firebase" in out, out[-2000:]
        assert "backend: firebase" in read(os.path.join(target, "acli.yaml")), "firebase add flow did not update acli.yaml"
        assert os.path.isfile(firebase_provider), "missing FirebaseProvider.kt"
        assert os.path.isfile(firebase_repository), "missing FirebaseSampleRepository.kt"
        assert "Firebase selected: add your Firebase console google-services.json to app/google-services.json." in out, out[-2000:]
        print("interactive reconfigure (backend add firebase): PASS")

        supabase_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"\n"),
            ("Backend (none, firebase, supabase)", b"3\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], supabase_steps)
        assert code == 0 and sent == len(supabase_steps), f"supabase switch flow answered {sent}:\n{out[-2000:]}"
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=molecule, backend=supabase" in out, out[-2000:]
        assert "backend: supabase" in read(os.path.join(target, "acli.yaml")), "supabase switch flow did not update acli.yaml"
        assert os.path.isfile(supabase_provider), "missing SupabaseProvider.kt"
        assert os.path.isfile(supabase_repository), "missing SupabaseSampleRepository.kt"
        assert not os.path.exists(firebase_provider), "supabase switch flow kept FirebaseProvider.kt"
        assert not os.path.exists(firebase_repository), "supabase switch flow kept FirebaseSampleRepository.kt"
        assert "Supabase selected: add supabase.url and supabase.anonKey to gitignored local.properties." in out, out[-2000:]
        print("interactive reconfigure (switch firebase -> supabase): PASS")

        backend_remove_steps = [
            ("Database (none, room, datastore)", b"\n"),
            ("Networking (none, retrofit, ktor)", b"\n"),
            ("Dependency injection (none, hilt, koin)", b"\n"),
            ("State management (none, viewmodel, orbit, molecule, ballast)", b"\n"),
            ("Backend (none, firebase, supabase)", b"1\n"),
            ("Apply these setup changes?", b"y\n"),
        ]
        code, out, sent = run_pty(cli, ["setup", target], backend_remove_steps)
        assert code == 0 and sent == len(backend_remove_steps), f"backend remove flow answered {sent}:\n{out[-2000:]}"
        assert "Selected structure: database=room, networking=retrofit, di=hilt, stateManagement=molecule, backend=none" in out, out[-2000:]
        assert "backend: none" in read(os.path.join(target, "acli.yaml")), "backend remove flow did not update acli.yaml"
        assert not os.path.exists(supabase_provider), "backend remove flow kept SupabaseProvider.kt"
        assert not os.path.exists(supabase_repository), "backend remove flow kept SupabaseSampleRepository.kt"
        print("interactive reconfigure (backend remove): PASS")

        refused = subprocess.run(
            [cli, "setup", os.path.join(work, "NoTty")],
            stdin=subprocess.DEVNULL,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            check=False,
        )
        assert refused.returncode == 2, f"expected exit 2 for non-TTY setup, got {refused.returncode}: {refused.stdout}"
        assert "Non-interactive setup requires explicit selection flags" in refused.stdout, refused.stdout
        print("non-TTY setup refusal (exit 2, no prompts): PASS")
        print("Interactive setup menu smoke passed.")
        return 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
