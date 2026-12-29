<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/acli-logo-dark.png" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/acli-logo-light.png" />
    <img alt="ACLI — Android Command Line Interface" src="docs/assets/acli-logo-light.png" width="480" />
  </picture>
</p>

<h3 align="center">Android Project Engineering CLI</h3>
<p align="center"><em>Create. Configure. Engineer. Maintain.</em></p>

<p align="center">
  <a href="https://github.com/WenDEVLIFE/acli/releases/tag/v1.2.1"><strong>Latest Release: v1.2.1</strong></a> ·
  <a href="docs/specifications/cli-commands.md">CLI Reference</a> ·
  <a href="docs/specifications/gradle-plugin.md">Gradle Plugin</a> ·
  <a href="docs/development/setup.md">Development Setup</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

---

**ACLI** is a cross-platform command-line tool and Gradle plugin for creating, configuring, inspecting, validating, generating, and maintaining native Android projects. Everything lives in one predictable, scriptable workflow — with **no dependency on the Android Gradle Plugin or Android SDK at runtime**.

- **One workflow, end to end** — `create`, `init`, `inspect`, `validate`, `doctor`, `deps`, `setup`, `generate`, and `migrate` all speak the same config and automation contract.
- **Scriptable by default** — deterministic output, `--json` on every command, and normalized exit codes (`0`/`1`/`2`/`3`/`4`).
- **Safe by construction** — conflict detection, `--dry-run` previews, atomic writes, and rollback when validation fails.
- **Static inspection** — reads project files without executing untrusted build scripts.

