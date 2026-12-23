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
| Phase | Phase 3 — Project Creation (complete; next: Phase 4 — Engineering Features) |
| Usable as a CLI? | Partial — root `AcliCommand` (`--help`, `-h`, `--version`), read-only `inspect`, `create` (with optional `--validate`), `init` (`acli.yaml` generation), and placeholder `doctor`; `validate`/`deps`/`generate` do not exist |
| Build | Gradle build, `test`, `run`, and `installDist` succeed via wrapper (`gradlew.bat build --console=plain`, 53 tests pass) |
| Tests | **53 tests**: `AcliHelpTest` (4), `ProjectInspectorTest` (11), `InspectCommandTest` (2), `ProjectGeneratorTest` (4), `CreateProjectServiceTest` (10), `CreateCommandTest` (9), `InitProjectServiceTest` (5), `InitCommandTest` (5), `WrapperBuildValidatorTest` (3); deterministic, temp directories, no network |
| Project inspection | **Implemented**: read-only `acli inspect [path]` reports project/module/plugin/wrapper/catalog/language/UI/manifest/SDK facts, declared dependencies with resolved coordinates where statically known, and basic diagnostics (errors/warnings with evidence and remediation) |
| Project creation | **Implemented**: `acli create` generates deterministic Android projects (Kotlin+Compose, Kotlin+XML, Java+XML) with conflict-safe writes, dry-run, and optional `--validate` through the generated project's own Gradle wrapper with honest PASSED/FAILED/NOT RUN reporting; `acli init [path]` derives `acli.yaml` from inspection facts with overrides and refuses existing config unless `--force` |
| CLI technology | Accepted & Implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md)): Clikt `5.2.1` + Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`) |
| CLI runtime | Bootstrapped (`ACLI-003`): Gradle `application` plugin, `org.example.MainKt`, root `AcliCommand` with Clikt and Mordant `Terminal` |
| Version Catalog | **Implemented** (`ACLI-010`): `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` |
| CI | **Implemented** (`ACLI-011`): `.github/workflows/ci.yml` builds and tests on Java 21; first successful run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 |
| License | No `LICENSE` file exists yet |
| Documentation baseline | Established (this documentation set) |

## Current Development Phase

**Phase 3 — Project Creation (complete). Phases 1–2 are complete. Next: Phase 4 — Engineering Features.**

Phase 1 foundation (complete): Kotlin/JVM Gradle scaffold with Version Catalog, Gradle Wrapper `9.3.0`, JVM toolchain 21, Gradle `application` plugin, Clikt `5.2.1` + Mordant `3.1.1`, root `AcliCommand` (`--help`, `-h`, `--version`), engineering documentation baseline, logging/exit-code conventions, detection catalogue, and CI.

Phase 2 inspection (complete): read-only `acli inspect [path]` with facts, declared dependencies, and diagnostics, plus automated fixture tests.

Phase 3 creation progress (`src/main/kotlin/org/example/acli/`):

- `core/domain/ProjectCreation.kt`: `ProjectLanguage`, `UiToolkit`, `ProjectSpec`, `PlannedFile`, `ChangePlan`.
- `core/common/ProjectFileWriter.kt`: conflict-checked, temp-file/atomic-move safe writer; refuses existing paths and marks `gradlew` executable on POSIX.
- `engines/generator/ProjectGenerator.kt`: deterministic templates for Kotlin+Compose, Kotlin+XML, and Java+XML with Gradle Kotlin DSL, Version Catalog, wrapper resources, manifest/resources/source/unit test; Java+Compose is explicitly unsupported.
- `core/application/CreateProjectService.kt`: input validation, compatibility check, target conflict detection, dry-run, and delegation to the generator/writer.
- `cli/CreateCommand.kt`: `acli create <directory> --name <name> --package <pkg> [--application-id <id>] --language <kotlin|java> --ui <compose|xml> [--dry-run]`; invalid input exits `2`, target conflict exits `1`.
- `cli/InitCommand.kt` + `core/application/InitProjectService.kt`: `acli init [path]` derives `acli.yaml` (schema version 1) from detected project name/package/applicationId/language/UI/build/Android SDK facts, supports overrides (`--name`, `--package`, `--application-id`, `--language`, `--ui`), refuses an existing `acli.yaml` unless `--force`, rejects non-Android targets, and never modifies other project files.
- Optional post-create validation: `core/common/BuildValidator.kt` contract, `engines/generator/WrapperBuildValidator.kt` (runs the generated project's own wrapper with `assembleDebug testDebugUnitTest --console=plain`, 600s timeout, Android SDK prerequisite check, PASSED/FAILED/NOT_RUN outcomes), `CreateProjectService` validation hook (`validate` flag, dry-run skips validation), and `acli create --validate` reporting.
- `core/application/ProjectValidation.kt`: shared project-name/package/applicationId validation; `ProjectInspector` now detects `rootProject.name`; `ProjectFileWriter` supports validated single-file writes with explicit overwrite.
- Tests: 53 total (`WrapperBuildValidatorTest` 3 added; create service/command validation tests added).
- Real-build verification: generated Kotlin+Compose, Kotlin+XML, and Java+XML projects each succeeded with `gradlew.bat assembleDebug testDebugUnitTest --console=plain` (Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.5.0`, compileSdk `36`, JDK 21, Android SDK `E:\Android`). End-to-end `acli create ... --validate` through the installed distribution reported `Build validation: PASSED` (exit `0`).

