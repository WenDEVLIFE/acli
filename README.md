# ACLI — Android Command Line Interface

**Android Project Engineering CLI**
_Create. Configure. Engineer. Maintain._

ACLI is a command-line tool for creating, configuring, inspecting, validating, generating, and maintaining native Android projects. Its long-term vision is to be a comprehensive Android project engineering tool that supports projects across the Android project lifecycle.

> **Project status: Phases 1–10 complete (all planned tasks `ACLI-001`–`ACLI-054` implemented); Phase 10 (Gradle Plugin and Distribution) complete 2026-12-27 (plugin `io.github.wendevlife.acli`, multi-module build, publishing config/runbook, macOS/Linux consumer verification; Maven Central artifacts published for v1.2.1; Gradle Plugin Portal approval pending); Phase 9 (Firebase, Supabase, and Backend Support) is complete and verified (`ACLI-048`–`ACLI-050`, 2026-12-27; [docs/specifications/backend-options.md](docs/specifications/backend-options.md)) — catalogue v3 `backend` group `none|firebase|supabase`, schema v4 + `config-v3-to-v4-backend`, zero-secret configuration, Firebase/Supabase client + sample repository scaffolds, automated tests and Windows real builds verified (macOS backend real builds not executed). Latest release **v1.2.1** is published: https://github.com/WenDEVLIFE/acli/releases/tag/v1.2.1 (first public release **v1.0.0**: https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0)**
> ACLI has `--help`, `-h`, `--version`, read-only **`acli inspect [path]`** (facts, dependencies, diagnostics), **`acli validate [path]`** (compatibility rules with blocking exit code `3`), **`acli deps [path]`** (dependency/Version Catalog report) plus conflict-safe **`acli deps add/remove/update`** and **`acli deps catalog add/update/remove`** edits with `--dry-run` and optional `--validate`/rollback, **`acli doctor [path]`** (consolidated diagnostics, read-only by default, optional **`--fix [--dry-run]`** catalogue-v1 `acli.yaml` remediation), **`acli create`** for new Android projects (Kotlin+Compose, Kotlin+XML, Java+XML) using Gradle Kotlin DSL, Version Catalog, and the Gradle wrapper, including optional **`--validate`**, **`acli init [path]`** to generate `acli.yaml` (schema version 4) from detected facts, **`acli migrate [path]`** to list, preview, and apply versioned `acli.yaml` schema migrations (`v1 -> v2 -> v3 -> v4`) with backup/validation/rollback, **`acli setup [path]`** for guided structure selection/reconfiguration (`database`, `networking`, `di`, `stateManagement` including catalogue v2 `orbit`, `molecule`, and `ballast`; catalogue v3 `backend` `none|firebase|supabase` with `--backend` and zero-secret Firebase/Supabase scaffolds; interactive TTY or explicit flags; schema-v4 persistence), **`acli generate screen <Name>`** for Compose/XML screens, and **`acli generate integration <name>`** for Room, DataStore, Retrofit, Ktor, Hilt, and Koin integrations, both with `--dry-run` and optional `--validate`/rollback. The `acli.yaml` loader/validator accepts schema versions 1–4 (`ACLI-024`, `ACLI-043`, `ACLI-049`) and is used read-only by `validate`/`doctor`; migration steps are implemented in `ACLI-034`/`ACLI-043`/`ACLI-049`. Multi-module projects receive read-only cross-module diagnostics (namespaces, SDK/JDK/plugin/dependency consistency) through `inspect`/`doctor`/`deps` (`ACLI-035`). Every command supports `--json` for a single deterministic machine-readable JSON document (schema version `1`) with stable exit codes and non-interactive behavior (`ACLI-036`; [docs/specifications/cli-automation.md](docs/specifications/cli-automation.md)). ACLI is licensed under the **Apache License 2.0** (`LICENSE` and `NOTICE`); release engineering (`ACLI-037`) provides semantic versioning, tag-driven GitHub releases, reproducible `zip`/`tar` archives with `SHA256SUMS`, and documented verification/rollback/security steps ([docs/development/release.md](docs/development/release.md)). ADR-003 is accepted for KotlinPoet `2.5.0`/Mustache compiler `0.9.14` (not yet added; current templates use deterministic string builders). The Phase 5 generation catalogue and real-build validation matrix are documented in [docs/specifications/generation-matrix.md](docs/specifications/generation-matrix.md) (`ACLI-033`). CI builds and tests every push and runs CLI/release smoke checks; the first public release **v1.0.0** is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0.

## Vision

Android project setup and maintenance are spread across project generators, IDE wizards, Gradle files, version catalogs, and ad hoc scripts. ACLI aims to bring those activities into one consistent command-line tool: create a project with a sound starting point, understand an existing project, validate its toolchain and configuration, generate code that fits its conventions, and apply changes safely and predictably.

## Key objectives

- Provide a predictable, scriptable CLI for Android project engineering tasks.
- Detect and understand existing native Android projects before changing them.
- Generate Android projects and source code from maintained, versioned templates.
- Diagnose configuration problems and validate Kotlin, JDK, Gradle, and Android Gradle Plugin (AGP) compatibility.
- Manage dependencies and Gradle Version Catalogs consistently.
- Never modify user files silently or leave a project in an unvalidated state.
- Keep the CLI itself cross-platform and independent of the Android Gradle Plugin.

