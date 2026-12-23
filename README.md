# ACLI — Android Command Line Interface

**Android Project Engineering CLI**
_Create. Configure. Engineer. Maintain._

ACLI is a command-line tool for creating, configuring, inspecting, validating, generating, and maintaining native Android projects. Its long-term vision is to be a comprehensive Android project engineering tool that supports projects across the Android project lifecycle.

> **Project status: Phase 4 (Engineering Features) in progress; Phases 1–3 complete.**
> ACLI has `--help`, `-h`, `--version`, read-only **`acli inspect [path]`** (facts, dependencies, diagnostics), **`acli create`** for new Android projects (Kotlin+Compose, Kotlin+XML, Java+XML) using Gradle Kotlin DSL, Version Catalog, and the Gradle wrapper, including optional **`--validate`** (builds/tests the generated project with its own wrapper and reports PASSED/FAILED/NOT RUN), and **`acli init [path]`** to generate `acli.yaml` for an existing Android project from detected facts. The `acli.yaml` schema-v1 loader/validator is implemented (`ACLI-024`) but no CLI command surfaces it yet. `doctor` is still a placeholder; `validate`, `deps`, and `generate` are not implemented. CI builds and tests every push; there are no releases or `LICENSE`.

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

## Planned capabilities

All capabilities below are **Planned** unless marked otherwise. `acli inspect` (read-only project facts), `acli create` (Kotlin/Java + Compose/XML project generation), and `acli init` (`acli.yaml` generation) are partially **Implemented**; the rest are not implemented yet.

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
| Serialization | kotlinx.serialization ([ADR-003](docs/decisions/ADR-003-code-generation.md)) | **Proposed** |
| Configuration format | YAML ([ADR-003](docs/decisions/ADR-003-code-generation.md)) | **Proposed** |
| Kotlin code generation | KotlinPoet ([ADR-003](docs/decisions/ADR-003-code-generation.md)) | **Proposed** |
| Template-driven generation | Mustache ([ADR-003](docs/decisions/ADR-003-code-generation.md)) | **Proposed** |
| Testing | JUnit 5 / Kotlin Test (`kotlin-test` from the Version Catalog; 65 automated tests across CLI, inspection, generation, initialization, configuration, and validation reporting) | **Implemented** |

## Current project status

ACLI is at the very beginning of **Phase 1 — Foundation**. The verified state of the repository is:

| Item | Status | Notes |
| --- | --- | --- |
| Gradle project scaffold | **Implemented** | `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0`; verified with `gradlew.bat --version` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }`; Foojay toolchain resolver `1.0.0` configured in `settings.gradle.kts` |
| Root CLI entry point | **Implemented** | `AcliCommand` in `src/main/kotlin/Main.kt` (`org.example.MainKt`) supports `--help`, `-h`, `--version`, placeholder root output, `doctor` placeholder, and `inspect` |
| Project inspection (`acli inspect`) | **Implemented** | Read-only inspection engine (`org.example.acli.engines.project.ProjectInspector`) and CLI command report modules, plugins, wrapper, Version Catalog, languages, Compose/XML signals, manifest, SDK levels, declared dependencies (literal/catalog/platform/project/kotlin shorthand), and basic diagnostics with evidence and remediation (`ACLI-015`–`ACLI-018`) |
| Project creation (`acli create`) | **Implemented** | Generates deterministic Android projects for Kotlin+Compose, Kotlin+XML, and Java+XML (Gradle Kotlin DSL, Version Catalog, wrapper, manifest, resources, source, unit test) with safe conflict detection and `--dry-run` (`ACLI-019`–`ACLI-021`). Optional `--validate` runs the generated project's own wrapper (`assembleDebug testDebugUnitTest`) with a timeout and reports PASSED/FAILED/NOT RUN honestly (`ACLI-023`). Java+Compose is rejected with exit `2`. Generated projects were verified with real `assembleDebug`/`testDebugUnitTest` builds |
| Project initialization (`acli init`) | **Implemented** | Derives `acli.yaml` (schema version 1) from inspection facts (`rootProject.name`, package/namespace, applicationId, language, UI, Gradle/AGP/Kotlin versions, SDK levels), with `--name/--package/--application-id/--language/--ui` overrides. Refuses non-Android targets and existing `acli.yaml` unless `--force`; writes only `acli.yaml` (`ACLI-022`) |
| Configuration loader (`acli.yaml`) | **Implemented (loader/validator)** | Read-only strict dependency-free schema-v1 parser/validator (`AcliConfigLoader`) with field-path errors and consistency comparison against detected facts (`ACLI-024`, [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)); no CLI command surfaces configuration values yet |
| Gradle build | **Implemented** | `gradlew.bat build --console=plain` succeeds; `test` executes the test suite |
| Version Catalog | **Implemented** | `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` versions (`ACLI-010`) |
| Automated tests | **Implemented** | 65 tests: `AcliHelpTest` (4), `ProjectInspectorTest` (11), `InspectCommandTest` (2), `ProjectGeneratorTest` (4), `CreateProjectServiceTest` (10), `CreateCommandTest` (9), `InitProjectServiceTest` (5), `InitCommandTest` (5), `WrapperBuildValidatorTest` (3), `AcliConfigLoaderTest` (9), `ConfigConsistencyCheckerTest` (3); `gradlew.bat test --console=plain` passes |
| CLI dependencies and commands | **Implemented** (root only) | Gradle `application` plugin, Clikt `5.2.1`, and Mordant `3.1.1` are configured (`ACLI-003`). Feature subcommands are **Planned** |
| Engineering documentation | **Implemented** | This documentation baseline (see [Documentation](#documentation)) |
| CI and releases | **Implemented** (CI) / **Planned** (releases) | GitHub Actions CI builds and tests on Java 21 (first green run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347); no releases; no `LICENSE` file exists yet (see [License](#license)) |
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
| Create a project | `gradlew.bat run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose" --console=plain` | `./gradlew run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose" --console=plain` |
| Create and validate (opt-in) | `gradlew.bat run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate" --console=plain` | `./gradlew run --args="create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate" --console=plain` |
| Initialize `acli.yaml` | `gradlew.bat run --args="init path/to/project" --console=plain` | `./gradlew run --args="init path/to/project" --console=plain` |

