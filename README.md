# ACLI — Android Command Line Interface

**Android Project Engineering CLI**
_Create. Configure. Engineer. Maintain._

ACLI is a command-line tool for creating, configuring, inspecting, validating, generating, and maintaining native Android projects. Its long-term vision is to be a comprehensive Android project engineering tool that supports projects across the Android project lifecycle.

> **Project status: early development — Phase 1 (Foundation), in progress.**
> ACLI has a bootstrapped root CLI (`AcliCommand` using Clikt `5.2.1` and Mordant `3.1.1`) via the Gradle `application` plugin (`org.example.MainKt`). `--help`, `-h`, and `--version` work and are covered by automated tests; a `doctor` placeholder subcommand exists. **No feature subcommands are implemented**, CI is scaffolded but has not run yet, and there are no releases or `LICENSE`.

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

All capabilities below are **Planned** unless marked otherwise. None is implemented yet.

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
| Testing | JUnit 5 / Kotlin Test (`kotlin-test` from the Version Catalog; `AcliHelpTest` with 4 tests) | **Implemented** |

## Current project status

ACLI is at the very beginning of **Phase 1 — Foundation**. The verified state of the repository is:

| Item | Status | Notes |
| --- | --- | --- |
| Gradle project scaffold | **Implemented** | `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0`; verified with `gradlew.bat --version` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }`; Foojay toolchain resolver `1.0.0` configured in `settings.gradle.kts` |
| Root CLI entry point | **Implemented** | `AcliCommand` in `src/main/kotlin/Main.kt` (`org.example.MainKt`) uses Clikt `5.2.1` and a Mordant `3.1.1` `Terminal`; supports `--help`, `-h`, `--version`, placeholder root output, and a `doctor` placeholder |
| Gradle build | **Implemented** | `gradlew.bat build --console=plain` succeeds; `test` executes the test suite |
| Version Catalog | **Implemented** | `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` versions (`ACLI-010`) |
| Automated tests | **Implemented** | `src/test/kotlin/AcliHelpTest.kt` covers root help, short help, `doctor --help`, and `--version`; `gradlew.bat test --console=plain` ran 4 tests with 0 failures |
| CLI dependencies and commands | **Implemented** (root only) | Gradle `application` plugin, Clikt `5.2.1`, and Mordant `3.1.1` are configured (`ACLI-003`). Feature subcommands are **Planned** |
| Engineering documentation | **Implemented** | This documentation baseline (see [Documentation](#documentation)) |
| CI and releases | **Planned** | `.github/workflows/ci.yml` is scaffolded (`ACLI-011`) but no CI run has been observed; no releases; no `LICENSE` file exists yet (see [License](#license)) |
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

Important current limitations:

- Feature subcommands (`create`, `init`, `inspect`, `validate`, `deps`, `generate`) do not exist yet; `doctor` only prints a placeholder message. `--help`, `-h`, and `--version` work.
- The CI workflow (`.github/workflows/ci.yml`) has not produced an observed run yet.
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