## Capabilities

The capabilities below are **Implemented** for the scope tracked in [TASK.md](TASK.md) and specified in [docs/specifications](docs/specifications/cli-commands.md); broader feature ideas remain **Planned**.

- Create new native Android projects.
- Initialize ACLI configuration in existing Android projects.
- Inspect Android project structures, modules, and build configuration.
- Diagnose project and build configuration problems.
- Validate Kotlin, JDK, Gradle, and AGP compatibility.
- Manage dependencies and Gradle Version Catalogs.
- Generate Android features and source code.
- Support Jetpack Compose and XML Views.
- Support Kotlin and Java Android projects.
- Maintain and improve existing projects.
- Apply modifications safely with explicit previews and validation.

## Technology stack

| Area | Choice | Status |
| --- | --- | --- |
| Language / platform | Kotlin/JVM (Kotlin JVM plugin `2.4.10`, JVM toolchain 21) | **Implemented** |
| Build | Gradle Kotlin DSL with Gradle Wrapper `9.3.0` | **Implemented** |
| CLI framework | Clikt `5.2.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | **Implemented** |
| Terminal output | Mordant `3.1.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | **Implemented** |
| Configuration parsing | Dependency-free strict YAML-subset loader for schema versions 1–4 ([ADR-004](docs/decisions/ADR-004-configuration-parsing.md)) | **Implemented** (`ACLI-024`; migrations `ACLI-034`, `ACLI-043`, `ACLI-049`) |
| Kotlin code generation | KotlinPoet `2.5.0` ([ADR-003](docs/decisions/ADR-003-code-generation.md), Accepted) | **Planned** — approved for later addition; `ACLI-031`/`ACLI-032` templates use deterministic string builders |
| Template-driven generation | Mustache compiler `0.9.14` ([ADR-003](docs/decisions/ADR-003-code-generation.md), Accepted) | **Planned** — approved for later addition; not yet added |
| Testing | JUnit 5 / Kotlin Test (`kotlin-test` from the Version Catalog; 284 automated tests across CLI, automation contract/JSON, inspection, multi-module diagnostics, generation, integrations, generation matrix, initialization, configuration/migrations, validation, compatibility, dependency reporting/editing, diagnostics, generation planning, and guided setup including extended state management and Firebase/Supabase backend options) | **Implemented** |
| License | Apache License 2.0 ([LICENSE](LICENSE), [NOTICE](NOTICE)) | **Implemented** (`ACLI-037`) |

## Current project status

ACLI has completed **Phases 1–10** (Foundation, Inspection, Creation, Engineering Features, Code Generation, Advanced Engineering, Safe Remediation and Guided Selection, Extended State Management Options, Firebase, Supabase, and Backend Support, and Gradle Plugin and Distribution) and published **v1.0.0** (latest **v1.2.1**). **Phase 9** (`ACLI-048`–`ACLI-050`, 2026-12-27) is complete: `acli setup` implements catalogue v3 (`acli-structure-catalogue/3`) — a single-select `backend` group (`none|firebase|supabase`) appended after `stateManagement`, schema v4 (`structure.backend`, migration `config-v3-to-v4-backend`; loader 1–4; `acli init` writes v4), zero-secret configuration (Firebase: user-supplied `app/google-services.json`, Google Services plugin `4.6.0` with `missingGoogleServicesStrategy = WARN`, value-free guidance, never generated or committed; Supabase: `supabase-kt` `3.8.0`, Ktor `3.5.4` engine reuse, serialization `2.4.10`, desugaring `2.1.5`, URL + anon key read from gitignored `local.properties` into `BuildConfig` with empty defaults, never in `acli.yaml` or logs), and a client plus one sample repository scaffold per provider under `data/backend/`. Verified by 275 automated tests (39 suites, 0 failures), the extended PTY smoke in CI, and Windows/JDK 21 plus macOS 27.2.1 arm64 real `--validate` builds for Firebase/Supabase alone, in combinations, and across a switching chain. Contract, scaffold shapes, and verification matrix: [docs/specifications/backend-options.md](docs/specifications/backend-options.md). **Phase 8** (`ACLI-045`–`ACLI-047`, 2026-12-25) covers catalogue v2 `orbit`, `molecule`, and `ballast` state management ([docs/specifications/state-management-options.md](docs/specifications/state-management-options.md)). **Phase 10** (`ACLI-051`–`ACLI-054`, 2026-12-27) is complete: multi-module build (`acli-core`, `acli-cli`, `acli-gradle-plugin`), Gradle plugin `io.github.wendevlife.acli` with `acliSetup`/`acliDoctorFix`/`acliValidate`/`acliMigrate`, publishing config/runbook (Gradle Plugin Portal + NMCP/Maven Central; secret-gated, dry-run verified; actual upload requires owner credentials), and TestKit + macOS/Linux consumer verification ([gradle-plugin.md](docs/specifications/gradle-plugin.md), [gradle-plugin-release.md](docs/development/gradle-plugin-release.md)). The verified state of the repository is:

