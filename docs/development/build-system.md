# Build System

ACLI builds with Gradle using the Kotlin DSL and the committed Gradle Wrapper. This document separates what is **implemented** in the build today from **planned** conventions.

## Status summary

| Area | Status | Notes |
| --- | --- | --- |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0` pinned in `gradle/wrapper/gradle-wrapper.properties` |
| Settings plugin | **Implemented** | `org.gradle.toolchains.foojay-resolver-convention` `1.0.0` |
| Kotlin JVM plugin | **Implemented** | `kotlin("jvm") version "2.4.10"` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }` |
| Test task | **Implemented** | Test task and `kotlin("test")` configured; no tests exist (`:test NO-SOURCE`) |
| Version Catalog | **Planned** | `gradle/libs.versions.toml` does **not** exist yet (`ACLI-010`) |
| `application` plugin / CLI runtime | **Planned** | No `run` task; tracked as `ACLI-003` |
| Multi-module build | **Proposed** | One root module today; module layout proposed in [ADR-002](../decisions/ADR-002-project-architecture.md) |
| CI | **Planned** | No `.github/` workflows (`ACLI-011`) |

## Gradle Wrapper (wrapper-first)

- **Always use the wrapper**, never a globally installed Gradle:
  - Windows: `gradlew.bat`
  - macOS / Linux: `./gradlew`
- The wrapper is pinned to **Gradle 9.3.0** (`distributionUrl=.../gradle-9.3.0-bin.zip`). Tracked wrapper files: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`.
- `gradlew.bat --version` reported Gradle `9.3.0` when verified on Windows (2026-12-21). The Unix `gradlew` script is present but was not exercised in that verification.
- Upgrade the wrapper only as a deliberate, documented change (not as a side effect of another task), and verify the build with the wrapper afterward.
- The wrapper download on first use and dependency resolution require network access.

## Current build configuration

### `settings.gradle.kts`

- Applies `org.gradle.toolchains.foojay-resolver-convention` version `1.0.0`, enabling toolchain auto-provisioning through Foojay.
- Sets `rootProject.name = "acli"`.

### `build.gradle.kts`

- Applies `kotlin("jvm") version "2.4.10"`.
- `group = "org.example"`, `version = "1.0-SNAPSHOT"`.
- Repositories: `mavenCentral()`.
- Dependencies: `testImplementation(kotlin("test"))` only.
- `kotlin { jvmToolchain(21) }`.
- `tasks.test { useJUnitPlatform() }`.

### `gradle.properties`

- `kotlin.code.style=official`.

No other build configuration exists: no `application` plugin, no CLI libraries, no version catalog, no Android Gradle Plugin, no extra repositories.

## Gradle Kotlin DSL conventions

- Build logic stays in `.gradle.kts` files; do not convert to Groovy.
- Prefer the type-safe Kotlin DSL over string-based configuration or `extra` properties.
- Keep build scripts minimal and declarative. Put reusable build logic in convention plugins only when multiple modules genuinely need it (planned, later).
- Do not add configuration cache/configuration-on-demand flags or JVM args speculatively; configuration cache is not enabled (Gradle's "Consider enabling configuration cache" console message is advisory only).
- Every plugin, repository, or dependency addition must be required by a task and justified. Build changes are never drive-by edits.

## Plugin management

| Plugin | Version | Where | Status |
| --- | --- | --- | --- |
| `org.gradle.toolchains.foojay-resolver-convention` | `1.0.0` | `settings.gradle.kts` | **Implemented** |
| `kotlin("jvm")` | `2.4.10` | `build.gradle.kts` | **Implemented** |
| Gradle `application` plugin | — | `build.gradle.kts` (`ACLI-003`) | **Planned** |

The Android Gradle Plugin (AGP) is **never applied to the ACLI build or runtime**; it belongs only to Android projects that ACLI creates, inspects, or manages.

When a version catalog is adopted, plugin versions should come from the catalog's `[plugins]` section where Gradle supports it (settings plugins may need separate handling and should remain documented).

## Dependency declaration

- Current dependencies: only `testImplementation(kotlin("test"))` from Maven Central.
- **Approved (not yet added):** Clikt `5.2.1` (`com.github.ajalt.clikt:clikt:5.2.1`) and Mordant `3.1.1` (`com.github.ajalt.mordant:mordant:3.1.1`), accepted in [ADR-001](../decisions/ADR-001-cli-technology.md) (`ACLI-014`) for addition in `ACLI-003`.
- **Proposed** ACLI libraries (pending [ADR-003](../decisions/ADR-003-code-generation.md) acceptance) — **not yet added, and exact coordinates/versions are not yet chosen**: kotlinx.serialization, a YAML library (not yet chosen), KotlinPoet, and Mustache.
- **Planned** test suites: JUnit 5 / Kotlin Test (the test task and `kotlin("test")` are configured, but no test suite exists).
- Add a dependency only when a task needs it and the choice is approved/justified (see [ADR-001](../decisions/ADR-001-cli-technology.md) and [ADR-003](../decisions/ADR-003-code-generation.md)).
- Prefer stable releases; avoid dynamic versions (`+`, `latest.release`), snapshots, and unmaintained libraries. Check license compatibility before adoption.
- Keep dependency scopes honest: runtime, compile-only, and test dependencies must not be mixed. CLI runtime dependencies never include AGP.

### Version Catalog conventions (planned)

- Planned file: `gradle/libs.versions.toml` (does not exist yet; adoption tracked as `ACLI-010`).
- Structure: `[versions]`, `[libraries]`, `[plugins]` sections; every version defined once and referenced by alias.
- Naming: kebab-case aliases (for example `kotlin-jvm`, `kotlinx-serialization-json`); plugin aliases end in the plugin purpose; avoid ambiguous abbreviations.
- Build scripts reference catalog aliases (`libs.plugins...`, `libs....`) instead of inline coordinates.
- Until the catalog exists, follow the current inline style and do not create a partial catalog by hand outside `ACLI-010`.

## Tasks and lifecycle

Gradle's base/Kotlin JVM lifecycle tasks are available, including `build`, `assemble`, `check`, `test`, `jar`, and `clean`, plus `tasks`.

| Command | What it does today |
| --- | --- |
| `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) | Compiles, assembles, and runs `check`. Verified on 2026-12-21: `BUILD SUCCESSFUL`; `:test NO-SOURCE`. |
| `gradlew.bat test --console=plain` (or `./gradlew test --console=plain`) | Runs the test task. No test sources exist, so it reports `NO-SOURCE`. |
| `gradlew.bat run` | **Not available** — the `application` plugin is not applied. |

