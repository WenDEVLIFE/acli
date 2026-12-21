# ACLI Task Tracker

This file is the **operational task tracker** for ACLI. It holds concrete, actionable tasks with IDs, checkboxes, dependencies, and evidence of completion.

- For strategic phases, outcomes, and exit criteria, see [docs/roadmap.md](docs/roadmap.md).
- For requirement statements (`FR-*`, `NFR-*`), see [docs/requirements.md](docs/requirements.md).
- For the verified project state, see [README.md](README.md).

**Rules for this tracker:**

- A task may be checked `[x]` **only when its acceptance criteria are met and evidence is recorded** (files, commands run, observed results). Partial work stays `[ ]` with a note in "In Progress".
- IDs are permanent and unique (`ACLI-001`, `ACLI-002`, ...). Do not renumber completed tasks.
- Completed tasks are preserved as history; do not delete them.
- Proposed or planned libraries (Clikt, Mordant, kotlinx.serialization, YAML, KotlinPoet, Mustache) are not approved dependencies until the relevant approval task accepts the choice and a task adds them with justification (for the CLI stack, ACLI-014 reviews ADR-001 before ACLI-003).

## Project Status

| Field | Value |
| --- | --- |
| Project | ACLI — Android Command Line Interface |
| Repository | `acli` (`https://github.com/WenDEVLIFE/acli.git`) |
| Phase | Phase 1 — Foundation (in progress) |
| Usable as a CLI? | No — no ACLI commands exist |
| Build | Gradle build succeeds via wrapper (`gradlew.bat build`, `:test NO-SOURCE`) |
| Tests | **Zero tests**; test task is `NO-SOURCE` |
| CLI runtime | Not bootstrapped (`Main.kt` is the default Kotlin template; no Clikt/Mordant; no `application` plugin) |
| CI | Not configured (no `.github/` workflows) |
| License | No `LICENSE` file exists yet |
| Documentation baseline | Established (this documentation set) |

## Current Development Phase

**Phase 1 — Foundation (in progress).**

The repository currently contains only the initial foundation:

- A Kotlin/JVM Gradle project scaffold (`kotlin("jvm") version "2.4.10"`, JVM toolchain 21, Maven Central, `kotlin("test")` with JUnit Platform).
- The Gradle Wrapper pinned to Gradle `9.3.0`.
- The default template entry point `src/main/kotlin/Main.kt` (prints a greeting and a small loop; it is **not** an ACLI CLI).
- This initial engineering documentation baseline.

What is **not** present yet: CLI dependencies, `application` plugin, any ACLI command, test sources, CI, dependency management, Android support, code generation, architecture modules, or a license.

Exit criteria for Phase 1 are defined in [docs/roadmap.md](docs/roadmap.md). The next tasks are the high-priority items below.

## High Priority Tasks

- [ ] **ACLI-014 — Review and accept the CLI technology decision (ADR-001)**
  - **Goal:** Resolve the Proposed status of [ADR-001](docs/decisions/ADR-001-cli-technology.md) so CLI runtime work can proceed on an approved dependency set.
  - **Depends on:** Nothing; decision task.
  - **Scope hints:** Review the ADR in the context of the planned command surface and Kotlin/JVM foundation; record the final CLI dependency list (Clikt, Mordant, and any related libraries). This is a review/decision task only.
  - **Acceptance criteria:**
    - ADR-001 is reviewed and its status is updated to Accepted or superseded (or explicitly rejected with the alternative decision recorded).
    - The final decision on Clikt, Mordant, and the CLI dependency list is recorded, including exact coordinates and versions if decided.
    - No dependencies are added by this task.
    - Related docs (including this tracker, README status, and build-system docs) reflect the decision.

