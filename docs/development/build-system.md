# Build System

ACLI builds with Gradle using the Kotlin DSL and the committed Gradle Wrapper. This document separates what is **implemented** in the build today from **planned** conventions.

## Status summary

| Area | Status | Notes |
| --- | --- | --- |
| Gradle Wrapper | **Implemented** | Gradle `9.3.0` pinned in `gradle/wrapper/gradle-wrapper.properties` |
| Settings plugin | **Implemented** | `org.gradle.toolchains.foojay-resolver-convention` `1.0.0` |
| Kotlin JVM plugin | **Implemented** | `kotlin("jvm") version "2.4.10"` |
| JVM toolchain | **Implemented** | `kotlin { jvmToolchain(21) }` |
| Test task | **Implemented** | `kotlin-test` and JUnit Platform configured; 284 tests execute and pass (CLI, automation contract, inspection, multi-module diagnostics, generator, init, validation, configuration/migration, compatibility, dependency, edit, doctor, generation-plan, generate/integration, generation-matrix, and guided-setup/extended-state-management/backend suites) |
| Version Catalog | **Implemented** | `gradle/libs.versions.toml` centralizes Kotlin, Clikt, Mordant, `kotlin-test`, and `com.gradle.plugin-publish` versions (`ACLI-010`, `ACLI-054`). Settings plugins that cannot resolve catalog aliases stay inline in `settings.gradle.kts` (Foojay resolver and `com.gradleup.nmcp.settings`). resolve catalog aliases |
| `application` plugin / CLI runtime | **Implemented** | `mainClass.set("wendev.acli.MainKt")`; `run`, `installDist`, `distZip`, and `distTar` tasks available (`ACLI-003`) |
| Publishing (`ACLI-054`) | **Implemented** | `maven-publish` + `signing` for `acli-core`/`acli-cli`/`acli-gradle-plugin` (POM metadata, sources/javadoc jars, optional in-memory PGP signing), `com.gradle.plugin-publish` 2.2.1 (Portal) and NMCP 1.6.2 (Central aggregation); local `publishToMavenLocal`/`nmcpCheckAggregationFiles` dry-run and secret-gated release publish job |
| Release engineering | **Implemented** | Apache-2.0 `LICENSE`/`NOTICE` included in distributions; SemVer release version via `-PreleaseVersion`; reproducible archive settings; `releaseArtifacts`/`releaseChecksums` tasks; tag-driven `.github/workflows/release.yml`; **v1.0.0 published** at https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0; see [release.md](release.md) and [ADR-005](../decisions/ADR-005-release-licensing.md) (`ACLI-037`) |
| Multi-module build | **Implemented (`ACLI-052`)** | Root `acli` application/distribution aggregator (depends on `:acli-cli`); `acli-core` (domain/engines/application/configuration, stdlib only, JVM 17 bytecode); `acli-cli` (Clikt/Mordant commands, `Main.kt`, resources, JVM 21); `acli-gradle-plugin` (`java-gradle-plugin` skeleton `io.github.wendevlife.acli`, Gradle API + `acli-core`, JVM 17 bytecode). Additional architecture areas remain proposed in [ADR-002](../decisions/ADR-002-project-architecture.md) |
| CI | **Implemented** | `.github/workflows/ci.yml` runs tests, build, CLI automation smoke, and Linux release-artifact smoke on Java 21; first green run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 (`ACLI-011`, `ACLI-036`, `ACLI-037`) |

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
- `group = "wendev.acli"`; `version` defaults to `1.0-SNAPSHOT` and can be set for releases with `-PreleaseVersion=<semantic-version>` (validated against SemVer before use; see [release.md](release.md)).
- Repositories: `mavenCentral()`.
- Dependencies: `implementation(libs.clikt)`, `implementation(libs.mordant)`, and `testImplementation(libs.kotlin.test)`.
- `application { mainClass.set("wendev.acli.MainKt") }`.
- `distributions.main.contents` includes `LICENSE` and `NOTICE` in addition to `bin/` and `lib/`.
- `kotlin { jvmToolchain(21) }`.
- `tasks.test { useJUnitPlatform() }`.
- `tasks.processResources` expands the `version` placeholder in `src/main/resources/acli.properties`.
- `tasks.withType<AbstractArchiveTask>` sets `preserveFileTimestamps = false` and `reproducibleFileOrder = true` for reproducible archives.
- `releaseChecksums` writes `SHA256SUMS` for the current version's `.tar`/`.zip`; `releaseArtifacts` depends on `distZip`, `distTar`, and `releaseChecksums` (`ACLI-037`).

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
| `gradlew.bat test --console=plain` (or `./gradlew test --console=plain`) | Runs the test task. Verified on 2026-12-30: 284 tests, 0 failures (`build/test-results/test/`). |
| `gradlew.bat run --console=plain` (or `./gradlew run --console=plain`) | Compiles and runs `wendev.acli.MainKt` (`AcliCommand`). Verified: succeeded. |
| `gradlew.bat installDist --console=plain` (or `./gradlew installDist --console=plain`) | Builds the runnable distribution under `build/install/acli/` (includes `LICENSE`/`NOTICE`). Verified: succeeded. The generated Windows launcher requires a Java 21 runtime. |
| `gradlew.bat releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain` (or `./gradlew releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain`) | Builds `acli-1.0.0.zip`, `acli-1.0.0.tar`, and `SHA256SUMS` under `build/distributions/`. Use `clean releaseArtifacts` for a clean release build; omit `-PreleaseVersion` for development snapshot artifacts. Verified on 2026-12-24: reproducible across two clean builds (identical `SHA256SUMS`); invalid versions fail configuration clearly. |