The `build` task succeeding does not mean tests ran or passed.

## Multi-module build strategy (proposed)

- The architecture in [docs/architecture.md](../architecture.md) proposes areas under `apps/`, `core/`, `engines/`, and `integrations/`. These are **not Gradle modules today**; the repository has one root module.
- Create modules **progressively**, when real code and clear dependency boundaries justify a split. Do not create empty or speculative modules.
- When modules are introduced:
  - `core/domain` stays free of I/O, CLI, and Android dependencies.
  - `apps/acli-cli` is the only composition root and depends on engines/integrations through contracts.
  - Engines never depend on the CLI; no module applies AGP.
  - Module names and directories follow [ADR-002](../decisions/ADR-002-project-architecture.md).
- Until then, organize code by package rather than by premature Gradle splits.

## Build reproducibility

Implemented today:

- Wrapper pinned to Gradle `9.3.0`; wrapper scripts and JAR are committed.
- JVM toolchain fixed to 21; toolchain provisioning via Foojay `1.0.0`.
- Official Kotlin code style property (`kotlin.code.style=official`).
- Single repository (Maven Central), no dynamic versions in the build.
- Build verified through the wrapper on Windows (2026-12-21): `BUILD SUCCESSFUL`, `:test NO-SOURCE`.

Planned:

- Version Catalog centralizing all dependency/plugin versions (`ACLI-010`).
- CI running the wrapper build and tests (`ACLI-011`).
- Reproducible generation output (deterministic ordering, formatting, and line endings) once generation exists — see [ADR-003](../decisions/ADR-003-code-generation.md).

## Changing the build

- Explain the need and scope before changing plugins, dependencies, repositories, or toolchain settings.
- Keep build changes in their own focused task/commit where possible, with verification output recorded.
- Run `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) after any build change, plus tests once they exist.
- Update this document, [README.md](../../README.md) status, and [TASK.md](../../TASK.md) when the build changes. Record lasting decisions in an ADR.

## Related documents

- [setup.md](setup.md) — environment setup and wrapper verification
- [testing.md](testing.md) — testing strategy
- [coding-standards.md](coding-standards.md) — code conventions
- [ADR-002 — Project Architecture](../decisions/ADR-002-project-architecture.md)
- [ADR-001 — CLI Technology](../decisions/ADR-001-cli-technology.md)
- [AGENTS.md](../../AGENTS.md) — Gradle engineering rules for AI agents