- [ ] **ACLI-003 — Bootstrap CLI runtime and entry point**
  - **Goal:** Replace the template entry point with a real ACLI CLI runtime built on the approved CLI stack.
  - **Depends on:** ACLI-014 (ADR-001 review and approval of the CLI runtime dependency list — Clikt, Mordant, and any related additions). Coordinate with ACLI-007 on command/application boundaries and with ACLI-010 if the version catalog exists by then.
  - **Scope hints:** Apply the Gradle `application` plugin and configure the ACLI main class; add approved CLI dependencies; create the `acli` root command wired to a Mordant terminal; remove or replace the template `Main.kt` behavior. Do not add Android Gradle Plugin or engine features here.
  - **Acceptance criteria:**
    - `application` plugin and main class are configured so the CLI entry point can be launched through Gradle/distribution tasks.
    - Approved CLI dependencies are declared in the build (with justification in the task notes or commit).
    - The root `acli` command exists with a placeholder behavior if no subcommands are ready; no template "Hello, Kotlin!" output remains as the entry point.
    - `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) succeeds, with the command and outcome recorded as evidence.
    - `README.md` and relevant docs no longer describe the entry point as a template only; verification notes are added here.

- [ ] **ACLI-004 — Implement CLI help command**
  - **Goal:** Users can discover ACLI and its commands through `acli --help` and command-level help.
  - **Depends on:** ACLI-003.
  - **Acceptance criteria:**
    - `acli --help` (and the short help option if supported) prints usage, description, and available commands/options, and exits with the success code.
    - Each registered command exposes its own help output.
    - Automated CLI tests cover help output for the root command and at least one subcommand.
    - Tests are executed via the Gradle Wrapper and recorded as evidence (not just configured).

- [ ] **ACLI-005 — Implement version command**
  - **Goal:** Users can query the ACLI version with `acli --version`.
  - **Depends on:** ACLI-003.
  - **Acceptance criteria:**
    - `acli --version` prints the ACLI version and exits with the success code.
    - The reported version derives from a single source of truth (project version) and is not duplicated inconsistently across files.
    - Automated test coverage exists for the version output.
    - Tests are executed via the Gradle Wrapper and recorded as evidence.

- [ ] **ACLI-006 — Establish initial testing infrastructure**
  - **Goal:** The test task actually executes tests, with at least one passing test as proof.
  - **Current state:** `testImplementation(kotlin("test"))` and `tasks.test { useJUnitPlatform() }` are configured in `build.gradle.kts`, but there are no test files; `:test NO-SOURCE` is reported.
  - **Acceptance criteria:**
    - At least one automated test exists under `src/test/kotlin/` in a package that mirrors the code under test.
    - `gradlew.bat test --console=plain` (or `./gradlew test --console=plain`) executes the test task and reports passing test(s), not `NO-SOURCE`; the command output is recorded as evidence.
    - The test is deterministic and does not require network access or mutate the repository.
    - Testing conventions (naming, structure, temp directories) are reflected in [docs/development/testing.md](docs/development/testing.md) if refined.
  - **Note:** This task can proceed independently of ACLI-003.

## Medium Priority Tasks

- [ ] **ACLI-007 — Define initial CLI command architecture**
  - **Goal:** A concrete, agreed structure for how commands, application services, and engines interact before multiple commands are added.
  - **Acceptance criteria:**
    - Written design covers the planned commands (`create`, `init`, `inspect`, `validate`, `deps`, `generate`, `doctor`) and maps each to its application service and supporting engines.
    - Layering rules are explicit: command handlers parse input and render output only; application services orchestrate; engines perform inspection/generation/validation and have no CLI dependency.
    - Composition root and constructor-injection approach at the CLI entry point are described.
    - Documented in [docs/architecture.md](docs/architecture.md) or a new ADR, consistent with [ADR-002](docs/decisions/ADR-002-project-architecture.md).
    - No speculative Gradle modules are created as part of this task.

- [ ] **ACLI-009 — Establish logging conventions**
  - **Goal:** Consistent, safe terminal output for humans, scripts, and diagnostics.
  - **Acceptance criteria:**
    - Conventions distinguish primary command output from diagnostics and errors (stdout vs. stderr) and describe verbosity levels.
    - Mordant-based terminal styling (per ADR-001, once accepted), with plain/non-interactive output behavior defined for CI and piped output.
    - Rules prohibit printing secrets and sensitive environment values in logs and errors.
    - Documented in [docs/development/coding-standards.md](docs/development/coding-standards.md) and/or [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md).
  - **Note:** Can be defined in parallel with ACLI-003; implementation follows once the CLI runtime exists.

- [ ] **ACLI-010 — Adopt Gradle Version Catalog (`gradle/libs.versions.toml`)**
  - **Goal:** Centralize dependency and plugin versions before the library set grows.
  - **Current state:** No version catalog exists; plugins and dependencies are declared inline in `settings.gradle.kts` and `build.gradle.kts`.
  - **Acceptance criteria:**
    - `gradle/libs.versions.toml` exists and is used by the build.
    - The Kotlin JVM plugin, the Foojay resolver plugin (where supported from settings), and `kotlin("test")` are declared through the catalog as appropriate.
    - No dependency or plugin version is duplicated between the catalog and build scripts.
    - `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) succeeds with no behavior change; the outcome is recorded as evidence.
    - [docs/development/build-system.md](docs/development/build-system.md) is updated from "planned" to reflect the catalog in use.

- [ ] **ACLI-011 — Set up CI workflow (build + test)**
  - **Goal:** Every push and pull request is built and tested automatically.
  - **Current state:** No `.github/` directory or CI workflows exist.
  - **Depends on:** ACLI-006 for meaningful test execution (CI can be scaffolded earlier, but it only proves the build until tests exist).
  - **Acceptance criteria:**
    - A CI workflow (for example GitHub Actions) runs on pushes and pull requests.
    - The workflow uses the Gradle Wrapper (not a global Gradle install) and runs the build and test tasks.
    - Once ACLI-006 is complete, the workflow fails if the test task reports `NO-SOURCE` instead of silently passing.
    - CI does not require the Android SDK or AGP for the ACLI CLI build.
    - A real workflow run is observed and linked as evidence before the task is checked.

