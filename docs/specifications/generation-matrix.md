# Generation Catalogue and Validation Matrix

> **Status: Implemented (`ACLI-031`–`ACLI-033`).** This document records the implemented `acli generate` catalogue, the automated coverage that guards it, and the real-build validation results. Command syntax and options live in [cli-commands.md](cli-commands.md); code generation decisions live in [ADR-003](../decisions/ADR-003-code-generation.md).

## Supported generation catalogue

### Screens (`acli generate screen <Name>`)

| Language | UI toolkit | Generated changes | Supported |
| --- | --- | --- | --- |
| Kotlin | Jetpack Compose | `app/src/main/kotlin/<package>/ui/<Name>Screen.kt` (`@Composable <Name>Screen`) | Yes |
| Kotlin | XML Views | `res/layout/<snake>.xml`, `kotlin/<package>/ui/<Name>Activity.kt`, manifest `<activity>` before `</application>` | Yes |
| Java | XML Views | `res/layout/<snake>.xml`, `java/<package>/ui/<Name>Activity.java`, manifest `<activity>` before `</application>` | Yes |
| Java | Jetpack Compose | None — rejected with exit `2` | No |

### Integrations (`acli generate integration <name>`)

All integration templates target Kotlin projects. Java projects are rejected with exit `2`. Projects must use a Gradle Kotlin DSL app module build file and a Version Catalog (`gradle/libs.versions.toml`).

| Integration | UI coverage | Version Catalog entries | App module changes | Source / manifest |
| --- | --- | --- | --- | --- |
| `room` | Compose, XML | `room-runtime` / `room-ktx` / `room-compiler` `2.8.5`; plugin `ksp` `2.3.16` | `alias(libs.plugins.ksp)`, `implementation` runtime/ktx, `ksp` compiler | `data/local/AppDatabase.kt` (`@Entity`, `@Dao`, `@Database`) |
| `datastore` | Compose, XML | `androidx-datastore-preferences` `1.3.0` | `implementation` preferences | `data/local/UserPreferences.kt` |
| `retrofit` | Compose, XML | `retrofit`, `retrofit-converter-gson` `3.0.0` | `implementation` both | `data/remote/ApiClient.kt` |
| `ktor` | Compose, XML | `ktor-client-core`, `ktor-client-okhttp`, `ktor-client-content-negotiation`, `ktor-serialization-kotlinx-json` `3.5.4` | `implementation` all four | `data/remote/HttpClientFactory.kt` |
| `hilt` | Compose, XML | `hilt-android`, `hilt-compiler` `2.61`; plugins `ksp` `2.3.16`, `hilt` `2.61` | `alias(libs.plugins.ksp)`, `alias(libs.plugins.hilt)`, `implementation` Hilt, `ksp` compiler | `AppApplication.kt` (`@HiltAndroidApp`) + manifest `android:name="<package>.AppApplication"` |
| `koin` | Compose, XML | `koin-android` `4.2.2` (plus `koin-androidx-compose` `4.2.2` for Compose) | `implementation` Koin (plus Compose) | `di/AppModule.kt` |

Notes:

- Version choices are pinned to the generated project baseline (`compileSdk`/`targetSdk` `36`, `minSdk` `24`, AGP `9.5.3`, Gradle `9.6.0`, Kotlin `2.4.10`):
  - Ktor is pinned to `3.5.4` because Ktor `3.6.x` pulls OkHttp `5.5.x`, whose AAR metadata requires `compileSdk` `37`.
  - The generated project Kotlin baseline is `2.4.10` (not `2.5.0`) because Hilt `2.61` rejects Kotlin metadata version `2.5.0` (maximum supported `2.4.0`).
- Shared KSP is reused when already present with the expected plugin id (`room` followed by `hilt` adds only Hilt entries, plugin alias, source, and manifest registration).
- All changes go through the ACLI-030 plan: preview, conflict refusal, atomic apply, optional wrapper validation, and rollback on failure.

