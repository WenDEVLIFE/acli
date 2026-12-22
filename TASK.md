# ACLI Task Tracker

This file is the **operational task tracker** for ACLI. It holds concrete, actionable tasks with IDs, checkboxes, dependencies, and evidence of completion.

- For strategic phases, outcomes, and exit criteria, see [docs/roadmap.md](docs/roadmap.md).
- For requirement statements (`FR-*`, `NFR-*`), see [docs/requirements.md](docs/requirements.md).
- For the verified project state, see [README.md](README.md).

**Rules for this tracker:**

- A task may be checked `[x]` **only when its acceptance criteria are met and evidence is recorded** (files, commands run, observed results). Partial work stays `[ ]` with a note in "In Progress".
- IDs are permanent and unique (`ACLI-001`, `ACLI-002`, ...). Do not renumber completed tasks.
- Completed tasks are preserved as history; do not delete them.
- Clikt and Mordant are approved by [ADR-001](docs/decisions/ADR-001-cli-technology.md) (ACLI-014, Accepted) and implemented in the build (`ACLI-003`). Remaining proposed libraries (kotlinx.serialization, YAML, KotlinPoet, Mustache, per [ADR-003](docs/decisions/ADR-003-code-generation.md), still Proposed) remain unapproved until their decision is accepted and a task adds them with justification.

## Project Status

| Field | Value |
| --- | --- |
| Project | ACLI — Android Command Line Interface |
| Repository | `acli` (`https://github.com/WenDEVLIFE/acli.git`) |
| Phase | Phase 1 — Foundation (in progress; CI awaiting first workflow run) |
| Usable as a CLI? | Partial — root `AcliCommand` supports `--help`, `-h`, `--version`, and a placeholder `doctor` subcommand; no feature subcommands exist |
| Build | Gradle build, `test`, `run`, and `installDist` succeed via wrapper (`gradlew.bat build --console=plain`, 4 tests pass) |
| Tests | **4 CLI tests** in `src/test/kotlin/AcliHelpTest.kt` (root help, `-h`, `doctor --help`, `--version`); deterministic, no network |
| CLI technology | Accepted & Implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md)): Clikt `5.2.1` + Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`) |
| CLI runtime | Bootstrapped (`ACLI-003`): Gradle `application` plugin, `org.example.MainKt`, root `AcliCommand` with Clikt and Mordant `Terminal` |
| Version Catalog | **Implemented** (`ACLI-010`): `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` |
| CI | **Scaffolded, unverified** (`ACLI-011`): `.github/workflows/ci.yml` exists; no real workflow run observed yet |
| License | No `LICENSE` file exists yet |
| Documentation baseline | Established (this documentation set) |

## Current Development Phase

**Phase 1 — Foundation (in progress).**

The repository currently contains the Phase 1 foundation:

- A Kotlin/JVM Gradle project scaffold (`alias(libs.plugins.kotlin.jvm)` using Kotlin `2.4.10`, JVM toolchain 21, Maven Central, `kotlin-test` with JUnit Platform).
- The Gradle Wrapper pinned to Gradle `9.3.0`.
- A Version Catalog at `gradle/libs.versions.toml` (Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, `kotlin-test`); the Foojay settings plugin (`1.0.0`) stays inline in `settings.gradle.kts` because settings plugins cannot resolve catalog aliases.
- The Gradle `application` plugin with `mainClass = "org.example.MainKt"`, Clikt `5.2.1`, and Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`).
- A root `AcliCommand` wired to a Mordant `Terminal`, supporting `--help`, `-h`, `--version`, placeholder root output, and a placeholder `doctor` subcommand.
- 4 automated CLI tests in `src/test/kotlin/AcliHelpTest.kt` (root help, short help, `doctor --help`, `--version`).
- Logging/terminal-output conventions (`ACLI-009`), error and exit-code conventions (`ACLI-012`), and the Phase 2 Android project detection catalogue (`ACLI-013`).
- This initial engineering documentation baseline.

What is **not** present yet: feature subcommands, an observed CI run, releases, Android support, code generation, architecture modules, or a license.

Exit criteria for Phase 1 are defined in [docs/roadmap.md](docs/roadmap.md). The remaining work is verifying CI via a real workflow run (`ACLI-011`).

## High Priority Tasks


## Medium Priority Tasks