## Low Priority Tasks

- [ ] **ACLI-012 — Define CLI error and exit-code conventions**
  - **Goal:** Stable, script-friendly failure behavior across all commands.
  - **Acceptance criteria:**
    - Proposed exit codes and error categories are documented, including success, usage errors, validation failures, and unexpected internal errors.
    - Mapping from domain/engine errors to user-facing messages and exit codes is defined.
    - Output/error stream rules are consistent with ACLI-009.
    - [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md) is updated; no implementation is required by this task.

- [ ] **ACLI-013 — Draft Android project detection catalogue for Phase 2**
  - **Goal:** Prepare the read-only knowledge base the project inspection engine will need.
  - **Acceptance criteria:**
    - Catalogue lists detection signals and project facts for native Android projects: Gradle settings/build files, wrapper version, AGP and Kotlin plugins, manifests, source languages, Compose vs. XML UI, modules, Version Catalogs, and dependencies.
    - Each entry states what is detected, where it is read from, and confidence/edge cases (multi-module, missing files, non-Android projects).
    - No target project code is executed and no files are modified by detection.
    - Consistent with [docs/specifications/android-support.md](docs/specifications/android-support.md) and [docs/architecture.md](docs/architecture.md).

## In Progress

None.

## Completed Tasks

- [x] **ACLI-001 — Initialize the Kotlin/JVM Gradle project**
  - **Evidence:** `build.gradle.kts` (Kotlin JVM plugin `2.4.10`, `group = "org.example"`, `version = "1.0-SNAPSHOT"`, Maven Central, `testImplementation(kotlin("test"))`, `kotlin { jvmToolchain(21) }`, `tasks.test { useJUnitPlatform() }`), `settings.gradle.kts` (Foojay resolver convention `1.0.0`, `rootProject.name = "acli"`), `gradle.properties` (`kotlin.code.style=official`), `src/main/kotlin/Main.kt` (default Kotlin template).
  - **Note:** No `application` plugin and no CLI dependencies were added. Verified build on 2026-12-21: `gradlew.bat build --console=plain` succeeded with `:test NO-SOURCE`.

- [x] **ACLI-002 — Configure Gradle Wrapper**
  - **Evidence:** `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (`distributionUrl` for `gradle-9.3.0-bin.zip`). `gradlew.bat --version` reported Gradle `9.3.0` on 2026-12-21.
  - **Note:** Wrapper verification was performed on Windows. The Unix `gradlew` script is present but was not exercised in the recorded verification.

- [x] **ACLI-008 — Establish initial engineering documentation**
  - **Evidence:** Initial documentation baseline created: `README.md`, `AGENTS.md`, `CONTRIBUTING.md`, `TASK.md`, and the `docs/` tree (`docs/project.md`, `docs/architecture.md`, `docs/roadmap.md`, `docs/requirements.md`, `docs/development/setup.md`, `docs/development/coding-standards.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/decisions/ADR-001-cli-technology.md`, `docs/decisions/ADR-002-project-architecture.md`, `docs/decisions/ADR-003-code-generation.md`, `docs/specifications/cli-commands.md`, `docs/specifications/project-configuration.md`, `docs/specifications/android-support.md`).
  - **Note:** Documentation-only change; no source, build, or configuration files were modified. Status claims reflect the verified repository state; proposed designs are labeled as such.

## Blocked Tasks

- **ACLI-003 — Bootstrap CLI runtime and entry point** is blocked by **ACLI-014** (ADR-001 is still Proposed; CLI dependencies are not approved yet). ACLI-004 and ACLI-005 depend on ACLI-003 and have not started.

Known dependencies between tasks:

- ACLI-003 depends on ACLI-014 (review and acceptance of ADR-001 and the CLI dependency list).
- ACLI-004 and ACLI-005 depend on ACLI-003 (CLI runtime must exist first) and have not started.
- ACLI-011 depends on ACLI-006 to verify meaningful test execution in CI (CI can be scaffolded earlier, but it only proves the build until tests exist).
- ACLI-010 is independent but should land before additional libraries are added.
- ACLI-014 is a decision task with no task dependencies; it can proceed immediately.
- ACLI-006, ACLI-007, ACLI-009, ACLI-012, and ACLI-013 can proceed in parallel where they do not require the CLI runtime.

## Next Milestones

1. **CLI runtime bootstrapped** — ACLI-014 (ADR-001 reviewed and the CLI dependency list approved) and ACLI-003 complete; real ACLI entry point builds via the wrapper.
2. **Discoverable CLI** — ACLI-004 and ACLI-005 complete; `acli --help` and `acli --version` work with automated tests.
3. **First automated tests executing** — ACLI-006 complete; the test task runs and passes through the Gradle Wrapper (no longer `NO-SOURCE`).
4. **CI build and test** — ACLI-011 complete; every push and pull request is built and tested automatically.

Each milestone is reached only when the corresponding tasks are checked in "Completed Tasks" with recorded evidence.