## Automated validation matrix

| Combination | Automated coverage |
| --- | --- |
| Screens: Kotlin+Compose / Kotlin+XML / Java+XML | `GenerationMatrixTest` (deterministic dry-run + apply across two fresh projects, clean generated project, duplicate conflict), `GenerateFeatureServiceTest`, `GenerateCommandTest` |
| Screen: Java+Compose rejected | `GenerationMatrixTest`, `GenerateFeatureServiceTest`, `CreateProjectServiceTest` |
| Integrations: 6 integrations × {Kotlin+Compose, Kotlin+XML} | `GenerationMatrixTest` (deterministic dry-run + apply across two fresh projects, Koin Compose vs XML dependency difference, Hilt manifest registration, clean generated project, duplicate refusal), `GenerateIntegrationServiceTest`, `IntegrationPlannerTest` |
| Integrations: combined all-six project × {Compose, XML} | `GenerationMatrixTest` (deterministic combined output, single KSP entry/alias, duplicate refusal) |
| Integrations: Java projects rejected | `GenerationMatrixTest`, `GenerateIntegrationServiceTest`, `GenerateIntegrationCommandTest` |
| Conflicts: duplicate/conflicting catalog entries, plugin alias/id conflicts, existing build references, existing manifest application class, missing files/sections/anchors | `GenerateIntegrationServiceTest`, `IntegrationPlannerTest`, `GenerationMatrixTest` |
| CLI usage, exit codes, help | `GenerateCommandTest`, `GenerateIntegrationCommandTest` |

"Clean generated project" checks run `ProjectInspector`, `DependencyReportBuilder` (no findings), and `ValidateProjectService` (no `ERROR` findings) on each generated project after generation.

## Real-build validation

Environment (Windows): Windows, JDK 21 (`%USERPROFILE%\.jdks\temurin-21`), Android SDK at `E:\Android` (platforms `android-33` through `android-37.0` installed), Gradle Wrapper `9.6.0`, AGP `9.5.3`, Kotlin `2.4.10`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, network available for dependency resolution.

Procedure for every row: `acli create ...` for a fresh project, apply the generated feature/integration with `acli generate ...` (without `--validate`), then run `gradlew.bat assembleDebug testDebugUnitTest --console=plain` in the generated project. Verified on 2026-12-23.

### Screens

| Project combination | Generated change | Result |
| --- | --- | --- |
| Kotlin + Compose | `generate screen Home` (1 change) | BUILD SUCCESSFUL |
| Kotlin + XML | `generate screen Settings` (3 changes) | BUILD SUCCESSFUL |
| Java + XML | `generate screen Profile` (3 changes) | BUILD SUCCESSFUL |
| Java + Compose | Unsupported — creation and screen generation rejected with exit `2` | Not validated (unsupported) |

### Integrations

| Integration | Kotlin + Compose project | Kotlin + XML project | Java project |
| --- | --- | --- | --- |
| Room | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |
| DataStore | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |
| Retrofit | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |
| Ktor | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |
| Hilt | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |
| Koin | BUILD SUCCESSFUL | BUILD SUCCESSFUL | Rejected (exit `2`) |

Additional real-build evidence:

- `acli generate integration room --validate` on a Kotlin+Compose project reported `Build validation: PASSED` (exit `0`), exercising the CLI's own wrapper-validation path.
- A combined Kotlin+Compose project with all six integrations applied built successfully; `acli doctor` reported no project diagnostics.
- `acli create --validate` and `generate screen Home` were re-validated after the Kotlin `2.4.10` template baseline change.

### macOS (2026-12-24)

Environment: macOS 27.2.1 (Darwin arm64), JDK 21.0.11, Android SDK at the platform default `~/Library/Android/sdk` (detected by ACLI without `ANDROID_HOME`/`ANDROID_SDK_ROOT`), Gradle Wrapper `9.6.0`, AGP `9.5.3`, Kotlin `2.4.10`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, network available for dependency resolution.