The `build` task succeeding does not mean tests ran or passed; check the test task output and module reports under `acli-core/build/test-results/test/` and `acli-cli/build/test-results/test/` (root has no tests; `./gradlew test` executes module test tasks).

## Multi-module build layout (implemented in `ACLI-052`)

- `:acli-core` — `wendev.acli.core.*` (domain, common, configuration, application) and `wendev.acli.engines.*`; no Clikt/Mordant/AGP dependencies; JVM 17 bytecode; `maven-publish` (`io.github.wendevlife:acli-core`).
- `:acli-cli` — `wendev.acli.cli.*`, `Main.kt`, `AcliVersion.kt`, resources (`acli.properties`, version expanded at build time); depends on `:acli-core` + Clikt/Mordant; JVM 21; `maven-publish` (`io.github.wendevlife:acli-cli`).
- `:acli-gradle-plugin` — `wendev.acli.gradle.*` (`AcliPlugin`, `AcliExtension`, `AcliSetupTask`, `AcliDoctorFixTask`, `AcliValidateTask`, `AcliMigrateTask`; plugin id `io.github.wendevlife.acli`); `java-gradle-plugin`; depends on `:acli-core` + Gradle API; JVM 17 bytecode; TestKit functional tests (`AcliGradlePluginFunctionalTest`).
- Root `acli` — `application` plugin aggregator/distribution (`bin/acli`, `bin/acli.bat`, `lib/*.jar`, `releaseArtifacts`, `SHA256SUMS`); depends on `:acli-cli` to keep the distribution paths unchanged.
- The architecture in [docs/architecture.md](../architecture.md) still proposes areas under `apps/`, `core/`, `engines/`, and `integrations/`. Additional modules are created progressively only when real code and clear dependency boundaries justify them; `core/domain` stays free of I/O/CLI/Android dependencies, engines never depend on the CLI, and no module applies AGP.

## Build reproducibility

Implemented today:

- Wrapper pinned to Gradle `9.3.0`; wrapper scripts and JAR are committed.
- JVM toolchain fixed to 21; toolchain provisioning via Foojay `1.0.0`.
- Official Kotlin code style property (`kotlin.code.style=official`).
- Single repository (Maven Central), no dynamic versions in the build.
- Version Catalog centralizing all dependency/plugin versions (`ACLI-010`).
- Reproducible release archives (`preserveFileTimestamps = false`, `reproducibleFileOrder = true`) plus `SHA256SUMS` via `releaseArtifacts`/`releaseChecksums`; two clean `1.0.0` builds produced identical hashes on Windows/JDK 21 (`ACLI-037`).
- Licensed distributions (Apache-2.0 `LICENSE`/`NOTICE` included) and tag-driven `.github/workflows/release.yml` publishing verified artifacts.
- Build verified through the wrapper on Windows (2026-12-30): `BUILD SUCCESSFUL`; 284 tests passed.
- CI running the wrapper build, tests, CLI automation smoke, and Linux release-artifact smoke on Java 21 (`ACLI-011`, `ACLI-036`, `ACLI-037`; first green run https://github.com/WenDEVLIFE/acli/actions/runs/51085100347).

Planned:

- None for the current phase; future changes that require richer release automation or additional artifacts should update [release.md](release.md), [ADR-005](../decisions/ADR-005-release-licensing.md), and CI.

## Changing the build

- Explain the need and scope before changing plugins, dependencies, repositories, or toolchain settings.
- Keep build changes in their own focused task/commit where possible, with verification output recorded.
- Run `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`) after any build change, plus tests once they exist.
- Update this document, [README.md](../../README.md) status, and [TASK.md](../../TASK.md) when the build changes. Record lasting decisions in an ADR.

## Related documents

- [setup.md](setup.md) — environment setup and wrapper verification
- [release.md](release.md) — licensing, versioning, reproducible artifacts, publishing, rollback, and security
- [ADR-005 — License, Packaging, and Release Governance](../decisions/ADR-005-release-licensing.md)
- [testing.md](testing.md) — testing strategy
- [coding-standards.md](coding-standards.md) — code conventions
- [ADR-002 — Project Architecture](../decisions/ADR-002-project-architecture.md)
- [ADR-001 — CLI Technology](../decisions/ADR-001-cli-technology.md)
- [AGENTS.md](../../AGENTS.md) — Gradle engineering rules for AI agents