Important current limitations:

- Feature subcommands beyond `inspect`, `create`, and `init` (`validate`, `deps`, `generate`) do not exist yet; `doctor` only prints a placeholder message. `inspect` is read-only and reports diagnostics without failing the command (exit `0`); it does not expand Version Catalog bundles.
- Inspection is static text parsing: custom catalog file names, certain Groovy DSL forms, and dynamically computed values are reported as unknown rather than evaluated.
- `acli create` supports Kotlin+Compose, Kotlin+XML, and Java+XML. Java+Compose is not supported and is rejected. By default `acli create` does not run Gradle; `--validate` is opt-in, requires a configured Android SDK/JDK (otherwise it reports `NOT RUN` with a reason), and exits `1` when validation fails. Generated projects target compileSdk `36`, AGP `9.5.3`, Gradle `9.6.0`, Kotlin `2.5.0`.
- `acli init` writes `acli.yaml`; the schema-v1 loader/validator (`ACLI-024`, [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)) loads it read-only, but no CLI command surfaces configuration values yet.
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
| [docs/decisions/ADR-003-code-generation.md](docs/decisions/ADR-003-code-generation.md) | Proposed code and template generation approach |
| [docs/decisions/ADR-004-configuration-parsing.md](docs/decisions/ADR-004-configuration-parsing.md) | Accepted configuration parsing approach for `acli.yaml` (dependency-free strict subset parser) |
| [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md) | Proposed CLI command surface and behavior |
| [docs/specifications/project-configuration.md](docs/specifications/project-configuration.md) | Proposed `acli.yaml` project configuration |
| [docs/specifications/android-support.md](docs/specifications/android-support.md) | Proposed Android technology support |
| [docs/specifications/android-project-detection.md](docs/specifications/android-project-detection.md) | Planned Phase 2 Android project detection catalogue (`ACLI-013`) |
| [TASK.md](TASK.md) | Operational task tracker with task IDs and evidence |
| [AGENTS.md](AGENTS.md) | Engineering instructions for AI coding agents |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Contribution workflow and review expectations |

Status terms used across the documentation:

- **Implemented** — present in this repository and verified.
- **Planned** — accepted future direction; not built yet.
- **Proposed** — draft design or specification awaiting approval; not built yet.

## License

No `LICENSE` file exists in this repository yet. No license has been chosen, and nothing in this repository should be assumed to grant license rights until a license file is added.
