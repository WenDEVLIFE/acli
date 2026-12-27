# Gradle Plugin Usage and Release Runbook

> **Status: Implemented and verified (`ACLI-051`–`ACLI-054`, 2026-12-27).** The `wendev.acli` Gradle plugin (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`) is implemented, published locally/dry-run verified, and tested against real Android Studio projects. This runbook covers consumer usage, publishing setup, secrets, CI workflows, verification evidence, and limitations. Contract details live in [gradle-plugin.md](../specifications/gradle-plugin.md).

## Consumer quickstart

Apply the plugin to the **root project** of an existing Android project (Kotlin DSL, `gradle/libs.versions.toml`):

```kotlin
// root build.gradle.kts
plugins {
    id("wendev.acli") version "1.2.0"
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
./gradlew publishToMavenLocal "-PreleaseVersion=1.2.0-rc.1" --console=plain

# verify Maven Central aggregation inputs locally (no upload)
./gradlew nmcpCheckAggregationFiles "-PreleaseVersion=1.2.0-rc.1" --console=plain
```

Expected artifacts under `~/.m2/repository`:

- `io/github/wendevlife/acli-core/<version>/` — jar, sources jar, javadoc jar, module, pom
- `io/github/wendevlife/acli-cli/<version>/` — jar, sources jar, javadoc jar, module, pom
- `io/github/wendevlife/acli-gradle-plugin/<version>/` — jar, sources jar, javadoc jar, module, pom
- `wendev/acli/wendev.acli.gradle.plugin/<version>/` — plugin marker pom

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
./gradlew publishPlugins nmcpPublishAggregationToCentralPortal "-PreleaseVersion=1.2.0" --console=plain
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
2. Applies `id("wendev.acli") version "<version>"` from `mavenLocal` and runs:
   - `acliSetup -Pacli.backend=firebase` with `--configuration-cache --configuration-cache-problems=fail`; asserts `Applied`, `backend: firebase`, and `FirebaseProvider.kt`.
   - Rerun `acliSetup -Pacli.backend=firebase`; asserts `No changes needed.`
   - `assembleDebug testDebugUnitTest` → `BUILD SUCCESSFUL`.
   - `acliSetup -Pacli.backend=supabase`; asserts `Applied`, `backend: supabase`, `SupabaseProvider.kt`.
   - `acliValidate` → `No compatibility findings.`
   - `assembleDebug testDebugUnitTest` → `BUILD SUCCESSFUL`.
   - Removes the `wendev.acli` plugin declaration and runs `assembleDebug` → `BUILD SUCCESSFUL`.

## Verification evidence (2026-12-27)

Environment: macOS 27.2.1 arm64, JDK 21.0.11, Android SDK default `~/Library/Android/sdk`; CI Ubuntu (`ubuntu-latest`, Temurin 21, Android SDK platform `36` + build-tools `36.0.0`).

| Check | Result |
| --- | --- |
| `./gradlew test build --console=plain` (macOS) | **284 tests, 0 failures** — `acli-core` 190/26 suites, `acli-cli` 85/13 suites, `acli-gradle-plugin` 9/1 suite |
| `./gradlew publishToMavenLocal "-PreleaseVersion=1.2.0-rc.3"` | core/cli/plugin jar + sources + javadoc + module + pom, and marker `wendev.acli:wendev.acli.gradle.plugin` |
| `./gradlew nmcpCheckAggregationFiles "-PreleaseVersion=1.2.0-rc.3"` | `BUILD SUCCESSFUL` (aggregation staged/validated locally, no upload) |
| `bash .github/scripts/gradle-plugin-consumer-smoke.sh 1.2.0-rc.3` (macOS, ACLI-template project AGP `9.5.3`/Gradle `9.6.0`) | firebase setup + no-op + build PASS; supabase switch + validate + build PASS; plugin removal build PASS |
| Android Studio project copy (`~/Projects/DemoCompose`, AGP `9.3.0`/Gradle `9.9.3`, plugin `1.2.0-rc.3` from mavenLocal) | firebase setup/build PASS; supabase setup/build PASS; validate PASS; plugin removal build PASS |
| CI run [52133410542](https://github.com/WenDEVLIFE/acli/actions/runs/52133410542) (branch `feat/acli-054-publishing`) | `Build and test (Java 21)` success; new `Gradle plugin consumer smoke (Java 21, Android SDK)` success on Ubuntu |

## Limitations and not-verified items

- **Actual upload not executed in this session:** no Gradle Plugin Portal or Maven Central credentials were configured; publish was verified only through `publishToMavenLocal`, `nmcpCheckAggregationFiles`, and the secret-gated release workflow's skip/dry-run paths. First real publish requires the owner actions below.
- **Windows real builds not executed:** Linux is covered by the CI consumer job and macOS by local runs; no Windows host/runner verification of the plugin consumer flow was performed. TestKit consumers run on the current Gradle runtime; Gradle `9.6.0` and `9.9.3` are covered by the macOS consumer/Studio runs.
- **Javadoc jars are minimal:** Kotlin sources have no Java Javadoc, so generated `*-javadoc.jar` files contain only `META-INF/MANIFEST.MF`; Maven Central requires the classifier to exist.
- **TestKit fixtures use a stub `com.android.application` plugin** (no AGP runtime dependency); real AGP behavior is covered by the consumer smoke and Studio-project runs.
- **Snapshot publishing and tag immutability:** `nmcpPublishAggregationToCentralPortalSnapshots` exists from NMCP but is not used; snapshots remain local-only. Published versions must never be overwritten.
- **Environment variables are read at configuration time** for NMCP credentials and signing keys; missing credentials simply skip signing/publishing locally and make the release upload step skip.

## Owner actions before first real publish

1. Create a Gradle Plugin Portal API key/secret for the account owning plugin id `wendev.acli`; add `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.
2. Verify the `io.github.wendevlife` namespace (GitHub `WenDEVLIFE`) on Central Portal and generate a token; add `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`.
3. Provide a PGP signing key + passphrase as `SIGNING_KEY`, `SIGNING_PASSWORD`.
4. Push a `v<semver>` tag; confirm the `publish-gradle-plugin` job publishes to the Portal and Central, then verify downloaded plugin resolution (`plugins { id("wendev.acli") version "<version>" }`) from a clean consumer project.

## Related documents

- [gradle-plugin.md](../specifications/gradle-plugin.md) — Gradle plugin and publishing contract
- [release.md](release.md) — CLI release process (archives, checksums, GitHub release)
- [build-system.md](build-system.md) — multi-module build layout
- [TASK.md](../../TASK.md) — Phase 10 tasks and evidence