Procedure: fresh `acli create` project per combination, then `acli generate ... --validate` (which runs the project's own wrapper `assembleDebug testDebugUnitTest --console=plain`); combined projects applied all six integrations and then ran the wrapper directly with `ANDROID_HOME` set to the default SDK path.

| Project combination | Generated change | Result |
| --- | --- | --- |
| Kotlin + Compose | `generate screen Home --validate` | PASSED (exit `0`) |
| Kotlin + XML | `generate screen Settings --validate` | PASSED (exit `0`) |
| Java + XML | `generate screen Profile --validate` | PASSED (exit `0`) |
| Java + Compose | Unsupported — creation and screen generation rejected with exit `2` | Not validated (unsupported) |

| Integration | Kotlin + Compose project | Kotlin + XML project | Java project |
| --- | --- | --- | --- |
| Room | PASSED | PASSED | Rejected (exit `2`) |
| DataStore | PASSED | PASSED | Rejected (exit `2`) |
| Retrofit | PASSED | PASSED | Rejected (exit `2`) |
| Ktor | PASSED | PASSED | Rejected (exit `2`) |
| Hilt | PASSED | PASSED | Rejected (exit `2`) |
| Koin | PASSED | PASSED | Rejected (exit `2`) |

Additional macOS evidence:

- Combined Kotlin+Compose and Kotlin+XML projects with all six integrations applied built successfully (`assembleDebug testDebugUnitTest`); `acli doctor --json` reported `0` findings on both.
- `acli create --validate` (Kotlin+Compose, Kotlin+XML, Java+XML) reported `Build validation: PASSED` with the SDK found only in the platform default location.
- Emulator runtime smoke (API 35 `Pixel_Tablet` arm64 AVD): a Kotlin+Compose project with `generate screen Home` built, installed (`adb install -r app-debug.apk`), and cold-launched `com.example.demo/.MainActivity` (`Status: ok`, `LaunchState: COLD`, `topResumedActivity=...MainActivity`, `0` `FATAL EXCEPTION` lines). A Kotlin+XML project with `generate screen Settings` built and installed; its `SettingsActivity` is declared `android:exported="false"` (by design), so an `adb shell am start` from the shell uid is denied with `SecurityException` as expected.

### Not validated / limitations

- **Platforms:** real builds were executed on Windows and macOS; Linux was not run in this environment (Linux CI runs the automated test suite only).
- **Runtime behavior:** validation covers debug assembly and JVM unit tests (`assembleDebug testDebugUnitTest`); a macOS API 35 emulator cold-launch smoke verified the Kotlin+Compose `MainActivity` and installed the Kotlin+XML APK. No instrumentation tests, runtime API call assertions, or release/minified builds were executed.
- **Unsupported combinations:** Java+Compose projects and integration generation on Java projects are rejected by design.
- **Projects outside the catalogue:** Groovy DSL projects, custom catalog file names, and multi-module generation targets are not covered by the matrix; generation targets the primary app module and `gradle/libs.versions.toml`. Multi-module projects remain inspection/reporting-oriented.
- **Other integrations:** integrations beyond `room`, `datastore`, `retrofit`, `ktor`, `hilt`, and `koin` are rejected as unsupported.
- **Dependency versions:** validation used the pinned versions in the catalogue; newer versions (for example Ktor `3.6.x` with `compileSdk` `36`, or Hilt `2.61` with a Kotlin `2.5.x` project) are not validated and currently conflict.

## Related documents

- [cli-commands.md](cli-commands.md) — `acli generate` syntax, options, and error behavior
- [android-support.md](android-support.md) — Android technology support matrix and boundaries
- [ADR-003-code-generation.md](../decisions/ADR-003-code-generation.md) — code generation decision
- [docs/development/testing.md](../development/testing.md) — testing strategy and test suite state
- [TASK.md](../../TASK.md) — task evidence (`ACLI-031`–`ACLI-033`)