- [ ] **ACLI-011 — Set up CI workflow (build + test)**
  - **Goal:** Every push and pull request is built and tested automatically.
  - **Current state (in progress):** `.github/workflows/ci.yml` is scaffolded: it runs on `push` and `pull_request`, sets up Temurin Java 21, runs `./gradlew test --console=plain` and `./gradlew build --console=plain` through the wrapper, and fails when no test report files exist (`NO-SOURCE` guard). No Android SDK or AGP is required. **Not complete:** the acceptance criteria require a real workflow run observed and linked as evidence before the task is checked; no CI run has been observed yet.
  - **Depends on:** ACLI-006 (complete — tests now execute).
  - **Acceptance criteria:**
    - A CI workflow (for example GitHub Actions) runs on pushes and pull requests.
    - The workflow uses the Gradle Wrapper (not a global Gradle install) and runs the build and test tasks.
    - Once ACLI-006 is complete, the workflow fails if the test task reports `NO-SOURCE` instead of silently passing.
    - CI does not require the Android SDK or AGP for the ACLI CLI build.
    - A real workflow run is observed and linked as evidence before the task is checked.

## Low Priority Tasks


## In Progress

- **ACLI-011 — Set up CI workflow (build + test)** — workflow scaffolded at `.github/workflows/ci.yml`; awaiting a real workflow run to satisfy the evidence requirement. See Medium Priority Tasks for details.

## Completed Tasks

- [x] **ACLI-001 — Initialize the Kotlin/JVM Gradle project**
  - **Evidence:** `build.gradle.kts` (Kotlin JVM plugin `2.4.10`, `group = "org.example"`, `version = "1.0-SNAPSHOT"`, Maven Central, `testImplementation(kotlin("test"))`, `kotlin { jvmToolchain(21) }`, `tasks.test { useJUnitPlatform() }`), `settings.gradle.kts` (Foojay resolver convention `1.0.0`, `rootProject.name = "acli"`), `gradle.properties` (`kotlin.code.style=official`), `src/main/kotlin/Main.kt` (default Kotlin template).
  - **Note:** No `application` plugin and no CLI dependencies were added. Verified build on 2026-12-21: `gradlew.bat build --console=plain` succeeded with `:test NO-SOURCE`.

- [x] **ACLI-002 — Configure Gradle Wrapper**
  - **Evidence:** `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (`distributionUrl` for `gradle-9.3.0-bin.zip`). `gradlew.bat --version` reported Gradle `9.3.0` on 2026-12-21.
  - **Note:** Wrapper verification was performed on Windows. The Unix `gradlew` script is present but was not exercised in the recorded verification.

- [x] **ACLI-004 — Implement CLI help command**
  - Root and short help options verified.
  - Doctor subcommand help verified.
  - Three automated CLI tests passing.
  - Evidence:
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`


- [x] **ACLI-005 — Implement version command**
  - Added `--version` using Clikt's version option.
  - Version is generated from the Gradle project version.
  - Added automated version output test.
  - Tests and build executed successfully.
  - Evidence:
    - `.\gradlew.bat run --args="--version" --console=plain`
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`


- [x] **ACLI-006 — Establish initial testing infrastructure**
  - Kotlin Test and JUnit Platform configured.
  - Added automated CLI tests under `src/test/kotlin/org/example/`.
  - Tests cover root help, short help, doctor help, and version output.
  - Tests are deterministic and require no network access.
  - Verified through Gradle Wrapper.
  - Evidence:
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`
  - Result: BUILD SUCCESSFUL; automated tests executed successfully.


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

- [x] **ACLI-007 — Define initial CLI command architecture**
  - **Evidence:**
    - [docs/architecture.md](docs/architecture.md) cleaned up to remove the duplicate `Initial CLI Command Architecture` section (preserving the command-to-service mapping, command responsibilities, layering rules, composition root/constructor-injection flow, and progressive implementation guidance) and updated `Current implementation status` to reflect the bootstrapped Clikt/Mordant root CLI.
    - [ADR-002](docs/decisions/ADR-002-project-architecture.md) status updated to **Accepted — 2026-12-22**, preserving the single-module baseline, no-speculative-modules rule, and progressive adoption plan.
  - **Note:** Documentation-only task; no Gradle modules or source files were created or modified.

- [x] **ACLI-009 — Establish logging conventions**
  - **Evidence:**
    - [docs/development/coding-standards.md](docs/development/coding-standards.md): `Logging and terminal output` section defines stdout vs. stderr separation, Mordant styling with plain/non-interactive degradation (piped output and CI contain no ANSI styling or interactive prompts), explicit verbosity levels (`--verbose` on stderr, `--quiet` keeping errors), prohibition on printing secrets, and the "no logging framework yet" rule.
    - [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md): `Output streams and formatting` updated to agree with the conventions; exit/error stream rules aligned with `ACLI-012`.
  - **Note:** Documentation-only task; conventions are not yet enforced by a shared output layer. No code or build changes.

