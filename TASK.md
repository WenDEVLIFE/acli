# ACLI Task Tracker

This file is the **operational task tracker** for ACLI. It holds concrete, actionable tasks with IDs, checkboxes, dependencies, and evidence of completion.

- For strategic phases, outcomes, and exit criteria, see [docs/roadmap.md](docs/roadmap.md).
- For requirement statements (`FR-*`, `NFR-*`), see [docs/requirements.md](docs/requirements.md).
- For the verified project state, see [README.md](README.md).

**Rules for this tracker:**

- A task may be checked `[x]` **only when its acceptance criteria are met and evidence is recorded** (files, commands run, observed results). Partial work stays `[ ]` with a note in "In Progress".
- IDs are permanent and unique (`ACLI-001`, `ACLI-002`, ...). Do not renumber completed tasks.
- Completed tasks are preserved as history; do not delete them.
- Clikt and Mordant are approved by [ADR-001](docs/decisions/ADR-001-cli-technology.md) (ACLI-014, Accepted) but must not be added to the build until ACLI-003. Remaining proposed libraries (kotlinx.serialization, YAML, KotlinPoet, Mustache, per [ADR-003](docs/decisions/ADR-003-code-generation.md), still Proposed) remain unapproved until their decision is accepted and a task adds them with justification.

## Project Status

| Field | Value |
| --- | --- |
| Project | ACLI — Android Command Line Interface |
| Repository | `acli` (`https://github.com/WenDEVLIFE/acli.git`) |
| Phase | Phase 1 — Foundation (in progress) |
| Usable as a CLI? | Partial — root `AcliCommand` placeholder and `--help` work; no feature subcommands exist |
| Build | Gradle build, `run`, and `installDist` succeed via wrapper (`gradlew.bat build --console=plain`, `:test NO-SOURCE`) |
| Tests | **Zero tests**; test task is `NO-SOURCE` |
| CLI technology | Accepted & Implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md)): Clikt `5.2.1` + Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`) |
| CLI runtime | Bootstrapped (`ACLI-003`): Gradle `application` plugin, `org.example.MainKt`, root `AcliCommand` with Clikt and Mordant `Terminal` |
| CI | Not configured (no `.github/` workflows) |
| License | No `LICENSE` file exists yet |
| Documentation baseline | Established (this documentation set) |

## Current Development Phase

**Phase 1 — Foundation (in progress).**

The repository currently contains the Phase 1 foundation:

- A Kotlin/JVM Gradle project scaffold (`kotlin("jvm") version "2.4.10"`, JVM toolchain 21, Maven Central, `kotlin("test")` with JUnit Platform).
- The Gradle Wrapper pinned to Gradle `9.3.0`.
- The Gradle `application` plugin with `mainClass = "org.example.MainKt"`, Clikt `5.2.1`, and Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`).
- A root `AcliCommand` wired to a Mordant `Terminal`, replacing the template greeting and loop (placeholder output and `--help` work).
- This initial engineering documentation baseline.

What is **not** present yet: feature subcommands, automated tests, CI, version catalog, Android support, code generation, architecture modules, or a license.

Exit criteria for Phase 1 are defined in [docs/roadmap.md](docs/roadmap.md). The next tasks are the high-priority items below.

## High Priority Tasks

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
    - Mordant-based terminal styling (per ADR-001, Accepted), with plain/non-interactive output behavior defined for CI and piped output.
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

- [x] **ACLI-014 — Review and accept the CLI technology decision (ADR-001)**
  - **Evidence:** [ADR-001](docs/decisions/ADR-001-cli-technology.md) status updated to **Accepted** (2026-12-21). Approved CLI dependency list recorded: `com.github.ajalt.clikt:clikt:5.2.1` and `com.github.ajalt.mordant:mordant:3.1.1` (both Apache-2.0; scope `implementation` once added; Mordant declared explicitly; versions verified against Maven Central on 2026-12-21). Excluded options recorded (`clikt-core` alone, `clikt-markdown`, `mordant-coroutines`, `mordant-markdown`, `mordant-jvm-*`, `clikt-test`). Related docs updated: `README.md`, `AGENTS.md`, `docs/project.md`, `docs/architecture.md`, `docs/roadmap.md`, `docs/development/build-system.md`, `docs/development/coding-standards.md`, `docs/specifications/cli-commands.md`.
  - **Note:** Documentation-only decision task; no dependencies were added and no Gradle, source, or configuration files were changed. Follow-up for ACLI-003: add Clikt 5.2.1 + Mordant 3.1.1, verify compilation/resolution, and record the resolved `kotlin-stdlib` version (Clikt 5.2.1 declares 2.4.21; project Kotlin plugin is 2.4.10).

- [x] **ACLI-003 — Bootstrap CLI runtime and entry point**
  - **Evidence:**
    - `build.gradle.kts` applies the Gradle `application` plugin with `mainClass.set("org.example.MainKt")` and declares `implementation("com.github.ajalt.clikt:clikt:5.2.1")` and `implementation("com.github.ajalt.mordant:mordant:3.1.1")`.
    - Dependency resolution note: `kotlin-stdlib` is declared at `2.4.10` through the Kotlin Gradle plugin, and Gradle resolves `kotlin-stdlib` to `2.4.21` via conflict resolution.
    - `AcliCommand` is implemented with Clikt and a Mordant `Terminal`; template greeting and loop removed; placeholder root command output and `--help` work.
    - Verified commands and outcomes:
      - `gradlew.bat build --console=plain` — succeeded (`:test NO-SOURCE`; zero tests exist).
      - `gradlew.bat run --console=plain` — succeeded.
      - `gradlew.bat installDist --console=plain` — succeeded.
      - Generated Windows launcher (`build\install\acli\bin\acli.bat`) and `--help` — succeeded using Java 21 at `%USERPROFILE%\.jdks\temurin-21` (Java 17 initially failed because the generated application was compiled for Java 21).
    - Related docs updated: `README.md`, `TASK.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/decisions/ADR-001-cli-technology.md`.
  - **Note:** No automated tests exist yet; `:test` still reports `NO-SOURCE`. No feature subcommands, AGP, or engine code were added.

## Blocked Tasks

None. `ACLI-014` is complete, so `ACLI-003` is now unblocked.

Known dependencies between tasks:

- ACLI-003 depended on ACLI-014 (completed; ADR-001 Accepted).
- ACLI-004 and ACLI-005 depend on ACLI-003 (CLI runtime must exist first) and have not started.
- ACLI-011 depends on ACLI-006 to verify meaningful test execution in CI (CI can be scaffolded earlier, but it only proves the build until tests exist).
- ACLI-010 is independent but should land before additional libraries are added.
- ACLI-006, ACLI-007, ACLI-009, ACLI-012, and ACLI-013 can proceed in parallel where they do not require the CLI runtime.

## Next Milestones

1. **CLI runtime bootstrapped** — ACLI-014 (ADR-001 reviewed and the CLI dependency list approved) and ACLI-003 complete; real ACLI entry point builds via the wrapper.
2. **Discoverable CLI** — ACLI-004 and ACLI-005 complete; `acli --help` and `acli --version` work with automated tests.
3. **First automated tests executing** — ACLI-006 complete; the test task runs and passes through the Gradle Wrapper (no longer `NO-SOURCE`).
4. **CI build and test** — ACLI-011 complete; every push and pull request is built and tested automatically.

Each milestone is reached only when the corresponding tasks are checked in "Completed Tasks" with recorded evidence.
