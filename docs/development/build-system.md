# Build System

ACLI builds with Gradle using the Kotlin DSL and the committed Gradle Wrapper. This document separates what is **implemented** in the build today from **planned** conventions.

## Status summary

| Area | Status | Notes |
| --- | --- | --- |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0` pinned in `gradle/wrapper/gradle-wrapper.properties` |
| Settings plugin | **Implemented** | `org.gradle.toolchains.foojay-resolver-convention` `1.0.0` |
| Kotlin JVM plugin | **Implemented** | `kotlin("jvm") version "2.4.10"` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }` |
| Test task | **Implemented** | `kotlin-test` and JUnit Platform configured; 194 tests execute and pass (CLI, automation contract, inspection, multi-module diagnostics, generator, init, validation, configuration/migration, compatibility, dependency, edit, doctor, generation-plan, generate/integration, and generation-matrix suites) |
| Version Catalog | **Implemented** | `gradle/libs.versions.toml` centralizes Kotlin, Clikt, Mordant, and `kotlin-test` versions (`ACLI-010`). The Foojay settings plugin stays inline in `settings.gradle.kts` because settings plugins cannot resolve catalog aliases |
| `application` plugin / CLI runtime | **Implemented** | `mainClass.set("org.example.MainKt")`; `run` and `installDist` tasks available (`ACLI-003`) |
| Multi-module build | **Proposed** | One root module today; module layout proposed in [ADR-002](../decisions/ADR-002-project-architecture.md) |
| CI | **Implemented** | `.github/workflows/ci.yml` runs tests and build on Java 21; first green run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 (`ACLI-011`) |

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
- The Foojay plugin version stays inline in `settings.gradle.kts`: Gradle resolves the `plugins {}` block of a settings script before the version catalog is available, so `alias(libs.plugins...)` fails with `Unresolved reference 'libs'` there. The version is not duplicated in the catalog.

### `build.gradle.kts`

- Applies `alias(libs.plugins.kotlin.jvm)` and `application`.
- `group = "org.example"`, `version = "1.0-SNAPSHOT"`.
- Repositories: `mavenCentral()`.
- Dependencies: `implementation(libs.clikt)`, `implementation(libs.mordant)`, and `testImplementation(libs.kotlin.test)`.
- `application { mainClass.set("org.example.MainKt") }`.
- `kotlin { jvmToolchain(21) }`.
- `tasks.test { useJUnitPlatform() }`.
- `tasks.processResources` expands the `version` placeholder in `src/main/resources/acli.properties`.

### `gradle/libs.versions.toml`

- `[versions]`: `kotlin = "2.4.10"`, `clikt = "5.2.1"`, `mordant = "3.1.1"`.
- `[libraries]`: `clikt`, `mordant`, and `kotlin-test` (`org.jetbrains.kotlin:kotlin-test`, `version.ref = "kotlin"`).
- `[plugins]`: `kotlin-jvm` (`org.jetbrains.kotlin.jvm`).
- Every dependency/plugin version used by `build.gradle.kts` comes from the catalog; no version is repeated inline.

### `gradle.properties`

- `kotlin.code.style=official`.

No other build configuration exists: no Android Gradle Plugin, no extra repositories.

## Gradle Kotlin DSL conventions