> **Project status:** **Complete** — all planned Phases 1–10 (`ACLI-001`–`ACLI-054`) are implemented and verified. Latest release: [**v1.2.1**](https://github.com/WenDEVLIFE/acli/releases/tag/v1.2.1) (first public release: [v1.0.0](https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0)). Maven Central artifacts are published for `v1.2.1`; Gradle Plugin Portal approval is pending.

## Quick start

### 1. Install from the release archive (Java 21 required)

Download `acli-1.2.1.zip` (or `.tar`) and `SHA256SUMS` from the [v1.2.1 release](https://github.com/WenDEVLIFE/acli/releases/tag/v1.2.1), verify checksums, extract, and run the launcher:

```bash
sha256sum -c SHA256SUMS

# macOS / Linux
acli-1.2.1/bin/acli --version

# Windows
acli-1.2.1\bin\acli.bat --version
```

### 2. Build from source

Use the Gradle Wrapper (never a global `gradle` install). Targets JVM toolchain 21; the Foojay resolver can provision it automatically.

```bash
git clone https://github.com/WenDEVLIFE/acli.git
cd acli

# macOS / Linux
./gradlew build --console=plain

# Windows
gradlew.bat build --console=plain
```

When running from source, replace `acli ...` in the table below with `./gradlew run --args="..." --console=plain` (or `gradlew.bat` on Windows).

### 3. Try it

| Goal | Command |
| --- | --- |
| Create a new Android project | `acli create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose` |
| Create and build-validate | `acli create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate` |
| Initialize `acli.yaml` (schema v4) | `acli init path/to/project` |
| Inspect project facts (read-only) | `acli inspect path/to/project` |
| Validate toolchain & compatibility | `acli validate path/to/project` |
| Run consolidated diagnostics | `acli doctor path/to/project` |
| Auto-fix safe `acli.yaml` mismatches | `acli doctor path/to/project --fix --dry-run` |
| Guided structure setup / reconfigure | `acli setup path/to/project` |
| Report dependencies & Version Catalog | `acli deps path/to/project` |
| Edit dependencies (dry-run) | `acli deps add com.example:lib:1.0 --path path/to/project --dry-run` |
| Generate a screen (dry-run) | `acli generate screen Home --path path/to/project --dry-run` |
| Add an integration (dry-run) | `acli generate integration room --path path/to/project --dry-run` |
| List / preview `acli.yaml` migrations | `acli migrate --list` · `acli migrate path/to/project --dry-run` |
| Machine-readable output (any command) | `acli <command> --json` |

## Capabilities

All capabilities below are **Implemented** and verified across the multi-module build (`acli-core`, `acli-cli`, `acli-gradle-plugin`, and root `acli` aggregator):

| Command / Feature | What it does |
| --- | --- |
| `acli create` | Generates deterministic Kotlin+Compose, Kotlin+XML, or Java+XML projects (Gradle Kotlin DSL, Version Catalog, wrapper, manifest, resources, source, unit test) with conflict detection, `--dry-run`, and opt-in `--validate`. |
| `acli init` | Detects Android project facts and writes `acli.yaml` (schema version `4`, including all-`none` structure defaults). |
| `acli inspect` | Read-only report of modules, plugins, wrapper, Version Catalog, languages, Compose/XML signals, manifest, SDK levels, declared dependencies, and diagnostics. |
| `acli validate` | Evaluates the versioned compatibility rule catalogue (`acli-compatibility-rules/1`) across AGP, Gradle, JDK, Kotlin, and SDK levels plus `acli.yaml` consistency. Exits `3` on blocking findings. |
| `acli doctor` | Combines inspection, config, compatibility, and dependency findings by severity. Read-only by default; opt-in `--fix [--dry-run]` applies catalogue-v1 `config-mismatch` scalar edits to `acli.yaml` with rollback. |
| `acli deps` | Reports Version Catalog entries and per-module dependencies with conflict/duplicate detection. Supports safe `deps add/remove/update` and `deps catalog add/update/remove` with `--dry-run`, atomic writes, and optional `--validate` rollback. |
| `acli setup` | Guided single-select structure selection/reconfiguration for Kotlin projects (TTY prompts or explicit flags): `database` (`none\|room\|datastore`), `networking` (`none\|retrofit\|ktor`), `di` (`none\|hilt\|koin`), `stateManagement` (`none\|viewmodel\|orbit\|molecule\|ballast`), and `backend` (`none\|firebase\|supabase`). Persists schema v4 with zero-secret backend configuration. |
| `acli generate screen` | Generates Compose screens (Kotlin) or XML layout + Activity + manifest registration (Kotlin/Java) with `--dry-run`, conflict refusal, and optional `--validate` rollback. |
| `acli generate integration` | Adds Room, DataStore, Retrofit, Ktor, Hilt, or Koin to Kotlin projects via the safe change-plan boundary (catalog entries, plugins, dependencies, deterministic sources, shared KSP reuse). |
| `acli migrate` | Versioned, previewable `acli.yaml` schema migrations (`v1 -> v2 -> v3 -> v4`: `config-v1-to-v2-namespace`, `config-v2-to-v3-structure`, `config-v3-to-v4-backend`) with backup, post-apply validation, and rollback. |
| Multi-module diagnostics | Read-only cross-module checks in `inspect`, `doctor`, and `deps` for duplicate/missing namespaces, SDK/JDK drift, plugin mismatches, and dependency version conflicts. |
| Automation contract | Every command supports `--json` (single compact deterministic JSON object, schema version `1`, errors on stderr) and normalized exit codes (`0` ok, `1` failure, `2` usage, `3` blocking findings, `4` unexpected). |
| Gradle plugin | `io.github.wendevlife.acli` brings `acliSetup`, `acliDoctorFix`, `acliValidate`, and `acliMigrate` directly into existing Kotlin DSL Android projects. |

## Gradle plugin

Apply `io.github.wendevlife.acli` in an existing Kotlin DSL Android project to run ACLI tasks through its own Gradle wrapper:

- `./gradlew acliSetup`
- `./gradlew acliDoctorFix`
- `./gradlew acliValidate`
- `./gradlew acliMigrate`

See [docs/specifications/gradle-plugin.md](docs/specifications/gradle-plugin.md) for the contract and [docs/development/gradle-plugin-release.md](docs/development/gradle-plugin-release.md) for publishing and consumer verification.

## Technology stack

| Area | Choice | Status |
| --- | --- | --- |
| Language / platform | Kotlin/JVM (Kotlin JVM plugin `2.4.10`), JVM toolchain 21 | **Implemented** |
| Build | Gradle Kotlin DSL, Gradle Wrapper `9.3.0`, Version Catalog (`gradle/libs.versions.toml`) | **Implemented** |
| CLI framework | Clikt `5.2.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | **Implemented** |
| Terminal output | Mordant `3.1.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | **Implemented** |
| Configuration parsing | Dependency-free strict YAML-subset loader for schema versions 1–4 ([ADR-004](docs/decisions/ADR-004-configuration-parsing.md)) | **Implemented** |
| Code generation | Deterministic string-builder templates (`KotlinPoet 2.5.0` / `Mustache 0.9.14` approved in [ADR-003](docs/decisions/ADR-003-code-generation.md), not yet added) | **Implemented** |
| Testing | JUnit 5 / Kotlin Test (`284` automated tests across `40` suites, `0` failures) | **Implemented** |
| License | Apache License 2.0 ([LICENSE](LICENSE), [NOTICE](NOTICE)) | **Implemented** |

## Project structure

ACLI is a multi-module Gradle build with strict separation between the CLI runtime and managed Android projects (AGP is never applied to ACLI):

- **`acli-core`** — domain models, engines, application services, and configuration loader (no Clikt/Mordant).
- **`acli-cli`** — Clikt/Mordant command layer, `Main.kt` (`wendev.acli.MainKt`), and CLI resources.
- **`acli-gradle-plugin`** — Gradle plugin `io.github.wendevlife.acli` (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`).
- **Root `acli`** — application and reproducible distribution aggregator (`zip`, `tar`, `SHA256SUMS`).

## Build, test, and release

| Task | macOS / Linux | Windows |
| --- | --- | --- |
| Build | `./gradlew build --console=plain` | `gradlew.bat build --console=plain` |
| Test | `./gradlew test --console=plain` | `gradlew.bat test --console=plain` |
| Run CLI | `./gradlew run --console=plain` | `gradlew.bat run --console=plain` |
| Install distribution | `./gradlew installDist --console=plain` | `gradlew.bat installDist --console=plain` |
| Build release artifacts | `./gradlew clean build releaseArtifacts "-PreleaseVersion=1.2.1" --console=plain` | `gradlew.bat clean build releaseArtifacts "-PreleaseVersion=1.2.1" --console=plain` |

Release publishing is tag-driven (`v<semver>` -> `.github/workflows/release.yml`). Archives include `bin/acli`, `bin/acli.bat`, `lib/*.jar`, `LICENSE`, and `NOTICE` with reproducible timestamps/ordering and `SHA256SUMS`. See [docs/development/release.md](docs/development/release.md) for verification, rollback, and security guidance.

## Key constraints & notes

- **Zero-secret configuration:** ACLI never stores tokens, passwords, or API keys in `acli.yaml`, generated sources, logs, or JSON. Firebase uses user-supplied `app/google-services.json`; Supabase reads `supabase.url` and `supabase.anonKey` from gitignored `local.properties` into `BuildConfig`.
- **Safe writes:** Commands refuse conflicts, never silently overwrite user files, write atomically where supported, and support `--dry-run` and rollback on failed `--validate`.
- **Supported targets:** `acli create` supports Kotlin+Compose, Kotlin+XML, and Java+XML (`Java+Compose` is rejected). `acli setup` and `acli generate integration` target Kotlin projects (`molecule` is Kotlin+Compose only). Generated templates target `compileSdk 36`, AGP `9.5.3`, Gradle `9.6.0`, and Kotlin `2.4.10` (pinned for Hilt `2.61` metadata compatibility).
- **Static inspection:** Project inspection parses files statically without running untrusted build scripts; Groovy DSL edge cases, custom catalog names, and dynamically computed values are reported as unknown.
- **Validation coverage:** Automated tests (`284`) run on every push in CI alongside CLI automation and release-artifact smoke checks. Real builds were verified on Windows (JDK 21/Android SDK) and macOS (arm64/JDK 21/Android SDK); Linux real Android builds, Groovy DSL, custom catalogs, and multi-module generation are not yet validated.

## Documentation

| Area | Documents |
| --- | --- |
| Product & planning | [docs/project.md](docs/project.md) · [docs/roadmap.md](docs/roadmap.md) · [docs/requirements.md](docs/requirements.md) · [TASK.md](TASK.md) |
| Architecture & ADRs | [docs/architecture.md](docs/architecture.md) · [ADR-001](docs/decisions/ADR-001-cli-technology.md) · [ADR-002](docs/decisions/ADR-002-project-architecture.md) · [ADR-003](docs/decisions/ADR-003-code-generation.md) · [ADR-004](docs/decisions/ADR-004-configuration-parsing.md) · [ADR-005](docs/decisions/ADR-005-release-licensing.md) |
| Specifications | [cli-commands.md](docs/specifications/cli-commands.md) · [cli-automation.md](docs/specifications/cli-automation.md) · [project-configuration.md](docs/specifications/project-configuration.md) · [compatibility-rules.md](docs/specifications/compatibility-rules.md) · [safe-remediation.md](docs/specifications/safe-remediation.md) · [guided-setup.md](docs/specifications/guided-setup.md) · [state-management-options.md](docs/specifications/state-management-options.md) · [backend-options.md](docs/specifications/backend-options.md) · [generation-matrix.md](docs/specifications/generation-matrix.md) · [multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md) · [gradle-plugin.md](docs/specifications/gradle-plugin.md) · [android-support.md](docs/specifications/android-support.md) |
| Development & release | [setup.md](docs/development/setup.md) · [coding-standards.md](docs/development/coding-standards.md) · [testing.md](docs/development/testing.md) · [build-system.md](docs/development/build-system.md) · [release.md](docs/development/release.md) · [gradle-plugin-release.md](docs/development/gradle-plugin-release.md) |
| Contributing & rules | [CONTRIBUTING.md](CONTRIBUTING.md) · [AGENTS.md](AGENTS.md) |

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) and [AGENTS.md](AGENTS.md) before opening a pull request: keep changes focused, add automated tests, run the Gradle Wrapper build, and keep documentation in sync.

## License

Licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Copyright 2026 WenDEVLIFE.