| Item | Status | Notes |
| --- | --- | --- |
| Gradle project scaffold | **Implemented** | `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0`; verified with `gradlew.bat --version` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }`; Foojay toolchain resolver `1.0.0` configured in `settings.gradle.kts` |
| Root CLI entry point | **Implemented** | `AcliCommand` in `src/main/kotlin/wendev/acli/Main.kt` (`wendev.acli.MainKt`) supports `--help`, `-h`, `--version`, `inspect`, `validate`, `deps` (report + edits), `doctor`, `create`, `init`, `migrate`, `setup`, `generate screen`, and `generate integration`; every command supports `--json`; parse/usage errors exit `2`, unexpected exceptions exit `4` |
| Project inspection (`acli inspect`) | **Implemented** | Read-only inspection engine (`wendev.acli.engines.project.ProjectInspector`) and CLI command report modules, plugins, wrapper, Version Catalog, languages, Compose/XML signals, manifest, SDK levels, declared dependencies (literal/catalog/platform/project/kotlin shorthand), and basic diagnostics with evidence and remediation (`ACLI-015`–`ACLI-018`) |
| Project creation (`acli create`) | **Implemented** | Generates deterministic Android projects for Kotlin+Compose, Kotlin+XML, and Java+XML (Gradle Kotlin DSL, Version Catalog, wrapper, manifest, resources, source, unit test) with safe conflict detection and `--dry-run` (`ACLI-019`–`ACLI-021`). Optional `--validate` runs the generated project's own wrapper (`assembleDebug testDebugUnitTest`) with a timeout and reports PASSED/FAILED/NOT RUN honestly (`ACLI-023`). Java+Compose is rejected with exit `2`. Generated projects were verified with real `assembleDebug`/`testDebugUnitTest` builds |
| Project initialization (`acli init`) | **Implemented** | Derives `acli.yaml` (schema version 4) from inspection facts (`rootProject.name`, package, namespace, applicationId, language, UI, Gradle/AGP/Kotlin versions, SDK levels, all-`none` structure defaults including `backend: none`), with `--name/--package/--application-id/--language/--ui` overrides. Refuses non-Android targets and existing `acli.yaml` unless `--force`; writes only `acli.yaml` (`ACLI-022`, `ACLI-049`) |
| Configuration loader (`acli.yaml`) | **Implemented (loader/validator)** | Read-only strict dependency-free parser/validator for schema versions 1–4 (`AcliConfigLoader`) with field-path errors and consistency comparison against detected facts (`ACLI-024`, `ACLI-043`, `ACLI-049`, [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)); version 2+ requires `project.namespace`; version 3 requires the 4-field `structure` block and rejects `backend`; version 4 requires the 5-field `structure` block including `backend`; used read-only by `acli validate`/`acli doctor` |
| Configuration migrations (`acli migrate`) | **Implemented (`ACLI-034`, `ACLI-043`, `ACLI-049`)** | Versioned, previewable `acli.yaml` migrations (`acli migrate [path] [--dry-run] [--list]`); contiguous catalogue `config-v1-to-v2-namespace` + `config-v2-to-v3-structure` + `config-v3-to-v4-backend` (`v1 -> v2 -> v3 -> v4`) adds `project.namespace`, `structure` defaults, and `structure.backend: none`; applies through the change-plan boundary with a pre-migration backup (`acli.yaml.v<from>.bak`), conflict refusal, post-apply validation, and rollback on failure; newer/unknown versions refused without changes; already-current files are idempotent no-ops |
| Guided setup (`acli setup`) | **Implemented (`ACLI-042`–`ACLI-050`)** | Guided single-select structure selection/reconfiguration (`database` none/room/datastore, `networking` none/retrofit/ktor, `di` none/hilt/koin, `stateManagement` none/viewmodel/orbit/molecule/ballast, `backend` none/firebase/supabase) for existing or new Kotlin Android projects; TTY-only prompts with explicit automation flags, cwd routing, shared KSP/plugin and Ktor engine reuse, ViewModel/catalogue v2 state-management scaffolds (Orbit MVI/Molecule/Ballast; `molecule` Kotlin+Compose only), Firebase/Supabase scaffolds under `data/backend/` with zero-secret configuration guidance, safe unmodified-output removals and hand-edit conflict refusal, schema-v4 persistence/migration, `--backend`, optional `--validate` rollback, idempotent rerun, deterministic JSON (including `selections.backend`/`currentSelections.backend`); real builds verified on Windows/JDK 21/Android SDK (macOS real builds for catalogue v2/v3 not executed in this environment); contracts/verification in [docs/specifications/guided-setup.md](docs/specifications/guided-setup.md), [docs/specifications/state-management-options.md](docs/specifications/state-management-options.md), and [docs/specifications/backend-options.md](docs/specifications/backend-options.md) |
| Multi-module diagnostics (`ACLI-035`) | **Implemented** | Read-only cross-module checks: duplicate/missing namespaces, compileSdk/targetSdk/minSdk/JDK differences, shared non-AGP/Kotlin plugin version mismatches, and cross-module dependency version conflicts; surfaced through `inspect`/`doctor`/`deps`; partial/unknown facts skipped; deterministic ordering; performance budget/representative tree recorded in [docs/specifications/multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md) |
| Automation contract (`--json`, exit codes) | **Implemented (`ACLI-036`)** | Non-interactive commands (no prompts/stdin); `--json` on every command/subcommand emits one compact deterministic JSON document (schema version `1`) on stdout with errors on stderr; human output unchanged without the flag; Clikt usage errors normalized to exit `2`, blocking findings exit `3`, unexpected exceptions exit `4`; CI runs a CLI automation smoke; contract in [docs/specifications/cli-automation.md](docs/specifications/cli-automation.md) |
| Release engineering (`ACLI-037`) | **Implemented** | Apache-2.0 `LICENSE`/`NOTICE` included in distributions; SemVer/tag governance (`-PreleaseVersion`, `v*` tags); reproducible `zip`/`tar` archives (`preserveFileTimestamps=false`, `reproducibleFileOrder=true`) with `SHA256SUMS` via `releaseArtifacts`; tag-driven `.github/workflows/release.yml` (verify + publish GitHub release); **v1.0.0 published** with `acli-1.0.0.zip`, `acli-1.0.0.tar`, `SHA256SUMS`; Linux CI release smoke + local Windows launcher verification; rollback/security guidance in [docs/development/release.md](docs/development/release.md) and [ADR-005](docs/decisions/ADR-005-release-licensing.md) |
| Compatibility validation (`acli validate`) | **Implemented** | Versioned rule catalogue (`acli-compatibility-rules/1`) evaluating AGP/Gradle/JDK/Kotlin/SDK-level compatibility read-only, with evidence and remediation, informational unknown/uncovered findings, `acli.yaml` config findings, and exit code `3` for blocking findings (`ACLI-025`, [compatibility-rules.md](docs/specifications/compatibility-rules.md)) |
| Dependency report and edits (`acli deps`) | **Implemented** | Read-only report lists Version Catalog entries and per-module dependencies with resolved coordinates; findings for duplicates, version conflicts, missing alias/catalog, unresolved notations, duplicate/invalid catalog entries (`ACLI-026`). Safe `add`/`remove`/`update` edits for literal dependencies and `catalog add/update/remove` for Version Catalog entries with `--dry-run`, atomic writes, conflict/duplicate refusal, validation via the project's wrapper, and rollback on failed validation (`ACLI-027`) |
| Project diagnostics (`acli doctor`) | **Implemented** | Consolidated diagnostics combining inspection diagnostics, `acli.yaml` config-invalid/mismatch findings, compatibility rules, and dependency findings, prioritized by severity with evidence and remediation; read-only by default; opt-in `--fix [--dry-run]` applies catalogue-v1 supported `config-mismatch` scalar edits to `acli.yaml` with conflict checks/rollback/re-diagnosis (`ACLI-028`, `ACLI-038`–`ACLI-039`, [safe-remediation.md](docs/specifications/safe-remediation.md)); exits `3` for remaining blocking findings |
| Generation change-plan boundary | **Implemented (`ACLI-030`)** | Deterministic create/update/delete generation plans with preview, anchor-based text edits, conflict refusal (existing/missing/ambiguous/unreadable targets, path escapes), and safe apply/restore with preflight checks, atomic writes, and rollback |
| Feature generation (`acli generate screen`) | **Implemented (`ACLI-031`)** | Generates Compose screens (Kotlin) or XML layout + Activity + manifest registration (Kotlin/Java) adapting to detected language/UI/package; `--dry-run`, conflict refusal, optional wrapper validation with rollback on failure; Java+Compose rejected |
| Integration generation (`acli generate integration`) | **Implemented (`ACLI-032`)** | Adds Room, DataStore, Retrofit, Ktor, Hilt, or Koin to a Kotlin Android project through the change plan: Version Catalog entries, app module plugins/dependencies, deterministic sources, Hilt Application + manifest registration, Koin Compose dependency; shared KSP reuse; refuses duplicates/conflicts/missing anchors; Java rejected; `--dry-run`, optional wrapper validation/rollback; real-build validated |
| Generation validation matrix | **Implemented (`ACLI-033`)** | `GenerationMatrixTest` covers every supported screen/integration combination deterministically, combined integrations, clean-project checks, duplicates, and unsupported/failure cases; real builds verified for 3 screen and 12 integration combinations on Windows (JDK 21/Android SDK) and macOS (arm64/JDK 21/default Android SDK), including combined all-six builds and an API 35 emulator launch smoke test; catalogue, limitations, and not-validated notes in [docs/specifications/generation-matrix.md](docs/specifications/generation-matrix.md) |
| Gradle build | **Implemented** | Multi-module build (`ACLI-052`): root `acli` application/distribution aggregator + `acli-core`, `acli-cli`, `acli-gradle-plugin` (plugin `io.github.wendevlife.acli` with `acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`; publishable to Plugin Portal/Maven Central); `gradlew.bat build --console=plain` succeeds; `test` executes module test suites (284 tests) |
| Version Catalog | **Implemented** | `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` versions (`ACLI-010`) |
| Automated tests | **Implemented** | 284 tests: `AcliHelpTest` (4), `AcliGradlePluginFunctionalTest` (9), `ProjectInspectorTest` (12), `InspectCommandTest` (2), `ProjectGeneratorTest` (4), `CreateProjectServiceTest` (10), `CreateCommandTest` (9), `InitProjectServiceTest` (6), `InitCommandTest` (5), `WrapperBuildValidatorTest` (13), `AcliConfigLoaderTest` (14), `ConfigConsistencyCheckerTest` (3), `CompatibilityValidatorTest` (8), `ValidateProjectServiceTest` (4), `ValidateCommandTest` (5), `DependencyReportBuilderTest` (8), `DependenciesReportServiceTest` (2), `DepsCommandTest` (4), `ProjectFileEditorTest` (5), `ProjectFileWriterTest` (3), `DependencyEditServiceTest` (9), `DepsEditCommandTest` (6), `DoctorServiceTest` (5), `DoctorCommandTest` (12), `RemediationServiceTest` (5), `GenerationPlanBuilderTest` (5), `GenerationPlanApplierTest` (7), `IntegrationPlannerTest` (2), `ConfigMigrationEngineTest` (8), `MultiModuleDiagnosticsTest` (5), `AutomationContractTest` (9), `SetupServiceTest` (21), `SetupCommandTest` (13), `GenerateFeatureServiceTest` (9), `GenerateCommandTest` (6), `GenerateIntegrationServiceTest` (11), `GenerateIntegrationCommandTest` (5), `GenerationMatrixTest` (4), `MigrateProjectServiceTest` (7), `MigrateCommandTest` (5); `gradlew.bat test --console=plain` passes (39 suites, 0 failures) |
| CLI dependencies and commands | **Implemented** | Gradle `application` plugin, Clikt `5.2.1`, and Mordant `3.1.1` are configured (`ACLI-003`); `inspect`, `validate`, `deps` (report + edits), `doctor`, `create`, `init`, `migrate`, `setup`, `generate screen`, and `generate integration` are implemented; broader feature subcommands beyond `TASK.md` remain **Planned** |
| Engineering documentation | **Implemented** | This documentation baseline (see [Documentation](#documentation)) |
| CI and releases | **Implemented** | GitHub Actions CI builds and tests on Java 21 (first green run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347), runs CLI automation smoke (`ACLI-036`) and a Linux release-artifact smoke; `.github/workflows/release.yml` publishes tag-driven GitHub releases with checksums (`ACLI-037`). **v1.0.0 published**: https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0 (see [License](#license)) |
| Target architecture | **Proposed** | See [docs/architecture.md](docs/architecture.md) and [ADR-002](docs/decisions/ADR-002-project-architecture.md) |

## Development setup

The project uses the Gradle Wrapper and targets JVM toolchain 21. The Foojay resolver plugin can provision the toolchain if it is not installed locally. Full instructions, including notes on the JDK used to launch Gradle during verification, are in [docs/development/setup.md](docs/development/setup.md).

Quick start on Windows:

```bat
git clone https://github.com/WenDEVLIFE/acli.git
cd acli
gradlew.bat --version
gradlew.bat build --console=plain
```

On macOS and Linux, use `./gradlew` instead of `gradlew.bat`. Always use the wrapper rather than a globally installed Gradle.

## Build and test

Use the wrapper from the repository root:

| Task | Windows | macOS / Linux |
| --- | --- | --- |
| Build | `gradlew.bat build --console=plain` | `./gradlew build --console=plain` |
| Test | `gradlew.bat test --console=plain` | `./gradlew test --console=plain` |
| Run | `gradlew.bat run --console=plain` | `./gradlew run --console=plain` |
| Install distribution | `gradlew.bat installDist --console=plain` | `./gradlew installDist --console=plain` |
| Inspect a project (read-only) | `gradlew.bat run --args="inspect ." --console=plain` | `./gradlew run --args="inspect ." --console=plain` |
| Validate compatibility (read-only) | `gradlew.bat run --args="validate path/to/project" --console=plain` | `./gradlew run --args="validate path/to/project" --console=plain` |
| Report dependencies (read-only) | `gradlew.bat run --args="deps path/to/project" --console=plain` | `./gradlew run --args="deps path/to/project" --console=plain` |
| Diagnose project (read-only) | `gradlew.bat run --args="doctor path/to/project" --console=plain` | `./gradlew run --args="doctor path/to/project" --console=plain` |
| Edit dependencies (dry-run) | `gradlew.bat run --args="deps add com.example:lib:1.0 --path path/to/project --dry-run" --console=plain` | `./gradlew run --args="deps add com.example:lib:1.0 --path path/to/project --dry-run" --console=plain` |
| Generate a screen (dry-run) | `gradlew.bat run --args="generate screen Home --path path/to/project --dry-run" --console=plain` | `./gradlew run --args="generate screen Home --path path/to/project --dry-run" --console=plain` |
| Add an integration (dry-run) | `gradlew.bat run --args="generate integration room --path path/to/project --dry-run" --console=plain` | `./gradlew run --args="generate integration room --path path/to/project --dry-run" --console=plain` |
| Create a project | `gradlew.bat run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose" --console=plain` | `./gradlew run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose" --console=plain` |
| Create and validate (opt-in) | `gradlew.bat run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate" --console=plain` | `./gradlew run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate" --console=plain` |
| Initialize `acli.yaml` | `gradlew.bat run --args="init path/to/project" --console=plain` | `./gradlew run --args="init path/to/project" --console=plain` |
| Migrate `acli.yaml` (dry-run) | `gradlew.bat run --args="migrate path/to/project --dry-run" --console=plain` | `./gradlew run --args="migrate path/to/project --dry-run" --console=plain` |
| List `acli.yaml` migrations | `gradlew.bat run --args="migrate --list" --console=plain` | `./gradlew run --args="migrate --list" --console=plain` |
| Machine-readable inspect | `gradlew.bat run --args="inspect path/to/project --json" --console=plain` | `./gradlew run --args="inspect path/to/project --json" --console=plain` |
| Build release artifacts (local check) | `gradlew.bat clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain` | `./gradlew clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain` |

### Distribution and installation

Release **v1.1.0** is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.1.0 with `acli-1.1.0.zip`, `acli-1.1.0.tar`, and `SHA256SUMS` (first release **v1.0.0**: https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0); download the assets and verify checksums before running the launcher. To produce and verify a release locally from the repository root (Java 21 required; wrapper only):

```bash
./gradlew clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain
cd build/distributions
sha256sum -c SHA256SUMS
```

```powershell
.\gradlew.bat clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain
```

This produces `acli-1.0.0.zip`, `acli-1.0.0.tar`, and `SHA256SUMS`. Extract an archive and run the platform launcher:

- Windows: `acli-1.0.0\bin\acli.bat --version` (requires Java 21)
- Linux/macOS: `acli-1.0.0/bin/acli --version` (POSIX shell script; requires Java 21)

Archives include `bin/acli`, `bin/acli.bat`, `lib/*.jar`, `LICENSE`, and `NOTICE`, are reproducible across clean builds (timestamps/order normalized), and contain no Android SDK/AGP or secrets. Publishing is tag-driven (`v1.0.0` tag -> `.github/workflows/release.yml`); see [docs/development/release.md](docs/development/release.md) for the full procedure, reproducibility check, rollback, and security guidance.

### Gradle plugin (existing Android Studio projects)

For an existing Kotlin DSL Android project, ACLI can be applied as the `io.github.wendevlife.acli` Gradle plugin and used through the project's own wrapper (`./gradlew acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`). Publishing to the Gradle Plugin Portal/Maven Central is configured and secret-gated (it requires owner publish secrets; see the [publishing runbook](docs/development/gradle-plugin-release.md)); locally you can consume it via `publishToMavenLocal` / the consumer smoke script. Contract: [docs/specifications/gradle-plugin.md](docs/specifications/gradle-plugin.md).

Important current limitations:

- Feature subcommands beyond `inspect`, `validate`, `deps`, `doctor`, `create`, `init`, `migrate`, `setup`, `generate screen`, and `generate integration` do not exist yet. `acli migrate` currently covers `acli.yaml` schema migrations only (`config-v1-to-v2-namespace`, `config-v2-to-v3-structure`, `config-v3-to-v4-backend`; `v1 -> v2 -> v3 -> v4`); project build/dependency migrations are not implemented. It never migrates implicitly: `init` writes schema version 4, the loader accepts versions 1–4, newer schema versions are refused without changes, and an existing backup path blocks migration until resolved. `acli setup` supports catalogue v3 structure groups (single-select `database`, `networking`, `di`, `stateManagement` including `orbit`, `molecule`, and `ballast`, and `backend` `none|firebase|supabase`; `molecule` is Kotlin+Compose only; Kotlin-only structure options; `--backend`; zero-secret Firebase/Supabase configuration where ACLI never writes `google-services.json` or `local.properties`; Groovy DSL/multi-module/automatic removal of hand-edited generated files unsupported; macOS real builds for the catalogue v2/v3 options were not executed in this environment). `generate` supports screens (Compose for Kotlin; XML layout + Activity for Kotlin/Java) and integrations (`room`, `datastore`, `retrofit`, `ktor`, `hilt`, `koin`) for Kotlin projects only; Java integration generation is rejected. The supported catalogue, real-build validation results (Windows/JDK 21/Android SDK, 2026-12-23; macOS arm64/JDK 21/default Android SDK, 2026-12-24), and not-validated notes (Linux real builds, Groovy DSL, custom catalogs, multi-module generation, instrumentation/release-build tests) are in [docs/specifications/generation-matrix.md](docs/specifications/generation-matrix.md). `inspect` is read-only and reports diagnostics without failing the command (exit `0`); it does not expand Version Catalog bundles. `deps` catalog edits do not remove dependency usages that reference a removed alias. `doctor` diagnoses only declared project facts (it does not probe installed JDK/SDK installations or network); `doctor --fix` only applies catalogue-v1 supported `config-mismatch` scalar edits to `acli.yaml` (no compatibility/dependency/build/source auto-fixes). Multi-module diagnostics are read-only and compare only literal/detected facts (unknown/convention-plugin values are skipped); cross-module rules, command integration, and performance expectations are in [docs/specifications/multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md).
- Automation: every command accepts `--json` (single compact deterministic JSON object, schema version `1`, errors on stderr); human output uses Mordant styling on interactive terminals (shared `TerminalUi` colors, badges, section rules) and degrades to plain text without ANSI when redirected/captured; exact wording is not a stability guarantee (use `--json` and exit codes for scripts). JSON is the only structured format (no `--format`/schema files yet); unexpected exceptions exit `4` with a concise stderr message and no stack-trace flag yet. Commands never prompt or read stdin except `acli setup` on an interactive TTY when invoked without explicit selection flags/`--json`. Full contract: [docs/specifications/cli-automation.md](docs/specifications/cli-automation.md).
- Release engineering: **v1.1.0** is published (2026-12-25 UTC; first release **v1.0.0**, 2026-12-23 UTC; patch **v1.0.1**, 2026-12-24 UTC) via the tag-driven release workflow; future releases use `v<semantic-version>` tags and immutable published versions. Distribution launchers require a Java 21 runtime; the POSIX launcher was exercised on macOS locally and in Linux CI/release verification, and the Windows batch launcher was exercised locally. Reproducible archive hashes were verified across clean builds in the same environment; published Linux artifacts have different hashes from local Windows builds, so byte-identical archives across operating systems are not guaranteed. See [docs/development/release.md](docs/development/release.md).
- `acli deps` modifications support single-line literal declarations and inline table catalog entries with inline `version` or `version.ref`; unsupported/multiline forms, dynamic versions, and duplicates are refused rather than rewritten. `--validate` with `FAILED` rolls edits back; `NOT RUN` keeps edits and reports why validation could not run.
- Inspection is static text parsing: custom catalog file names, certain Groovy DSL forms, and dynamically computed values are reported as unknown rather than evaluated.
- `acli create` supports Kotlin+Compose, Kotlin+XML, and Java+XML. Java+Compose is not supported and is rejected. By default `acli create` does not run Gradle; `--validate` is opt-in, requires a configured Android SDK/JDK (detected via `ANDROID_HOME`/`ANDROID_SDK_ROOT`, `local.properties` `sdk.dir`, or the platform default SDK location; otherwise it reports `NOT RUN` with a reason), and exits `1` when validation fails. Generated projects target compileSdk `36`, AGP `9.5.3`, Gradle `9.6.0`, Kotlin `2.4.10` (pinned so Hilt `2.61` can read generated Kotlin metadata; `ACLI-032`).
- `acli init` writes `acli.yaml` schema version 4; the loader/validator accepts schema versions 1–4 (`ACLI-024`, `ACLI-043`, `ACLI-049`, [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)), `acli validate`/`doctor` report `config-invalid` errors and `config-mismatch` warnings, `acli migrate` upgrades older files explicitly (`ACLI-034`, `ACLI-043`, `ACLI-049`), `acli setup` persists schema-v4 structure selections including `backend`, and `generate` uses configuration only as a package/language/UI/namespace fallback. `acli setup` real builds (including catalogue v2 state-management options and catalogue v3 Firebase/Supabase backend options) were verified on Windows only; macOS/Linux setup real builds were not executed in this environment, and the PTY menu smoke runs in CI. Zero-secret configuration: Supabase URL and anon key belong in gitignored `local.properties` (`supabase.url`, `supabase.anonKey`), Firebase config in user-supplied `app/google-services.json`; ACLI never writes credentials, those files, or secret values in `acli.yaml`, generated sources, logs, or JSON.
- `acli validate` rules cover tested AGP 9.x combinations and SDK ordering; unknown/uncovered versions are reported as informational, never guessed. See [compatibility-rules.md](docs/specifications/compatibility-rules.md).
- The generated Windows distribution launcher (`build\install\acli\bin\acli.bat`) requires a **Java 21** runtime because the application is compiled for Java 21. Running it with Java 17 fails; see [docs/development/setup.md](docs/development/setup.md) for selecting Java 21.
- The first wrapper run and dependency resolution require network access.

See [docs/development/testing.md](docs/development/testing.md) and [docs/development/build-system.md](docs/development/build-system.md) for details.

## Contributing

Contributions are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md), then read [AGENTS.md](AGENTS.md) for repository rules that apply to human and AI contributors alike, and [TASK.md](TASK.md) for the operational task tracker.

In short: keep changes focused, add tests for behavior, run the wrapper build before opening a pull request, keep documentation in sync, and never claim tests passed unless they were actually executed.

## Documentation

| Document | Purpose |
| --- | --- |
| [docs/project.md](docs/project.md) | Product overview, vision, goals, users, and scope |
| [docs/architecture.md](docs/architecture.md) | Proposed software architecture (not the current layout) |
| [docs/roadmap.md](docs/roadmap.md) | Planned strategic phases and exit criteria |
| [docs/requirements.md](docs/requirements.md) | Proposed functional and non-functional requirements |
| [docs/development/setup.md](docs/development/setup.md) | Development environment setup |
| [docs/development/coding-standards.md](docs/development/coding-standards.md) | Kotlin, Java, error handling, logging, and documentation conventions |
| [docs/development/testing.md](docs/development/testing.md) | Testing strategy and current test state |
| [docs/development/build-system.md](docs/development/build-system.md) | Gradle, wrapper, dependency, and module conventions |
| [docs/decisions/ADR-001-cli-technology.md](docs/decisions/ADR-001-cli-technology.md) | Accepted CLI technology: Kotlin/JVM + Clikt `5.2.1` + Mordant `3.1.1` |
| [docs/decisions/ADR-002-project-architecture.md](docs/decisions/ADR-002-project-architecture.md) | Proposed project architecture and dependency direction |
| [docs/decisions/ADR-003-code-generation.md](docs/decisions/ADR-003-code-generation.md) | Accepted code generation decision: KotlinPoet `2.5.0` + Mustache compiler `0.9.14` (config parsing per ADR-004) |
| [docs/decisions/ADR-004-configuration-parsing.md](docs/decisions/ADR-004-configuration-parsing.md) | Accepted configuration parsing approach for `acli.yaml` (dependency-free strict subset parser) |
| [docs/decisions/ADR-005-release-licensing.md](docs/decisions/ADR-005-release-licensing.md) | Accepted license, versioning, reproducible packaging, and release governance (Apache-2.0, SemVer tags, checksums, rollback/security) |
| [docs/development/release.md](docs/development/release.md) | Local release build/verification, reproducibility check, tag-driven publishing, rollback and security guidance (`ACLI-037`) |
| [docs/development/gradle-plugin-release.md](docs/development/gradle-plugin-release.md) | Gradle plugin consumer usage, publishing runbook (Plugin Portal/Maven Central), secrets, consumer smoke script, and verification evidence (`ACLI-051`–`ACLI-054`) |
| [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md) | CLI command surface, behavior, and exit-code contract |
| [docs/specifications/cli-automation.md](docs/specifications/cli-automation.md) | Implemented non-interactive, exit-code, stream, and `--json` automation contract + CI smoke usage (`ACLI-036`) |
| [docs/specifications/safe-remediation.md](docs/specifications/safe-remediation.md) | Implemented and verified safe remediation contract and `acli-remediation-catalogue/1` for `doctor --fix` (`ACLI-038`–`ACLI-041`) |
| [docs/specifications/guided-setup.md](docs/specifications/guided-setup.md) | Implemented and verified guided selection/reconfiguration catalogue (v1/v2/v3), schema-v4 persistence, and verification matrix for `acli setup` (`ACLI-042`–`ACLI-050`) |
| [docs/specifications/state-management-options.md](docs/specifications/state-management-options.md) | Implemented and verified extended state-management catalogue v2 (`ACLI-045`–`ACLI-047`) — options/scaffolds, schema/loader decision, dependency/conflict rules, verification matrix, rejected/deferred candidates |
| [docs/specifications/backend-options.md](docs/specifications/backend-options.md) | Implemented and verified catalogue v3 `backend` group (`none\|firebase\|supabase`), schema v4 + `config-v3-to-v4-backend`, zero-secret configuration, verification matrix, and rejected/deferred candidates (`ACLI-048`–`ACLI-050`) |
| [docs/specifications/gradle-plugin.md](docs/specifications/gradle-plugin.md) | Phase 10 Gradle plugin and publishing contract (`ACLI-051`): module layout, plugin surface, publishing plan, compatibility, non-goals |
| [docs/specifications/project-configuration.md](docs/specifications/project-configuration.md) | `acli.yaml` schema versions 1–4, validation rules, and versioned migrations (`ACLI-024`, `ACLI-034`, `ACLI-043`, `ACLI-049`) |
| [docs/specifications/android-support.md](docs/specifications/android-support.md) | Android technology support matrix (implemented/partial/planned) |
| [docs/specifications/generation-matrix.md](docs/specifications/generation-matrix.md) | Implemented generation catalogue, automated matrix coverage, real-build validation results, and limitations (`ACLI-031`–`ACLI-033`) |
| [docs/specifications/multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md) | Implemented multi-module diagnostic rules, command integration, performance expectations, and limitations (`ACLI-035`) |
| [docs/specifications/android-project-detection.md](docs/specifications/android-project-detection.md) | Planned Phase 2 Android project detection catalogue (`ACLI-013`) |
| [docs/specifications/compatibility-rules.md](docs/specifications/compatibility-rules.md) | Implemented compatibility rule catalogue for `acli validate` (`ACLI-025`) |
| [TASK.md](TASK.md) | Operational task tracker with task IDs and evidence |
| [AGENTS.md](AGENTS.md) | Engineering instructions for AI coding agents |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Contribution workflow and review expectations |

Status terms used across the documentation:

- **Implemented** — present in this repository and verified.
- **Planned** — accepted future direction; not built yet.
- **Proposed** — draft design or specification awaiting approval; not built yet.

## License

ACLI is licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Copyright 2026 WenDEVLIFE.

Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License.

Contributions are accepted under the Apache License, Version 2.0 unless explicitly stated otherwise (see [CONTRIBUTING.md](CONTRIBUTING.md)). Third-party runtime dependencies bundled in distributions (Clikt, Mordant, Kotlin stdlib) are Apache-2.0 licensed and retain their artifact metadata. Licensing and release governance are recorded in [ADR-005](docs/decisions/ADR-005-release-licensing.md).