- Build logic stays in `.gradle.kts` files; do not convert to Groovy.
- Prefer the type-safe Kotlin DSL over string-based configuration or `extra` properties.
- Keep build scripts minimal and declarative. Put reusable build logic in convention plugins only when multiple modules genuinely need it (planned, later).
- Do not add configuration cache/configuration-on-demand flags or JVM args speculatively; configuration cache is not enabled (Gradle's "Consider enabling configuration cache" console message is advisory only).
- Every plugin, repository, or dependency addition must be required by a task and justified. Build changes are never drive-by edits.

## Plugin management

| Plugin | Version | Where | Status |
| --- | --- | --- | --- |
| `org.gradle.toolchains.foojay-resolver-convention` | `1.0.0` (inline in `settings.gradle.kts`) | `settings.gradle.kts` | **Implemented** |
| `org.jetbrains.kotlin.jvm` | `2.4.10` (catalog `kotlin-jvm`) | `build.gradle.kts` via `libs.plugins.kotlin.jvm` | **Implemented** |
| Gradle `application` plugin | bundled with Gradle | `build.gradle.kts` (`ACLI-003`) | **Implemented** |

The Android Gradle Plugin (AGP) is **never applied to the ACLI build or runtime**; it belongs only to Android projects that ACLI creates, inspects, or manages.

Plugin versions declared in `build.gradle.kts` come from the catalog's `[plugins]` section. Settings plugins in `settings.gradle.kts` stay inline because the catalog is not available when the settings `plugins {}` block is resolved.

## Dependency declaration

- Current dependencies from Maven Central, declared through the version catalog: `libs.clikt`, `libs.mordant`, and `libs.kotlin.test`.
- **Approved and implemented ([ADR-001](../decisions/ADR-001-cli-technology.md), `ACLI-014` / `ACLI-003`):** Clikt `5.2.1` (`com.github.ajalt.clikt:clikt:5.2.1`) and Mordant `3.1.1` (`com.github.ajalt.mordant:mordant:3.1.1`). Note: `kotlin-stdlib` is declared at `2.4.10` through the Kotlin plugin and resolved to `2.4.21` via Gradle conflict resolution.
- **Approved for generation, not yet added ([ADR-003](../decisions/ADR-003-code-generation.md), Accepted 2026-12-23; `ACLI-029`):** KotlinPoet `2.5.0` (`com.squareup:kotlinpoet:2.5.0`) and Mustache compiler `0.9.14` (`com.github.spullara.mustache.java:compiler:0.9.14`), both Apache-2.0. Add them through the Version Catalog when generation code needs them (`ACLI-031`/`ACLI-032`); KotlinPoet `2.5.0` declares `kotlin-stdlib` `2.5.0` at runtime, so verify resolved stdlib alignment against the project's Kotlin plugin (`2.4.10`) when added.
- **Not adopted:** kotlinx.serialization and a YAML library; `acli.yaml` parsing uses the dependency-free loader recorded in [ADR-004](../decisions/ADR-004-configuration-parsing.md).
- **Implemented** test suite: JUnit 5 / Kotlin Test through `kotlin-test` in the catalog (see [testing.md](testing.md)).
- Add a dependency only when a task needs it and the choice is approved/justified (see [ADR-001](../decisions/ADR-001-cli-technology.md) and [ADR-003](../decisions/ADR-003-code-generation.md)).
- Prefer stable releases; avoid dynamic versions (`+`, `latest.release`), snapshots, and unmaintained libraries. Check license compatibility before adoption.
- Keep dependency scopes honest: runtime, compile-only, and test dependencies must not be mixed. CLI runtime dependencies never include AGP.

### Version Catalog conventions

- File: `gradle/libs.versions.toml` (**Implemented**, `ACLI-010`).
- Structure: `[versions]`, `[libraries]`, `[plugins]` sections; every version defined once and referenced by alias.
- Naming: kebab-case aliases (for example `kotlin-jvm`, `kotlin-test`); plugin aliases end in the plugin purpose; avoid ambiguous abbreviations.
- Build scripts reference catalog aliases (`libs.plugins.kotlin.jvm`, `libs.clikt`, `libs.mordant`, `libs.kotlin.test`) instead of inline coordinates.
- Add new dependencies and plugin versions to the catalog, not inline in build scripts. The one documented exception is the Foojay settings plugin in `settings.gradle.kts`, which Gradle resolves before the catalog is available.

## Tasks and lifecycle

Gradle's base/Kotlin JVM lifecycle tasks are available, including `build`, `assemble`, `check`, `test`, `jar`, and `clean`, plus `tasks`.

| Command | What it does today |
| --- | --- |
| `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) | Compiles, assembles, and runs `check`, including `test`. Verified with the catalog on 2026-12-22: `BUILD SUCCESSFUL`. |
| `gradlew.bat test --console=plain` (or `./gradlew test --console=plain`) | Runs the test task. Verified on 2026-12-23: 194 tests, 0 failures (`build/test-results/test/`). |
| `gradlew.bat run --console=plain` (or `./gradlew run --console=plain`) | Compiles and runs `org.example.MainKt` (`AcliCommand`). Verified: succeeded. |
| `gradlew.bat installDist --console=plain` (or `./gradlew installDist --console=plain`) | Builds the runnable distribution under `build/install/acli/`. Verified: succeeded. The generated Windows launcher requires a Java 21 runtime. |

The `build` task succeeding does not mean tests ran or passed; check the test task output and `build/test-results/test/`.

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
- Version Catalog centralizing all dependency/plugin versions (`ACLI-010`).
- Build verified through the wrapper on Windows (2026-12-23): `BUILD SUCCESSFUL`; 194 tests passed.
- CI running the wrapper build and tests on Java 21 (`ACLI-011`; first green run https://github.com/WenDEVLIFE/acli/actions/runs/51085100347).

Planned:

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