- [x] **ACLI-010 — Adopt Gradle Version Catalog (`gradle/libs.versions.toml`)**
  - **Evidence:**
    - Added `gradle/libs.versions.toml` with `[versions]` (`kotlin = "2.4.10"`, `clikt = "5.2.1"`, `mordant = "3.1.1"`), `[libraries]` (`clikt`, `mordant`, `kotlin-test`), and `[plugins]` (`kotlin-jvm`).
    - `build.gradle.kts` now uses `alias(libs.plugins.kotlin.jvm)`, `implementation(libs.clikt)`, `implementation(libs.mordant)`, and `testImplementation(libs.kotlin.test)`; no versions are repeated inline.
    - `settings.gradle.kts` keeps `id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"` inline: `alias(libs.plugins...)` in the settings `plugins {}` block fails with `Unresolved reference 'libs'` because Gradle resolves settings plugins before the catalog is available. The Foojay version is removed from the catalog, so it is not duplicated.
    - Verified on 2026-12-22: `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; `gradlew.bat test --rerun-tasks --console=plain` -> `BUILD SUCCESSFUL`, `org.example.AcliHelpTest` 4 tests, 0 failures; `gradlew.bat dependencies --configuration runtimeClasspath` still resolves `kotlin-stdlib:2.4.10 -> 2.4.21` with Clikt `5.2.1` and Mordant `3.1.1`.
    - [docs/development/build-system.md](docs/development/build-system.md) updated from "planned" to implemented (status table, build configuration, plugin/dependency declaration, catalog conventions, tasks, reproducibility).
  - **Note:** The Foojay settings plugin is the documented inline exception.

- [x] **ACLI-012 — Define CLI error and exit-code conventions**
  - **Evidence:**
    - [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md): `Exit codes (agreed, ACLI-012)` table defines `0` success, `1` operational failure, `2` usage error, `3` validation/check failure, `4` unexpected internal error; mapping table maps domain/engine errors to stderr/stdout output, concise messages, and exit codes, consistent with ACLI-009 stream rules.
    - Notes that current Clikt usage errors exit `1` until structured error mapping is implemented; no implementation was required by this task.
  - **Note:** Documentation-only task; no code or build changes.

- [x] **ACLI-013 — Draft Android project detection catalogue for Phase 2**
  - **Evidence:**
    - Added [docs/specifications/android-project-detection.md](docs/specifications/android-project-detection.md): read-only catalogue covering project identity, Gradle setup (settings, wrapper, modules, DSL), plugins and versions (AGP, Kotlin, Compose compiler), Version Catalogs, source languages/structure, Compose vs. XML UI signals, JDK/SDK levels, dependencies, tests and manifests. Each entry states what is detected, where it is read from, confidence (High/Medium/Low), and edge cases (multi-module, missing/malformed files, non-Android projects, Groovy DSL, runtime-computed values).
    - Explicitly states detection executes no target project code and modifies no files.
    - Linked from [docs/specifications/android-support.md](docs/specifications/android-support.md) and [README.md](README.md); consistent with [docs/architecture.md](docs/architecture.md).
  - **Note:** Documentation-only task; no detection implementation exists yet.

## Blocked Tasks

None. `ACLI-014` is complete, so `ACLI-003` is now unblocked.

Known dependencies between tasks:

- ACLI-003 depended on ACLI-014 (completed; ADR-001 Accepted).
- ACLI-004, ACLI-005, ACLI-006, and ACLI-010 are complete.
- ACLI-011 depends on ACLI-006 for meaningful test execution (complete); its workflow is scaffolded and awaits an observed real run.
- ACLI-006, ACLI-007, ACLI-009, ACLI-012, and ACLI-013 can proceed in parallel where they do not require the CLI runtime (all complete except ACLI-011 verification).

## Next Milestones

1. **CLI runtime bootstrapped** — ACLI-014 (ADR-001 reviewed and the CLI dependency list approved) and ACLI-003 complete; real ACLI entry point builds via the wrapper. (Reached.)
2. **Discoverable CLI** — ACLI-004 and ACLI-005 complete; `acli --help` and `acli --version` work with automated tests. (Reached.)
3. **First automated tests executing** — ACLI-006 complete; the test task runs and passes through the Gradle Wrapper (no longer `NO-SOURCE`). (Reached: 4 tests pass.)
4. **CI build and test** — ACLI-011 complete; every push and pull request is built and tested automatically. (Workflow scaffolded; awaiting an observed run.)

Each milestone is reached only when the corresponding tasks are checked in "Completed Tasks" with recorded evidence.