What is **not** present yet: `validate`/`deps`/`generate` commands, a parser/validator for `acli.yaml`, architecture Gradle modules, or a license.

All Phase 3 exit criteria in [docs/roadmap.md](docs/roadmap.md) are met: generated projects are deterministic and verified with real builds where feasible; `acli init` writes configuration with conflict safety; templates and creation/init behavior are covered by automated tests; commands follow exit-code conventions. Phase 4 has no concrete tasks defined in this tracker yet.

## High Priority Tasks


## Medium Priority Tasks


## Low Priority Tasks


## In Progress

None.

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

- [x] **ACLI-011 — Set up CI workflow (build + test)**
  - **Evidence:**
    - `.github/workflows/ci.yml` runs on `push` and `pull_request` (Ubuntu, Temurin Java 21), uses the Gradle Wrapper only, runs `./gradlew test --console=plain` and `./gradlew build --console=plain`, and fails when no `build/test-results/test/TEST-*.xml` reports exist (`NO-SOURCE` guard). No Android SDK or AGP is required.
    - Fixed `gradlew` file mode (`100644` -> `100755`) after the first run failed with exit code `126` (permission denied on Linux); commit `02c4669`.
    - First successful real run (commit `02c4669`): https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 — steps `Run tests`, `Fail if the test task reported NO-SOURCE`, and `Run build` all succeeded.
  - **Note:** CI also reported workflow deprecation warnings (Node 20 for action versions; `actions/setup-java@v4` deprecated in favor of `@v5`). Non-blocking; update action versions in a follow-up.

- [x] **ACLI-015 — Define inspection domain model and read-only Gradle project detection**
  - **Evidence:**
    - Added `src/main/kotlin/org/example/acli/core/domain/InspectionFacts.kt`: `Fact` (Detected/Inferred/Unknown with `FactSource` and `Confidence`), `ProjectSnapshot`, `ModuleSnapshot`, `CatalogSnapshot`, `LanguageFacts`, `UiFacts`, `AndroidSdkFacts`.
    - Added `src/main/kotlin/org/example/acli/engines/project/GradleFileParser.kt` (comment stripping, module `include` parsing, `plugins {}` parsing with catalog alias resolution, minimal TOML catalog parser) and `ProjectInspector.kt` detecting Android project presence, modules, wrapper version, AGP/Kotlin plugin versions, and Version Catalog presence/entries. Conflicts, versionless plugins, missing wrapper/catalog, and unreadable files are reported as `Unknown` with reasons.
    - Added `src/test/kotlin/org/example/acli/engines/project/ProjectInspectorTest.kt` covering single-module, multi-module + catalog, partial (versionless/no wrapper), non-Android, missing target, and read-only (tree unchanged) cases.
  - **Note:** Parsing is static text inspection only; no target code or Gradle build is executed. Custom catalog names, Groovy edge cases, and dynamically computed values are reported as unknown/not handled.

- [x] **ACLI-016 — Detect source languages, UI signals, manifests, IDs, and SDK levels**
  - **Evidence:**
    - `ProjectInspector` now reports per module: Kotlin/Java source files under `src/main/kotlin` and `src/main/java`; Compose signals (`buildFeatures.compose = true`, `androidx.compose` dependencies, Compose compiler plugin, referenced Compose catalog aliases); XML layout count under `src/main/res/layout*`; manifest presence; literal `applicationId`, `namespace`, `compileSdk`, `minSdk`, `targetSdk` with conflict/non-literal handling reported as `Unknown`.
    - Covered by the same `ProjectInspectorTest` cases (Compose single-module, XML layout multi-module, partial project).

