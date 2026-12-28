# Gradle Plugin Usage and Release Runbook

> **Status: Implemented and verified (`ACLI-051`–`ACLI-054`, 2026-12-27; plugin id renamed to `io.github.wendevlife.acli` for v1.2.1, 2026-12-28).** The `io.github.wendevlife.acli` Gradle plugin (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`) is implemented, published locally/dry-run verified, and tested against real Android Studio projects. This runbook covers consumer usage, publishing setup, secrets, CI workflows, verification evidence, and limitations. Contract details live in [gradle-plugin.md](../specifications/gradle-plugin.md).

## Consumer quickstart

Apply the plugin to the **root project** of an existing Android project (Kotlin DSL, `gradle/libs.versions.toml`):

```kotlin
// root build.gradle.kts
plugins {
    id("io.github.wendevlife.acli") version "1.2.1"
}
```

```bash
# preview (writes nothing)
./gradlew acliSetup -Pacli.stateManagement=orbit -Pacli.dryRun=true

# reconfigure structure (existing project; unspecified groups preserve acli.yaml)
./gradlew acliSetup -Pacli.backend=firebase -Pacli.networking=retrofit -Pacli.stateManagement=viewmodel

# read-only validation; fails the build on blocking findings
./gradlew acliValidate

# catalogue-v1 acli.yaml remediation
./gradlew acliDoctorFix -Pacli.dryRun=true
./gradlew acliDoctorFix

# versioned acli.yaml migration (v1 -> v4)
./gradlew acliMigrate -Pacli.dryRun=true
./gradlew acliMigrate
```

- **Selection properties:** `-Pacli.database`, `-Pacli.networking`, `-Pacli.di`, `-Pacli.stateManagement`, `-Pacli.backend` (ids: `none|room|datastore`, `none|retrofit|ktor`, `none|hilt|koin`, `none|viewmodel|orbit|molecule|ballast`, `none|firebase|supabase`). Properties override the `acli { structure { ... } }` extension; unspecified groups preserve the current `acli.yaml` selections.
- **Dry-run:** `-Pacli.dryRun=true|false` (strict; invalid values fail).
- **Validation is the project's Gradle build:** plugin tasks never invoke `./gradlew`; run `./gradlew acliSetup ... assembleDebug testDebugUnitTest` (Gradle reconfigures after script/catalog edits).
- **Non-interactive:** Gradle tasks never prompt; the interactive menu stays in the CLI (`acli setup`).
- **Removing/upgrading the plugin:** generated files (`acli.yaml`, scaffolds, catalog/build edits) are independent of the plugin — removing the `plugins` declaration leaves a normal buildable Gradle project; a newer plugin version reads the same `acli.yaml` and applies idempotent/no-op changes.

## Local build and publish dry-run (no secrets)

```bash
# tests + artifacts
./gradlew test build --console=plain

# publish all modules to ~/.m2 (core, cli, plugin, plugin marker)
./gradlew publishToMavenLocal "-PreleaseVersion=1.2.1" --console=plain

# verify Maven Central aggregation inputs locally (no upload)
./gradlew nmcpCheckAggregationFiles "-PreleaseVersion=1.2.1" --console=plain
```

Expected artifacts under `~/.m2/repository`:

- `io/github/wendevlife/acli-core/<version>/` — jar, sources jar, javadoc jar, module, pom
- `io/github/wendevlife/acli-cli/<version>/` — jar, sources jar, javadoc jar, module, pom
- `io/github/wendevlife/acli-gradle-plugin/<version>/` — jar, sources jar, javadoc jar, module, pom
- `io/github/wendevlife/acli/io.github.wendevlife.acli.gradle.plugin/<version>/` — plugin marker pom

POM metadata (Apache-2.0 license, developer, SCM, project URL) is configured for all publications; signing is enabled automatically only when `SIGNING_KEY` and `SIGNING_PASSWORD` are present.

## Publishing (Gradle Plugin Portal + Maven Central)

Publishing is configured with:

- **Gradle Plugin Portal** — `com.gradle.plugin-publish` `2.2.1` in `acli-gradle-plugin`: `./gradlew publishPlugins` (credentials via `GRADLE_PUBLISH_KEY` / `GRADLE_PUBLISH_SECRET`).
- **Maven Central** — `com.gradleup.nmcp.settings` `1.6.2` in `settings.gradle.kts` aggregating all `maven-publish` publications: `./gradlew nmcpPublishAggregationToCentralPortal` (Central Portal token via `MAVEN_CENTRAL_USERNAME` / `MAVEN_CENTRAL_PASSWORD`).
- **Signing** — Gradle `signing` with in-memory PGP keys (`SIGNING_KEY`, `SIGNING_PASSWORD`) required for Maven Central; local builds skip signing tasks when the secrets are absent.

Manual publish command (only with real credentials):

```bash
GRADLE_PUBLISH_KEY=... GRADLE_PUBLISH_SECRET=... \
MAVEN_CENTRAL_USERNAME=... MAVEN_CENTRAL_PASSWORD=... \
SIGNING_KEY=... SIGNING_PASSWORD=... \
./gradlew publishPlugins nmcpPublishAggregationToCentralPortal "-PreleaseVersion=1.2.1" --console=plain
```

Release versions are immutable; never publish snapshots (`1.0-SNAPSHOT`) or re-use a version. Snapshots/untagged builds stay local only.

### Required repository secrets

| Secret | Used by |
| --- | --- |
| `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` | Gradle Plugin Portal (`publishPlugins`) |
| `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` | Central Portal token (NMCP upload) |
| `SIGNING_KEY`, `SIGNING_PASSWORD` | PGP in-memory signing for Maven Central artifacts |

Secrets are provided only via GitHub repository secrets; never commit or echo them. The release workflow always runs the `publishToMavenLocal` dry-run and marker checks; when any secret is missing, the upload step prints a skip message and succeeds without contacting any repository.

## CI workflows

- **`.github/workflows/ci.yml`** — `build-and-test` runs tests, CLI automation smoke, PTY setup menu smoke, and a `publishToMavenLocal` dry-run verifying the core/cli/plugin artifacts and plugin marker; a separate `gradle-plugin-consumer-smoke` job installs Android SDK platform `36`/build-tools `36.0.0` and runs `.github/scripts/gradle-plugin-consumer-smoke.sh`.
- **`.github/workflows/release.yml`** — `release` builds/tests/verifies and publishes the GitHub release archives; `publish-gradle-plugin` (secret-gated) runs the mavenLocal dry-run and then `publishPlugins nmcpPublishAggregationToCentralPortal` only when all six secrets are configured.

### Consumer smoke script

`.github/scripts/gradle-plugin-consumer-smoke.sh [version]` (requires JDK 21, Android SDK via `ANDROID_HOME`/`ANDROID_SDK_ROOT`, network):

1. Publishes all modules to `mavenLocal`, builds the CLI distribution, and creates a fresh Kotlin+Compose project via `acli create`.
2. Applies `id("io.github.wendevlife.acli") version "<version>"` from `mavenLocal` and runs:
   - `acliSetup -Pacli.backend=firebase` with `--configuration-cache --configuration-cache-problems=fail`; asserts `Applied`, `backend: firebase`, and `FirebaseProvider.kt`.
   - Rerun `acliSetup -Pacli.backend=firebase`; asserts `No changes needed.`
   - `assembleDebug testDebugUnitTest` → `BUILD SUCCESSFUL`.
   - `acliSetup -Pacli.backend=supabase`; asserts `Applied`, `backend: supabase`, `SupabaseProvider.kt`.
   - `acliValidate` → `No compatibility findings.`
   - `assembleDebug testDebugUnitTest` → `BUILD SUCCESSFUL`.
   - Removes the `io.github.wendevlife.acli` plugin declaration and runs `assembleDebug` → `BUILD SUCCESSFUL`.

## Verification evidence (2026-12-27)

Environment: macOS 27.2.1 arm64, JDK 21.0.11, Android SDK default `~/Library/Android/sdk`; CI Ubuntu (`ubuntu-latest`, Temurin 21, Android SDK platform `36` + build-tools `36.0.0`).

> Historical note: these runs predate v1.2.1 (2026-12-28), when the plugin id was still `wendev.acli` and the marker `wendev.acli:wendev.acli.gradle.plugin`. v1.2.1 renamed the plugin id to `io.github.wendevlife.acli` and the marker to `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin` (see below).

| Check | Result |
| --- | --- |
| `./gradlew test build --console=plain` (macOS) | **284 tests, 0 failures** — `acli-core` 190/26 suites, `acli-cli` 85/13 suites, `acli-gradle-plugin` 9/1 suite |
| `./gradlew publishToMavenLocal "-PreleaseVersion=1.2.0-rc.3"` | core/cli/plugin jar + sources + javadoc + module + pom, and marker `wendev.acli:wendev.acli.gradle.plugin` |
| `./gradlew nmcpCheckAggregationFiles "-PreleaseVersion=1.2.0-rc.3"` | `BUILD SUCCESSFUL` (aggregation staged/validated locally, no upload) |
| `bash .github/scripts/gradle-plugin-consumer-smoke.sh 1.2.0-rc.3` (macOS, ACLI-template project AGP `9.5.3`/Gradle `9.6.0`) | firebase setup + no-op + build PASS; supabase switch + validate + build PASS; plugin removal build PASS |
| Android Studio project copy (`~/Projects/DemoCompose`, AGP `9.3.0`/Gradle `9.9.3`, plugin `1.2.0-rc.3` from mavenLocal) | firebase setup/build PASS; supabase setup/build PASS; validate PASS; plugin removal build PASS |
| CI run [52133410542](https://github.com/WenDEVLIFE/acli/actions/runs/52133410542) (branch `feat/acli-054-publishing`) | `Build and test (Java 21)` success; new `Gradle plugin consumer smoke (Java 21, Android SDK)` success on Ubuntu |

## v1.2.1 publishing fix (2026-12-28)

The first real upload attempt (`v1.2.0`) was rejected by the Gradle Plugin Portal before publication with two validation errors:

- Plugin ID `wendev.acli` and group ID `io.github.wendevlife` must share the same top-level namespace (`io.github.wendevlife` or `wendev.acli`).
- The tag `gradle` is forbidden (forbidden tags: `gradle`, `plugin`).

Fix applied for `v1.2.1`:

- Renamed the Gradle plugin id from `wendev.acli` to `io.github.wendevlife.acli` (the Central parent namespace `io.github.wendevlife` covers child namespaces once verified via the `WenDEVLIFE` GitHub account); the Kotlin package `wendev.acli.gradle` and implementation class `wendev.acli.gradle.AcliPlugin` are unchanged.
- Removed the `gradle` tag from `acli-gradle-plugin/build.gradle.kts`; tags are now `android`, `acli`, `project-setup`, `structure`.
- Updated the plugin marker coordinates to `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin:<version>` in `ci.yml`, `release.yml`, the TestKit functional tests, `.github/scripts/gradle-plugin-consumer-smoke.sh`, and the docs.
- Local verification on Windows (JDK 21):
  - `.\gradlew.bat test --console=plain` → `BUILD SUCCESSFUL`, 284 tests, 0 failures (`acli-core` 190/26 suites, `acli-cli` 85/13 suites, `acli-gradle-plugin` 9/1 suite).
  - `.\gradlew.bat publishToMavenLocal "-PreleaseVersion=1.2.1" --console=plain` → `BUILD SUCCESSFUL`; produced `io/github/wendevlife/acli-core/1.2.1/acli-core-1.2.1.pom`, `io/github/wendevlife/acli-gradle-plugin/1.2.1/acli-gradle-plugin-1.2.1.pom`, and marker `io/github/wendevlife/acli/io.github.wendevlife.acli.gradle.plugin/1.2.1/io.github.wendevlife.acli.gradle.plugin-1.2.1.pom` declaring plugin id `io.github.wendevlife.acli` (`groupId io.github.wendevlife.acli`, `artifactId io.github.wendevlife.acli.gradle.plugin`, version `1.2.1`, dependency on `io.github.wendevlife:acli-gradle-plugin:1.2.1`). The old `wendev/acli/wendev.acli.gradle.plugin/1.2.1` marker was not recreated.
- Release `v1.2.1` (2026-12-28, commit `e82b05b`): tag pushed; Release workflow run [52147125007](https://github.com/WenDEVLIFE/acli/actions/runs/52147125007) succeeded (release job + publish job [161250028931](https://github.com/WenDEVLIFE/acli/actions/runs/52147125007/job/161250028931)); GitHub release published with `acli-1.2.1.zip`, `acli-1.2.1.tar`, and `SHA256SUMS`.
  - **Maven Central: published.** NMCP uploaded deployment bundle `9b2180e8-99af-4a9e-9e3b-416303d4d419` with `publishingType=AUTOMATIC`; verified live on Maven Central (`repo1.maven.org`): `io.github.wendevlife:acli-core:1.2.1`, `io.github.wendevlife:acli-cli:1.2.1`, `io.github.wendevlife:acli-gradle-plugin:1.2.1`, and marker `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin:1.2.1`. The marker POM PGP signature verified with the signing key, and a clean consumer project with `pluginManagement { repositories { mavenCentral(); gradlePluginPortal() } }` + `id("io.github.wendevlife.acli") version "1.2.1"` resolved the plugin (`gradlew.bat tasks` → `BUILD SUCCESSFUL`).
  - **Gradle Plugin Portal: submitted for approval.** `publishPlugins` succeeded and reported that the new plugin `io.github.wendevlife.acli` was submitted for approval by Gradle engineers (processing takes a few days; notification by email). Marker resolution through the default `gradlePluginPortal()` repository becomes available after that approval.

## Limitations and not-verified items

- **First real upload timing:** the 2026-12-27 verification session had no publish credentials and covered only `publishToMavenLocal`, `nmcpCheckAggregationFiles`, and the secret-gated workflow's skip/dry-run paths. The first real upload ran on 2026-12-28 with `v1.2.1`: Maven Central is live; Gradle Plugin Portal approval by Gradle engineers is still pending (see the `v1.2.1` section above).
- **Windows real builds not executed:** Linux is covered by the CI consumer job and macOS by local runs; no Windows host/runner verification of the plugin consumer flow was performed. TestKit consumers run on the current Gradle runtime; Gradle `9.6.0` and `9.9.3` are covered by the macOS consumer/Studio runs.
- **Javadoc jars are minimal:** Kotlin sources have no Java Javadoc, so generated `*-javadoc.jar` files contain only `META-INF/MANIFEST.MF`; Maven Central requires the classifier to exist.
- **TestKit fixtures use a stub `com.android.application` plugin** (no AGP runtime dependency); real AGP behavior is covered by the consumer smoke and Studio-project runs.
- **Snapshot publishing and tag immutability:** `nmcpPublishAggregationToCentralPortalSnapshots` exists from NMCP but is not used; snapshots remain local-only. Published versions must never be overwritten.
- **Environment variables are read at configuration time** for NMCP credentials and signing keys; missing credentials simply skip signing/publishing locally and make the release upload step skip.

## Owner actions before first real publish

Completed for `v1.2.1` on 2026-12-28 (items 1–4 above remain the checklist for any future reset):

1. ~~Create a Gradle Plugin Portal API key/secret for the account owning plugin id `io.github.wendevlife.acli`; add `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.~~ Done (`publishPlugins` accepted; plugin approval pending).
2. ~~Verify the `io.github.wendevlife` namespace (GitHub `WenDEVLIFE`) on Central Portal and generate a token; add `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`.~~ Done (Central publish accepted).
3. ~~Provide a PGP signing key + passphrase as `SIGNING_KEY`, `SIGNING_PASSWORD`.~~ Done (signatures verified on Maven Central marker POM).
4. ~~Push a `v<semver>` tag; confirm the `publish-gradle-plugin` job publishes to the Portal and Central, then verify downloaded plugin resolution (`plugins { id("io.github.wendevlife.acli") version "<version>" }`) from a clean consumer project.~~ Done for `v1.2.1`; Portal-side `plugins { }` resolution waits for Gradle Plugin Portal approval (Maven Central resolution verified).

## Related documents

- [gradle-plugin.md](../specifications/gradle-plugin.md) — Gradle plugin and publishing contract
- [release.md](release.md) — CLI release process (archives, checksums, GitHub release)
- [build-system.md](build-system.md) — multi-module build layout
- [TASK.md](../../TASK.md) — Phase 10 tasks and evidence