- [x] **ACLI-017 — Implement the read-only `acli inspect` command**
  - **Evidence:**
    - Added `src/main/kotlin/org/example/acli/core/application/InspectProjectService.kt` and `src/main/kotlin/org/example/acli/cli/InspectCommand.kt`; wired `inspect` into `AcliCommand` in `src/main/kotlin/Main.kt`.
    - `acli inspect [path]` (default: current directory) prints detected facts with sources; unknown facts show the reason; missing/invalid target prints an error to stderr and exits `1` (`CliktError(statusCode = 1)`).
    - Root placeholder output no longer prints before subcommand output (`AcliCommand.run()` returns when a subcommand was invoked).
    - Added `src/test/kotlin/org/example/acli/cli/InspectCommandTest.kt` (detected facts output, missing directory exit code `1`).
    - Verified on 2026-12-22: `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; `gradlew.bat test --console=plain` -> 12 tests, 0 failures (`AcliHelpTest` 4, `ProjectInspectorTest` 6, `InspectCommandTest` 2); `gradlew.bat run --args="inspect ." --console=plain` printed the inspection report for the ACLI repository.
  - **Note:** Dependency listing and basic diagnostics are tracked separately in `ACLI-018`.

- [x] **ACLI-018 — Detect declared dependencies and add basic inspection diagnostics**
  - **Evidence:**
    - Domain: `DependencyDeclaration`, `DiagnosticSeverity`, `Diagnostic`; `ModuleSnapshot.dependencies` and `ProjectSnapshot.diagnostics`.
    - Parser/engine: `GradleFileParser.parseDependencyCalls` scans `dependencies {}` calls; `ProjectInspector.resolveDependencies` resolves literal coordinates, `platform(...)`/`enforcedPlatform(...)`, `project(...)`, `kotlin(...)` (using the detected Kotlin plugin version), and Version Catalog aliases (including versionless/BOM entries). Dynamic references (`libs.versions.*`), bundles, unknown aliases, variables, interpolated strings, and non-literal notations are reported as `Unknown` with reasons. Diagnostics distinguish `ERROR`/`WARNING` with code, evidence source, and remediation for: no Gradle project, missing settings, missing Gradle wrapper, unreadable catalog, module outside root, missing module directory, missing module build script, missing Android manifest (Android projects only), versionless or conflicting AGP/Kotlin plugin declarations, and conflicting module configuration (applicationId/namespace/SDK levels).
    - CLI: `acli inspect` prints per-module dependency lists and a diagnostics section (or `Diagnostics: none`).
    - Tests: added 5 `ProjectInspectorTest` cases (dependency extraction + resolution/unknown handling, complete project has no diagnostics, missing wrapper/versionless plugin/manifest diagnostics, conflict + missing module directory diagnostics, no-Gradle project diagnostic) and extended `InspectCommandTest` output assertions.
    - Verified on 2026-12-22: `gradlew.bat test --console=plain` -> 17 tests (AcliHelpTest 4, ProjectInspectorTest 11, InspectCommandTest 2), 0 failures; `gradlew.bat run --args="inspect ." --console=plain` reported 3 resolved dependencies and `Diagnostics: none` for the ACLI repository; inspection remains read-only (tree snapshot test).

- [x] **ACLI-019 — Define project creation model, safe-write boundary, and `acli create` application service**
  - **Evidence:**
    - `src/main/kotlin/org/example/acli/core/domain/ProjectCreation.kt`: `ProjectLanguage`, `UiToolkit`, `ProjectSpec`, `PlannedFile`, `ChangePlan`.
    - `src/main/kotlin/org/example/acli/core/common/ProjectFileWriter.kt`: validates planned paths stay inside the target root, checks all conflicts before writing, writes via temp file + atomic move, and marks `gradlew` executable on POSIX.
    - `src/main/kotlin/org/example/acli/core/application/CreateProjectService.kt`: validates project name/package/applicationId, rejects Java+Compose with a clear message, refuses non-empty targets (listing existing entries), supports dry-run without writing, and delegates to the generator/writer.
    - Tests: `CreateProjectServiceTest` (6) covering creation + inspector round-trip, empty existing directory, non-empty target conflict without changes, dry-run, invalid inputs, and Java+Compose rejection.

- [x] **ACLI-020 — Maintained Android project templates (Gradle Kotlin DSL + Version Catalog)**
  - **Evidence:**
    - `src/main/kotlin/org/example/acli/engines/generator/ProjectGenerator.kt` emits deterministic file sets for Kotlin+Compose, Kotlin+XML, and Java+XML: Gradle wrapper (jar, scripts, properties), `settings.gradle.kts`, root/app `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `.gitignore`, `proguard-rules.pro`, manifest, strings/resources/layout/themes as applicable, `MainActivity`, and a JUnit4 unit test. Java+Compose is not supported and rejected by validation.
    - Template versions: Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.5.0`, compileSdk `36`, minSdk `24`, targetSdk `36`; Kotlin Compose uses AGP 9 built-in Kotlin plus the Compose compiler plugin; Kotlin XML aligns KGP via `kotlin-jvm apply false`; Java XML has no Kotlin entries. Dependency versions pinned to compileSdk-36-compatible stable releases (core-ktx `1.16.0`, appcompat `1.7.1`, material `1.12.0`, activity-compose `1.10.1`, Compose BOM `2025.06.01`, JUnit `4.13.2`).
    - Wrapper template resources copied into `src/main/resources/templates/wrapper/` (Gradle wrapper jar and scripts).
    - Tests: `ProjectGeneratorTest` (4) covering determinism, each combination, XML escaping, and catalog/plugin content. `ProjectInspector` updated to fall back to `org.jetbrains.kotlin.*` plugin declarations when no platform Kotlin plugin is declared (Compose plugin with AGP 9 built-in Kotlin).
  - **Note:** Neither Mustache nor KotlinPoet was added; ADR-003 remains Proposed. Templates are plain Kotlin string builders.

- [x] **ACLI-021 — Implement `acli create` CLI command and verify generated projects with real builds**
  - **Evidence:**
    - `src/main/kotlin/org/example/acli/cli/CreateCommand.kt` wired into `AcliCommand`: `acli create <directory> --name <name> --package <pkg> [--application-id <id>] --language <kotlin|java> --ui <compose|xml> [--dry-run]`; prints written files or dry-run plan; invalid input exits `2`, target conflict exits `1`.
    - Tests: `CreateCommandTest` (5) covering creation, dry-run, conflict exit code and untouched files, unsupported combination exit code, and help output. Full suite: `gradlew.bat test --console=plain` -> 32 tests, 0 failures.
    - Real build validation of generated projects (JDK 21 at `%USERPROFILE%\.jdks\temurin-21`, `ANDROID_HOME=E:\Android`):
      - Kotlin+Compose: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
      - Kotlin+XML: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
      - Java+XML: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
    - Installed distribution (`installDist`, Java 21) verified with `acli create ...` for a generated project; `acli.bat` requires Java 21 as documented.
  - **Note:** Build validation is manual verification evidence here; CLI-integrated validation reporting is tracked in `ACLI-023`.

- [x] **ACLI-022 — Implement `acli init` to create `acli.yaml` in an existing Android project**
  - **Evidence:**
    - Added `ProjectInspector` project-name detection (`rootProject.name` from settings, reported as `Fact<String>` and shown in `acli inspect`).
    - Shared `core/application/ProjectValidation.kt` identifiers validation (used by both create and init).
    - Added `core/application/InitProjectService.kt`: requires a detected Android project (unsupported/missing targets throw `UnsupportedProjectException`, exit `1`), resolves name/package/applicationId/language/UI from inspection facts with explicit overrides (`InitOverrides`), refuses an existing `acli.yaml` with `ConfigurationConflictException` unless `force`, writes `acli.yaml` via `ProjectFileWriter.writeFile` (atomic temp-file move), and renders schema version `1` with quoted YAML strings: `project` (name/package/applicationId/language/ui), `build` (gradle/agp/kotlin when detected), `android` (compileSdk/minSdk/targetSdk when detected), `templates.set: default`, `generation.tests: true`.
    - Added `ProjectFileWriter.writeFile(..., overwrite)` with path-containment validation; existing `apply` refactored to share destination resolution.
    - Added `cli/InitCommand.kt` wired into `AcliCommand`: `acli init [path] --name --package --application-id --language --ui --force`; prints created/overwritten config path and content; invalid overrides exit `2`, unsupported/conflict exit `1`.
    - Tests: `InitProjectServiceTest` (5) covering detected facts + other files unchanged, Java/XML detection, conflict refusal + `--force` overwrite, non-Android/missing target no-write, overrides + validation errors; `InitCommandTest` (5) covering CLI creation, conflict/force, non-Android exit, overrides, help. Full suite on 2026-12-22: `gradlew.bat test --console=plain` -> 42 tests, 0 failures.
  - **Note:** Documentation task spec's proposed YAML schema used (no YAML library; rendered deterministically). No Gradle/source/resource files are modified; only `acli.yaml` is written. Nothing parses `acli.yaml` yet.

- [x] **ACLI-023 — Add optional post-create build validation reporting to `acli create`**
  - **Evidence:**
    - Domain: `BuildValidationStatus` (`PASSED`, `FAILED`, `NOT_RUN`) and `BuildValidationResult` (command, exit code, reason) in `core/domain/ProjectCreation.kt`; `CreateProjectRequest.validate` flag and `CreateProjectResult.buildValidation`.
    - Contract/implementation: `core/common/BuildValidator.kt`; `engines/generator/WrapperBuildValidator.kt` runs the generated project's own wrapper (`gradlew.bat` via `cmd /c` on Windows, `gradlew` otherwise) with `assembleDebug testDebugUnitTest --console=plain`, fixed working directory, 600s timeout, treats target as untrusted, and returns `NOT_RUN` with reasons for missing wrapper, missing Android SDK (`ANDROID_HOME`/`ANDROID_SDK_ROOT`/`local.properties sdk.dir`), or wrapper start failure. Output is streamed to the console; exit code `0` maps to `PASSED`, non-zero to `FAILED`, timeout/interruption to `FAILED` with null exit code.
    - Service/CLI: validation only runs when `--validate` is passed and files were written (dry-run reports `NOT RUN`); default `acli create` does not run Gradle. `acli create --validate` prints `Build validation: PASSED|FAILED|NOT RUN`, command, exit code/reason; failure exits `1` (acli prints an error to stderr) while `NOT RUN` exits `0` and never claims the project builds.
    - Tests: `WrapperBuildValidatorTest` (3) covering missing wrapper, missing Android SDK (Windows) and Unix wrapper naming/`local.properties` fallback; `CreateProjectServiceTest` (+4: default no validation, requested validation result, failure keeps files, dry-run skips) and `CreateCommandTest` (+4: no flag, PASSED output, FAILED exit `1`, NOT RUN exit `0`) using a fake `BuildValidator`. Full suite on 2026-12-22: `gradlew.bat test --console=plain` -> 53 tests, 0 failures.
    - Real end-to-end verification (JDK 21, `ANDROID_HOME=E:\Android`): installed distribution `acli create <temp> --name "Demo Validated" --package com.example.validated --language kotlin --ui xml --validate` printed `Build validation: PASSED`, command `cmd /c ...\gradlew.bat assembleDebug testDebugUnitTest --console=plain`, `Exit code: 0`; process exit `0`.
  - **Note:** Real build validation depends on Android SDK/JDK/network; automated suite covers the reporting contract with a stub runner. Validation output streams from Gradle directly.

## Blocked Tasks

None.

Known dependencies between tasks:

- ACLI-003 depended on ACLI-014 (completed; ADR-001 Accepted).
- ACLI-004, ACLI-005, ACLI-006, and ACLI-010 are complete.
- ACLI-011 is complete with an observed successful workflow run.
- ACLI-006, ACLI-007, ACLI-009, ACLI-012, and ACLI-013 completed in parallel where they did not require the CLI runtime (all complete).
- ACLI-018 depends on ACLI-015, ACLI-016, and ACLI-017 (all complete). Phase 2 is complete.
- ACLI-019, ACLI-020, and ACLI-021 are complete (create slice). ACLI-022 is complete (`acli init`). ACLI-023 is complete (`acli create --validate`). Phase 3 is complete.

## Next Milestones

1. **CLI runtime bootstrapped** — ACLI-014 (ADR-001 reviewed and the CLI dependency list approved) and ACLI-003 complete; real ACLI entry point builds via the wrapper. (Reached.)
2. **Discoverable CLI** — ACLI-004 and ACLI-005 complete; `acli --help` and `acli --version` work with automated tests. (Reached.)
3. **First automated tests executing** — ACLI-006 complete; the test task runs and passes through the Gradle Wrapper (no longer `NO-SOURCE`). (Reached: 4 tests pass.)
4. **CI build and test** — ACLI-011 complete; every push and pull request is built and tested automatically. (Reached: run https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 succeeded.)
5. **Read-only project inspection** — ACLI-015, ACLI-016, and ACLI-017 complete; `acli inspect` reports project facts from fixtures and the repository. (Reached.)
6. **Phase 2 exit** — ACLI-018 complete; dependencies and diagnostics reported, representative fixtures verified. (Reached.)
7. **First project creation** — ACLI-019–ACLI-021 complete; `acli create` generates realistic Android projects for supported combinations. (Reached; templates verified by real builds.)
8. **Phase 3 exit** — ACLI-022 (`acli init`) and ACLI-023 (post-create validation reporting) complete; generated projects build-verified. (Reached.)
9. **Phase 4 — Engineering Features** — dependency/Version Catalog management, compatibility validation, project health diagnostics (tasks to be defined).

Each milestone is reached only when the corresponding tasks are checked in "Completed Tasks" with recorded evidence.
