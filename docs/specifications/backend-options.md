# Firebase and Supabase Backend Options Contract

> **Status: Implemented and verified (ACLI-048–ACLI-050, 2026-12-27).** `acli setup` implements catalogue v3 (`acli-structure-catalogue/3`) with the single-select `backend` group (`none|firebase|supabase`), `acli.yaml` schema v4 and `config-v3-to-v4-backend`, zero-secret configuration, and verified real-build results on Windows/JDK 21/Android SDK and macOS 27.2.1 arm64/JDK 21/default Android SDK (automated suite and Linux CI PTY smoke included).

This document defines catalogue v3 (`acli-structure-catalogue/3`): the single-select `backend` structure group (`none|firebase|supabase`), the `acli.yaml` schema-v4 decision, the zero-secret configuration contract, and the compatibility/verification evidence. The contract was defined in `ACLI-048` (2026-12-25) from metadata/docs research; `ACLI-049` implemented it and `ACLI-050` added the extended PTY smoke coverage, documentation closeout, and verification matrix. Real `--validate` builds for the pinned artifacts were executed and passed in `ACLI-049`/`ACLI-050` (see [Verification matrix and evidence](#verification-matrix-and-evidence-acli-050)).

## Purpose and outcome

Catalogue v3 adds a small, pinned, deterministically generated set of backend options to guided setup. The outcome is that `acli setup` can select `firebase` or `supabase` in addition to `none`, add or remove the option through the normal change-plan boundary, and switch between providers safely while keeping every existing structure group (`database`, `networking`, `di`, `stateManagement`) and catalogue-v2 behavior unchanged.

The extension keeps the Phase 7/8 contracts intact: single-select groups, shared dependency/plugin reuse, unmodified-output-only removals, hand-edit conflict refusal, idempotent no-op reruns, byte-for-byte `--validate` rollback, cancellation writing nothing, and non-interactive/`--json` parity. Configuration stays **zero-secret**: ACLI never writes credentials.

## Catalogue v3 overview

Catalogue identifier: `acli-structure-catalogue/3`. Like catalogue v1 (`acli-structure-catalogue/1`) and catalogue v2 (`acli-structure-catalogue/2`), this identifier is **documentation-only**: it is not stored in `acli.yaml` and adds no JSON field.

`backend` is **single-select** with default `none`. Fixed option order: `none`, `firebase`, `supabase`. Group order appends `backend` after `stateManagement`: `database` → `networking` → `di` → `stateManagement` → `backend`. Local database options (`none|room|datastore`) are unchanged.

All backend scaffold files live under `app/src/main/kotlin/<packagePath>/data/backend/` (the module prefix follows the existing setup conventions; `package <package>.data.backend`). Each provider generates exactly two files: a client/provider client plus one sample repository scaffold. There is no `MainActivity`, screen, navigation, manifest wiring, or generated test.

| Id | Provider | Pinned versions | License | Artifacts / plugins | Scaffold files | Config |
| --- | --- | --- | --- | --- | --- | --- |
| `none` | — | — | — | — | — | — |
| `firebase` | Firebase (Firestore + Auth) | Firebase Android BoM `35.3.0` (2026-12-09) → `firebase-auth` `25.0.0`, `firebase-firestore` `27.3.0`; Google Services plugin `4.6.0` (2026-11-11) | Apache-2.0 (BoM, Firestore, plugin); **Auth POM declares Android Software Development Kit License** (license review note) | Catalog `firebase-bom` (`com.google.firebase:firebase-bom`), BOM-managed `firebase-auth`, `firebase-firestore`; plugin `com.google.gms.google-services`; app deps `implementation(platform(libs.firebase.bom))`, `implementation(libs.firebase.auth)`, `implementation(libs.firebase.firestore)`; app plugin apply + `googleServices { missingGoogleServicesStrategy = WARN }` | `data/backend/FirebaseProvider.kt`, `data/backend/FirebaseSampleRepository.kt` | User-supplied `app/google-services.json` (not generated or committed by ACLI); builds compile without it via the WARN strategy |
| `supabase` | Supabase (`supabase-kt` Auth + PostgREST) | `supabase-kt` `3.8.0` (2026-08-26; BOM `io.github.jan-tennert.supabase:bom:3.8.0`) → `auth-kt`, `postgrest-kt`; Ktor `3.5.4` (`ktor-client-okhttp`); Kotlin serialization plugin `2.4.10`; `desugar_jdk_libs` `2.1.5` | MIT (`supabase-kt`); Apache-2.0 (Ktor, `desugar_jdk_libs`) | Catalog `supabase-bom` + BOM-managed `supabase-auth` / `supabase-postgrest`; `ktor-client-okhttp` `3.5.4` shared/reused when `networking=ktor`, otherwise added; plugin `kotlin-serialization` (`org.jetbrains.kotlin.plugin.serialization` `2.4.10`); `desugar-jdk-libs` `2.1.5`; app `buildFeatures { buildConfig = true }`, `buildConfigField` `SUPABASE_URL` / `SUPABASE_ANON_KEY` with empty defaults; core library desugaring | `data/backend/SupabaseProvider.kt`, `data/backend/SupabaseSampleRepository.kt` (`SampleItem`) | Project URL + anon key read from gitignored `local.properties` (`supabase.url`, `supabase.anonKey`); never in `acli.yaml`, generated source literals, or logs |

Notes:

- Library versions and release dates come from Google Maven / Maven Central metadata, POM/AAR metadata, and release notes/docs checked on 2026-12-25 (see [Research evidence and sources](#research-evidence-and-sources)). No Gradle build was run for the `ACLI-048` contract itself; baseline compatibility was subsequently verified by the `ACLI-049`/`ACLI-050` real-build matrix.
- The Supabase `3.9.0` release is **deferred** (Ktor `3.6.0` pulls OkHttp `5.5.0` with `minCompileSdk=37` above baseline `36`, and stdlib `2.4.21` above baseline Kotlin `2.4.10`); see [Rejected and deferred candidates](#rejected-and-deferred-candidates).
- `firebase-auth` license: the Firebase Auth POM declares the **Android Software Development Kit License**, not Apache-2.0. This is recorded explicitly for license review; the BoM, Firestore, and Google Services plugin declare Apache-2.0.
- The Firebase KTX artifacts (`firebase-auth-ktx`, `firebase-firestore-ktx`, and other `-ktx` modules) are **dead**: they stopped in July 2025 and were removed from BoM `34.0.0`. KTX APIs now live in the main modules (`com.google.firebase.auth.auth`, `com.google.firebase.firestore.firestore`). Catalogue v3 uses **base modules only**.
- Supabase `minSdk`: `supabase-kt` docs floor is `26`, above the baseline `minSdk` `24`. Catalogue v3 enables core library desugaring for the project while `supabase` is selected (see [Supabase](#supabase)).

### Catalog alias, dependency, plugin, and build-script conventions

Catalogue v3 follows the existing `IntegrationPlanner`/`StructureSetupPlanner` conventions rather than introducing new syntax:

- Version Catalog libraries are appended to `[libraries]` as inline entries `alias = { module = "<group:artifact>", version = "<pinned>" }`; the Gradle accessor is derived from the alias by replacing `-` with `.` (for example `firebase-bom` → `libs.firebase.bom`, `supabase-bom` → `libs.supabase.bom`).
- Plugins are appended to `[plugins]` as inline entries (`google-services = { id = "com.google.gms.google-services", version = "4.6.0" }` shape) and applied in the app module after the existing Android application plugin declaration. The Kotlin serialization plugin is applied the same way using the Kotlin-matching version `2.4.10` (existing Kotlin plugin aliases are reused only when the id/version match; see [Shared-dependency reuse](#shared-dependency-reuse)).
- Dependencies are appended to the app module's `dependencies { }` block as exact `implementation(...)` lines; BOM-managed entries carry no inline version (they rely on `platform(libs.<bom>)`).
- Build-script edits beyond plugin application are targeted anchor edits with conflict checks: `googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }` (with the import `com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy`) in the app module; `buildFeatures { buildConfig = true }` merged into the existing `buildFeatures` block (Compose projects already have `buildFeatures { compose = true }`) or created for XML projects; `buildConfigField("String", "SUPABASE_URL"/"SUPABASE_ANON_KEY", ...)` reading `local.properties` through a build-script helper with empty defaults; `isCoreLibraryDesugaringEnabled = true` inside the existing `compileOptions` block plus `coreLibraryDesugaring(...)` in `dependencies { }`.
- Generated source text, alias names, import placement, and helper syntax were finalized in `ACLI-049` against the pinned SDK APIs and proven by real builds. The exact aliases/imports/scaffolds are recorded in [Per-provider contract](#per-provider-contract) below.

## Current primitives mapped by this contract

| Primitive | Existing role | Implemented extension (`ACLI-049`) |
| --- | --- | --- |
| [`AcliConfiguration.kt`](../../acli-core/src/main/kotlin/wendev/acli/core/domain/AcliConfiguration.kt) | `ConfigSchema`, `DatabaseOption`, `NetworkingOption`, `DiOption`, `StateManagementOption`, `AcliStructureConfig` | Added `VERSION_4`, `CURRENT_VERSION = VERSION_4`, `SUPPORTED_VERSIONS = 1,2,3,4`; added `BackendOption` (`NONE("none")`, `FIREBASE("firebase")`, `SUPABASE("supabase")`); added `AcliStructureConfig.backend` |
| [`AcliConfigLoader.kt`](../../acli-core/src/main/kotlin/wendev/acli/core/configuration/AcliConfigLoader.kt) | Strict version-aware validation; v3 requires the 4-field `structure` block and rejects unknown fields | Version-aware `structure` rules: v1/v2 reject `structure`; v3 requires the 4-field structure and rejects `backend` as unknown; v4 requires the 5-field structure with valid ids (see [Schema, loader, and migration decision](#schema-loader-and-migration-decision)) |
| [`ConfigMigrationEngine.kt`](../../acli-core/src/main/kotlin/wendev/acli/engines/migration/ConfigMigrationEngine.kt) | Contiguous built-in chain `v1 -> v2 -> v3` | Added `AddBackendSelectionMigration` (`config-v3-to-v4-backend`, `v3 -> v4`) to `MigrationCatalog.builtin()`; chain is `v1 -> v2 -> v3 -> v4` |
| [`InitProjectService.kt`](../../acli-core/src/main/kotlin/wendev/acli/core/application/InitProjectService.kt) / `acli init` | Writes schema v3 with all-`none` structure | Writes schema v4 with all-`none` structure including `backend: none` |
| [`StructureSetupPlanner.kt`](../../acli-core/src/main/kotlin/wendev/acli/engines/generator/StructureSetupPlanner.kt) | Plans add/change/remove per group with overlay reuse and byte-equal removal | Plans `backend` (provider specs, scaffolds, exclusive artifact/build-script edits, shared-entry retention/release) after `stateManagement`; Firebase/Supabase specs and zero-secret build-script edits implemented |
| [`IntegrationPlanner.kt`](../../acli-core/src/main/kotlin/wendev/acli/engines/generator/IntegrationPlanner.kt) | Deterministic catalog/plugin/dependency/source operations with conflict refusal and shared reuse | Reused for Ktor modules/engine when `networking=ktor`; `CatalogLibrary.version` is nullable for BOM-managed entries; `reusableAliases` supports shared `ktor-client-okhttp` reuse across networking/backend groups |
| [`ProjectGenerator.kt`](../../acli-core/src/main/kotlin/wendev/acli/engines/generator/ProjectGenerator.kt) | Baseline template (`compileSdk`/`targetSdk` `36`, `minSdk` `24`, `buildFeatures { compose = true }`, `.gitignore` contains `local.properties`) | No template baseline change required; generated projects already ignore `local.properties` |
| [`SetupService.kt`](../../acli-core/src/main/kotlin/wendev/acli/core/application/SetupService.kt) | Routing, schema-version gate, planning, apply, validation rollback, config render/update | Requires schema v4 with `acli migrate` guidance; emits value-free `SetupResult.guidance` when `app/google-services.json` or `local.properties` Supabase keys are absent; persists `structure.backend`; never writes `local.properties` or `app/google-services.json` and never prints values |
| [`SetupCommand.kt`](../../acli-cli/src/main/kotlin/wendev/acli/cli/SetupCommand.kt) | Interactive prompts, `--database`/`--networking`/`--di`/`--state`, JSON selection objects | Appended interactive prompt `Backend (none, firebase, supabase)` after State management; added `--backend`; added `selections.backend` / `currentSelections.backend` to JSON; prints guidance in human mode only |
| [`.github/scripts/setup-menu-smoke.py`](../../.github/scripts/setup-menu-smoke.py) | PTY menu smoke for setup flows | Extended in `ACLI-050`: Firebase add, `firebase -> supabase` switch, backend remove to `none`; updated for the appended prompt/indices |

## Schema, loader, and migration decision

**Decision: schema version 4 (implemented in `ACLI-049`).** `structure.backend` is a new **required** field in the `structure` mapping. The additive-optional alternative was rejected because every other structure group is a required field in schema v3, and optional fields would create ambiguous "absent means none" states that complicate consistency checks and JSON output.

- `ConfigSchema.VERSION_4 = 4`, `CURRENT_VERSION = VERSION_4`, `SUPPORTED_VERSIONS = linkedSetOf(1, 2, 3, 4)`.
- `BackendOption` enum: `NONE("none")`, `FIREBASE("firebase")`, `SUPABASE("supabase")`; `AcliStructureConfig.backend: BackendOption = BackendOption.NONE`.
- **Loader rules:**
  - v1/v2 reject a `structure` block as unknown fields.
  - v3 requires the existing 4-field `structure` block (`database`, `networking`, `di`, `stateManagement`) and **rejects `backend` as an unknown field** (strict unknown-field policy). Existing v3 files remain valid and readable.
  - v4 requires the complete 5-field `structure` block (`database`, `networking`, `di`, `stateManagement`, `backend`) with valid ids; missing or unknown fields are field-path errors. `AcliStructureConfig.backend` defaults to `NONE` for v3 models loaded without the field.
  - `acli validate`/`acli doctor` accept versions 1–4; newer/unknown versions remain `config-invalid` findings without modification.
- **`acli init`** writes schema v4 with all structure groups `none` (`backend: none` included).
- **`acli migrate`** chain is `v1 -> v2 -> v3 -> v4`, with the built-in step:
  - **`config-v3-to-v4-backend`** (`v3 -> v4`, "Add backend selection"): inserts `  backend: none` inside the existing `structure:` block (after `stateManagement`, preserving comments and unrelated content) and bumps `version` to `4`. Source validation requires a valid v3 file; a missing/malformed `structure` block is refused without writes. Existing backup/validation/rollback/idempotence behavior is unchanged (`acli.yaml.v3.bak` for a v3→v4 upgrade).
- **`acli setup`** requires the current schema (**v4**); v1/v2/v3 files are refused with clear `acli migrate` guidance and no writes. Existing projects without `acli.yaml` get a v4 config on apply.
- **No implicit migration:** existing v3 files remain readable by the loader and are upgraded explicitly with `acli migrate`.
- **Forward compatibility:** older CLI releases (without catalogue v3) reject `structure.backend` in v3 files as an invalid/unknown field and reject v4 files as a newer schema. Use a CLI version that includes catalogue v3 to read or modify v4 files; ACLI never silently downgrades or rewrites them.

## Per-provider contract

All backend options are **Kotlin-only**, consistent with every other structure option: existing Java Android projects stay refused for setup/reconfiguration with exit `2`; new Java+XML projects may be created only with all structure groups `none`. Backend options work on **Kotlin+Compose and Kotlin+XML** (no Compose-only restriction, unlike `molecule`).

### `firebase`

- **Support scope:** Firebase **Firestore + Auth** only. Crashlytics, Analytics, Performance, Storage, and other Firebase products are out of scope (Storage is a possible additive later option).
- **Pinned versions:** Firebase Android BoM `35.3.0` (2026-12-09), mapping `firebase-auth` `25.0.0` (2026-10-07), `firebase-firestore` `27.3.0` (2026-12-09), `firebase-common` `23.0.0`; Google Services plugin `com.google.gms.google-services` `4.6.0` (2026-11-11). Use base modules only (no `-ktx` artifacts).
- **Compatibility research (2026-12-25):** Auth `25.0.0` / Firestore `27.x` have `minSdk = 24` (exactly the baseline floor); AAR `minCompileSdk = 1` so `compileSdk` `36` is fine; docs floor is AGP `7.3+` / `compileSdk 28+`. No known AGP 9 / Kotlin 2.4 defect was found for Auth/Firestore (reported issues hit Crashlytics/Performance plugins, which are out of scope). Transitive `play-services-tasks 18.4.1`, gRPC `1.84.0`, `kotlinx-coroutines-core 1.10.2`, and stdlib `2.1.21` resolve cleanly against baseline coroutines `1.10.2` / Kotlin `2.4.10`. **Verified by the `ACLI-049`/`ACLI-050` real-build matrix.**
- **License note:** BoM, Firestore, and plugin are Apache-2.0; the **Auth POM declares the Android Software Development Kit License** — recorded for license review.
- **Catalog aliases / dependency set:**
  - `firebase-bom` = `com.google.firebase:firebase-bom:35.3.0` → `implementation(platform(libs.firebase.bom))`
  - `firebase-auth` = `com.google.firebase:firebase-auth` (BOM-managed, no inline version) → `implementation(libs.firebase.auth)`
  - `firebase-firestore` = `com.google.firebase:firebase-firestore` (BOM-managed, no inline version) → `implementation(libs.firebase.firestore)`
- **Plugin / build-script edits:**
  - Catalog plugin `google-services` = `com.google.gms.google-services:4.6.0`; apply `alias(libs.plugins.google.services)` in the app module.
  - Add the Google Services configuration with the **WARN** missing-file strategy so generated projects build without secrets (implemented app build-script edits):
    ```kotlin
    import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
    // ...
    googleServices {
        missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN
    }
    ```
    Plugin `4.6.0` supports `IGNORE|WARN|ERROR`; the default is `ERROR` (build failure when `app/google-services.json` is missing). Verified with AGP `9.5.3` in `ACLI-049`/`ACLI-050` builds without `app/google-services.json`.
  - No classpath/KSP/annotation processor edit. Hilt/Koin DI uses normal providers; R8/minify rules are not generated (the generated template has `isMinifyEnabled = false`).
- **Zero-secret configuration:** the user supplies a real `app/google-services.json` (downloaded from the Firebase console) before using Firebase services. ACLI never generates, edits, or commits that file (and no synthetic or real JSON is committed as a fixture); the project's `.gitignore` handling of `google-services.json` stays the user's responsibility. When the file is absent, setup prints concise guidance (file path and what to do) and the build still compiles via the WARN strategy.
- **Scaffold:** two files under `app/src/main/kotlin/<packagePath>/data/backend/` (package `<package>.data.backend`), implemented in `ACLI-049`:
  - `FirebaseProvider.kt` — `object FirebaseProvider` with `fun auth(): FirebaseAuth = FirebaseAuth.getInstance()` and `fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance()` (imports `com.google.firebase.auth.FirebaseAuth`, `com.google.firebase.firestore.FirebaseFirestore`).
  - `FirebaseSampleRepository.kt` — `class FirebaseSampleRepository(private val auth: FirebaseAuth, private val firestore: FirebaseFirestore)` with `fun observeSample(id: String): Flow<DocumentSnapshot> = firestore.collection("sample_items").document(id).snapshots()` and `fun currentUserId(): String? = auth.currentUser?.uid`. Imports include `com.google.firebase.auth.FirebaseAuth`, `com.google.firebase.firestore.DocumentSnapshot`, `com.google.firebase.firestore.FirebaseFirestore`, `com.google.firebase.firestore.snapshots`, and `kotlinx.coroutines.flow.Flow`. Sample collection: `"sample_items"`.
  - DI: providers are wired through normal Hilt/Koin providers; no DI-specific artifact is generated. Do **not** instantiate `FirebaseProvider`/`FirebaseSampleRepository` in JVM unit tests without a configured Firebase app.
- **Fallback gate (result):** the `googleServices { missingGoogleServicesStrategy = WARN }` strategy **holds with AGP `9.5.3`** in `ACLI-049`/`ACLI-050` builds without `app/google-services.json`. The documented fallback (preflight refusal with guidance, exit `1`, no writes, no synthetic JSON) was **not needed** and is not triggered; no synthetic JSON is ever generated or committed.

### `supabase`

- **Support scope:** `supabase-kt` **Auth + PostgREST** with a pinned `3.8.0` release. `3.9.0` is deferred and `4.0.0-alpha-2` is rejected (see [Rejected and deferred candidates](#rejected-and-deferred-candidates)).
- **Pinned versions:** `supabase-kt` `3.8.0` (2026-08-26), group `io.github.jan-tennert.supabase`, license **MIT**, BOM `io.github.jan-tennert.supabase:bom:3.8.0`; artifacts `auth-kt`, `postgrest-kt` (BOM-managed). Ktor `3.5.4` (`ktor-client-okhttp`), Kotlin serialization plugin `2.4.10`, `com.android.tools:desugar_jdk_libs:2.1.5`.
- **Compatibility research (2026-12-25):** `supabase-kt` `3.8.0` requires Ktor ≥ `3.5.1`, so baseline Ktor `3.5.4` resolves above it; `ktor-client-okhttp:3.5.4` pulls OkHttp `5.3.2` (AAR `minCompileSdk = 1`), safe with `compileSdk` `36`; stdlib resolves to `2.4.10`; coroutines `1.11.0` is already pulled by baseline Ktor `3.5.4`. **Verified by the `ACLI-049`/`ACLI-050` real-build matrix.**
- **Ktor engine rule:** use `ktor-client-okhttp:3.5.4`.
  - When `networking=ktor`, reuse the existing Ktor `3.5.4` modules/engine from the Ktor integration (shared-dependency reuse via `reusableAliases`; `ktor-client-okhttp` is already present and is retained across backend switches).
  - Otherwise add `ktor-client-okhttp` at Ktor `3.5.4` as an individual catalog entry (no `ktor-bom` is added; existing Ktor convention uses individual `3.5.4` entries). `networking` remains `none|retrofit|ktor` — Supabase does not select `networking=ktor` on the user's behalf.
- **Kotlin serialization:** typed `@Serializable` DTOs and `decodeList<T>()` require the Kotlin serialization compiler plugin `org.jetbrains.kotlin.plugin.serialization` at version `2.4.10` (matching the Kotlin plugin) applied to the app module; catalog plugin alias `kotlin-serialization`; `kotlinx-serialization-json` arrives transitively via `supabase-kt`. No KSP.
- **minSdk / core library desugaring:** the `supabase-kt` docs floor is `minSdk 26`; the baseline is `24`. Core library desugaring is enabled while `supabase` is selected: `isCoreLibraryDesugaringEnabled = true` in `compileOptions` and `coreLibraryDesugaring(...)` for `com.android.tools:desugar_jdk_libs:2.1.5` (catalog alias `desugar-jdk-libs`). The desugaring edit is **removed when `supabase` is removed** if no other selected feature requires it. The project's `minSdk` is not rewritten.
- **BuildConfig / `local.properties`:** Supabase URL and anon key are read from the gitignored `local.properties` (`supabase.url`, `supabase.anonKey`) with empty defaults via a build-script helper and mapped to `buildConfigField("String", "SUPABASE_URL" / "SUPABASE_ANON_KEY", ...)`. The implemented app build-script helper adds `import java.util.Properties` and a `localProperty(name: String)` helper that reads `rootProject.file("local.properties")`, loads `Properties()` (the `java` Gradle extension shadows `java.util` otherwise), and returns `properties.getProperty(name).orEmpty().trim()`; additional top-level imports are placed in the app build script. This requires `buildFeatures { buildConfig = true }` — merged into the existing `buildFeatures` block that already has `compose = true`, or the block is created for XML projects. `local.properties` is already gitignored in generated projects (`.gitignore` contains `local.properties`); ACLI **never overwrites or creates** a user's `local.properties` as part of backend generation (zero-secret contract — the build script reads it at build time with empty defaults). Empty `BuildConfig` values compile; runtime use fails clearly if blank, with guidance to set `supabase.url` and `supabase.anonKey` in `local.properties`.
- **Scaffold:** two files under `app/src/main/kotlin/<packagePath>/data/backend/` (package `<package>.data.backend`), implemented in `ACLI-049`:
  - `SupabaseProvider.kt` — `class SupabaseProvider(url: String = BuildConfig.SUPABASE_URL, key: String = BuildConfig.SUPABASE_ANON_KEY)` holding `val client: SupabaseClient = createSupabaseClient(url, key) { install(Auth); install(Postgrest) }`. Imports: `<package>.BuildConfig`, `io.github.jan.supabase.SupabaseClient`, `io.github.jan.supabase.auth.Auth`, `io.github.jan.supabase.createSupabaseClient`, `io.github.jan.supabase.postgrest.Postgrest`.
  - `SupabaseSampleRepository.kt` — `@Serializable data class SampleItem(val id: Long? = null, val name: String = "")` and `class SupabaseSampleRepository(private val client: SupabaseClient)` with `suspend fun listSampleItems(): List<SampleItem> = client.postgrest.from("sample_items").select().decodeList<SampleItem>()`. Imports: `io.github.jan.supabase.SupabaseClient`, `io.github.jan.supabase.postgrest.from`, `io.github.jan.supabase.postgrest.postgrest`, `kotlinx.serialization.Serializable`. Sample collection: `"sample_items"`.
  - DI: normal Hilt/Koin singleton providers; no DI-specific artifact. Do **not** instantiate the provider/SDK in JVM unit tests.
- **Alternative not selected (fallback reference):** calling Supabase REST/Auth directly through the existing Ktor/Retrofit stack — tradeoff: no new SDK, serialization plugin, or desugaring, but manual auth/session/token-refresh and PostgREST query work that `supabase-kt` already provides.

## Shared-dependency and plugin reuse

- The planner computes the required library/plugin/build-edit set from the **final** selection across all structure groups, not per option in isolation. `CatalogLibrary.version` is nullable for BOM-managed entries, and `IntegrationPlanner`/`StructureSetupPlanner` share `reusableAliases` so `ktor-client-okhttp` is added once across `networking` and `backend`.
- An alias/accessor/plugin/build edit required by more than one selected feature is added **once** and removed only when no remaining selected feature requires it. Examples:
  - `networking=ktor` + `backend=supabase`: the existing Ktor `3.5.4` modules and `ktor-client-okhttp` engine are shared; Supabase adds only its exclusive `supabase-*` entries and serialization plugin.
  - `backend=supabase` + `networking=none|retrofit`: `ktor-client-okhttp` `3.5.4` is exclusive to Supabase and removed when Supabase is removed; the Ktor serialization/content-negotiation modules are not added by Supabase.
  - Coroutines (`kotlinx-coroutines-android` / `kotlinx-coroutines-core`) and shared desugaring/serialization configuration follow the same final-selection retention/release rule.
- Existing catalog entries/plugins are reused only when they match the expected coordinate/id/version (the existing planner rule). An existing alias with a different coordinate, the same coordinate under another alias, an accessor/line in an unexpected form, a mismatched plugin id/version, or a missing/ambiguous build-script anchor is a **conflict**, not a reuse or overwrite.
- Existing `viewmodel`/state-management, database, networking, and DI behavior is unchanged; no backend edits are made when `backend=none`.

## Conflicts, removal, and reconfiguration rules

- **Single-select switching:** changing `backend` removes the previous provider (byte-equal scaffold files plus exclusive catalog entries, dependencies, plugins, plugin applications, and build-script edits) and adds the new provider within one deterministic plan. Group order remains `database`, `networking`, `di`, `stateManagement`, `backend`.
- **Conflict refusal (exit `1`, no writes):**
  - existing catalog alias with a different coordinate/version; existing coordinate under a different alias; BOM-managed entry declaring an unexpected version;
  - existing accessor/dependency/plugin line in an unexpected form or a build-script block (`googleServices`, `buildFeatures`, `compileOptions`, `buildConfigField` helper, serialization plugin apply) that does not match the expected generated form;
  - scaffold target already exists when adding an option;
  - removal source file is not byte-equal to the generated content for the current package (hand-edited generated files are never deleted or rewritten);
  - missing or ambiguous anchors (`[libraries]`, `[plugins]`, `dependencies {`, `build.gradle.kts`, catalog file, `structure:` block, `stateManagement` line);
  - any hand-edited generated file or modified catalog/build line.
- **Switching examples:**
  - `firebase` → `supabase`: remove the two Firebase scaffolds, `firebase-*` catalog entries/deps, Google Services plugin apply/catalog entry/config; add `supabase-*` entries, serialization plugin, desugaring, `buildConfig`/`BuildConfig` fields, and the two Supabase scaffolds (reusing `ktor-client-okhttp` when `networking=ktor`).
  - `supabase` → `firebase`: remove Supabase scaffolds/entries/serialization plugin and desugaring (unless another selected feature needs it), retain Ktor entries if `networking=ktor`; add Firebase entries/plugin/config/scaffolds.
  - any → `none`: remove the provider scaffolds and exclusive artifacts/build edits; remove shared entries only when no other selected feature requires them.
- **Removal safety:** same byte-equal/exact-line rule as catalogues v1/v2 (with target-file line-ending handling). Hand-edited generated files are never deleted or rewritten; the whole reconfiguration refuses until the user resolves the conflict manually.
- **No-op reruns:** when target selections equal current selections and the project matches generated expectations, setup writes nothing, reports no-op, and exits `0`.
- **Rollback and cancellation:** `--validate` failure restores every changed/created/deleted file (including `acli.yaml`, catalog, build files, and any created helper edits) byte-for-byte and exits `1`; interactive cancellation and `--dry-run` write nothing.
- **Never overwrite user code:** existing files are only added when absent; removals only apply to unmodified generated output; ACLI never creates or overwrites `local.properties` or `app/google-services.json`.

## CLI, UX, JSON, and exit codes

- **Interactive prompt:** appends `Backend (none, firebase, supabase)` after `State management` in the same fixed option order, so backend choice indices follow the state-management choices in `.github/scripts/setup-menu-smoke.py` (state indices `1`–`5` unchanged; backend choices `1` = `none`, `2` = `firebase`, `3` = `supabase`). Default remains the current selection (new projects: `none`).
- **Explicit flag:** `--backend` accepts `none|firebase|supabase`; any other value is a usage error exiting `2`. Non-TTY/`--json` without explicit selection flags still exits `2` with guidance and never prompts. Unspecified existing groups preserve current selections; new projects default to `none`.
- **JSON:** adds `selections.backend` and `currentSelections.backend` id strings to the existing `acli setup --json` document. The single compact deterministic JSON document is otherwise unchanged (same keys/order, no catalogue-version field, no credentials or `local.properties` values). Non-TTY/`--json` stderr guidance behavior and `--json` single-document output are unchanged.
- **Guidance output (human mode; concise note, no secrets):** after apply (and on dry-run preview), setup prints guidance when:
  - `firebase` is selected and `app/google-services.json` is absent: add the real file from the Firebase console to `app/google-services.json`; the build compiles without it via the WARN strategy, but Firebase services need it at runtime.
  - `supabase` is selected and `supabase.url`/`supabase.anonKey` are absent from `local.properties` (or `local.properties` is absent): add those two keys to the gitignored `local.properties`; empty `BuildConfig` values compile but fail clearly at runtime. ACLI never prints the key values it may read for presence detection, never writes `local.properties`, and never copies values into `acil.yaml`, generated sources, or logs.
- **Exit codes:** unchanged — `0` applied/dry-run/no-op/cancel; `1` conflict/apply/validation failure/rollback/unsafe target/outdated schema; `2` usage errors, invalid option values, unsupported project/Java/UI combinations, non-TTY without flags; `4` unexpected.
- **PTY smoke:** `.github/scripts/setup-menu-smoke.py` exercises the appended prompt and three backend flows on the same project after the state-management flows: Firebase add (`backend=firebase`, scaffolds created, `google-services.json` guidance), `firebase -> supabase` switch (`backend=supabase`, Supabase scaffolds created, Firebase files removed, `local.properties`/`supabase.url` guidance), and backend removal (`backend=none`, Supabase files removed). The script runs in CI and release verification (`ACLI-050`).

## Zero-secret configuration contract

ACLI **never writes credentials or secrets** (per `AGENTS.md` and the `acli.yaml` secrets policy). Catalogue v3 enforces this by design:

| Provider | User-supplied configuration | Where ACLI stores it | What ACLI never does |
| --- | --- | --- | --- |
| `firebase` | `app/google-services.json` from the Firebase console | Nowhere — user places the file; it is not generated or committed by ACLI | Generate/edit/commit the JSON, or commit synthetic/real credential fixtures |
| `supabase` | `supabase.url`, `supabase.anonKey` in gitignored `local.properties` | Nowhere — the generated build script reads `local.properties` at build time into `BuildConfig` with empty defaults | Write/overwrite `local.properties`, put the URL/key in `acli.yaml`, emit source literals containing values, or log values |

- `acli.yaml` contains only structure ids (`backend: firebase|supabase|none`) — no URLs, keys, JSON contents, or project ids.
- No committed synthetic credential fixtures; tests use absence/presence detection with non-secret sentinel strings in temporary directories, never real credentials.
- `--validate` builds must succeed **without secrets**: Firebase via the WARN strategy (or the documented preflight-refusal fallback if WARN fails with AGP `9.5.3`); Supabase via empty `BuildConfig` defaults.
- Guidance is concise and value-free: it names the file/key to add, never echoes configured values, and does not place secrets in JSON output.

## Compatibility gate and verification (`ACLI-049`/`ACLI-050`)

Baseline: Kotlin `2.4.10`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, Compose BOM `2025.06.01`, Ktor `3.5.4`, Retrofit `3.0.0`, Hilt `2.61`, Koin `4.2.2`, Room `2.8.5`, DataStore `1.3.0`, KSP `2.3.16`, coroutines `1.10.2`.

**Implemented gate policy:**

- `--validate` real builds (`assembleDebug testDebugUnitTest`, through the project's own Gradle wrapper) are **mandatory** for shipping each backend option: `firebase` alone, `supabase` alone, representative combinations, and a switching/reconfiguration chain. `doctor`/`validate` must be clean (0 findings) after apply.
- Any provider that fails the baseline build gate is **dropped/deferred** from the catalogue before shipping; no unvalidated option ships. Both providers passed the gate, so no provider was dropped.
- **Fallback gate result:** the `googleServices { missingGoogleServicesStrategy = WARN }` strategy **holds with AGP `9.5.3`** in builds without `app/google-services.json`; the documented preflight-refusal fallback was **not needed** (no synthetic JSON is generated or committed).
- **Platform note:** real-build verification ran on Windows/JDK 21/Android SDK `E:\Android` and on macOS 27.2.1 arm64/JDK 21/default Android SDK (`~/Library/Android/sdk`, 2026-12-27). Linux real builds were not executed; automated tests and the PTY smoke run on Linux CI.

## Verification matrix and evidence (ACLI-050)

Evidence was observed 2026-12-25 → implementation verified 2026-12-27 on Windows/JDK 21 with Android SDK `E:\Android`, installed `build/install/acli/bin/acli.bat`, temporary project directories, and `--validate` = `assembleDebug testDebugUnitTest`. No credentials were written or committed.

### Automated coverage

| Area | Coverage | Result |
| --- | --- | --- |
| Full suite | `.\gradlew.bat test --rerun-tasks --console=plain` — 275 tests, 39 suites, 0 failures/errors/skipped (independently re-verified 2026-12-27) | PASS |
| Schema/loader | `AcliConfigLoaderTest` (14): verdicts 1–4, v3 rejects `backend`, v4 requires the 5-field `structure`, `backend` ids | PASS |
| Migration/init | `ConfigMigrationEngineTest` (8), `MigrateProjectServiceTest` (7), `InitProjectServiceTest` (6), `InitCommandTest` (5), `MigrateCommandTest` (5): v4 init, `config-v3-to-v4-backend` (comments/order/CRLF), chain `v1 -> v2 -> v3 -> v4`, backup `acli.yaml.v3.bak`, rollback, idempotence, malformed-source refusal | PASS |
| Planner/service | `SetupServiceTest` (21): per-provider specs/scaffolds, add/switch/remove, shared Ktor/serialization/desugaring retention/release, hand-edited scaffold and alias/coordinate/BOM-version/anchor conflicts, `--validate` rollback, no-op rerun, v3 refusal, dry-run guidance, zero-secret sentinel checks | PASS |
| CLI/JSON | `SetupCommandTest` (13): prompt order/ids, `--backend` valid/invalid (`2`), v3 refusal, value-free guidance, JSON selection fields; `AutomationContractTest` (9): `--backend firebase --json` single deterministic document; `AcliHelpTest` (4) | PASS |
| PTY smoke | `.github/scripts/setup-menu-smoke.py`: create/cancel/remove, state-management flows, and backend add `firebase`, switch `firebase -> supabase`, remove to `none` | PASS (CI) |
| CI | Run [52102899112](https://github.com/WenDEVLIFE/acli/actions/runs/52102899112) (commits `e1fa5f6` + `6c953e5`): `CLI automation smoke` (init expects `version: 4`), `CLI interactive setup menu smoke (PTY)`, `Release artifact smoke (Linux)` all passed | PASS |

### Real-build matrix

| Case | `--validate` result | `doctor`/`validate` | Zero-secret check |
| --- | --- | --- | --- |
| Firebase Compose (no `app/google-services.json`) | **PASSED** | clean (0 findings) | no `google-services.json` created |
| Supabase Compose (no `local.properties`) | **PASSED** | clean | no `local.properties` created |
| Supabase Kotlin+XML | **PASSED** | clean | creates `buildFeatures { buildConfig = true }` |
| Firebase Kotlin+XML | **PASSED** | clean | no credential files |
| `room + retrofit + hilt + orbit + firebase` | **PASSED** | clean | no credential files |
| `datastore + ktor + koin + viewmodel + supabase` | **PASSED** | clean | single `ktor-client-okhttp` entry/dependency (shared reuse) |
| Existing project chain (`networking=ktor` + `state=orbit`): `backend=firebase` → `backend=supabase` → `backend=none` | each applied **PASSED** | clean | Ktor retained once; Supabase serialization/desugaring/buildConfig/helper edits and scaffolds removed on `none`; `acli.yaml` v4 updates; rerun `--backend none --state orbit` → `no-op` 0 changes |
| Manual roundtrip `none -> firebase -> supabase -> none` | n/a | n/a | `app/build.gradle.kts` and `gradle/libs.versions.toml` restored byte-equal |
| Orchestrator independent re-runs: Firebase Compose + Supabase XML | **PASSED** | clean | no credential files |

Finalized implementation details observed in the passing builds: build helper uses `import java.util.Properties` + `Properties()`; Firebase scaffold imports `com.google.firebase.firestore.snapshots`; Supabase scaffold imports `<pkg>.BuildConfig`, `io.github.jan.supabase.postgrest.from`, `io.github.jan.supabase.postgrest.postgrest`; `CatalogLibrary.version` is nullable for BOM-managed entries; no `ktor-bom` was added (individual Ktor `3.5.4` entries follow existing conventions).

Commands verified (Windows/JDK 21):

```powershell
.\gradlew.bat test --rerun-tasks --console=plain
.\gradlew.bat build installDist --console=plain
.\build\install\acli\bin\acli.bat setup <project> --name ... --package ... --language kotlin --ui compose --backend firebase --validate
.\build\install\acli\bin\acli.bat setup <project> --name ... --package ... --language kotlin --ui xml --backend supabase --validate
.\build\install\acli\bin\acli.bat doctor <project> --json
.\build\install\acli\bin\acli.bat validate <project> --json
```

Platform limitation: macOS real builds were verified on 2026-12-27 (see below); Linux real builds were not executed (automated tests and the PTY smoke run on Linux CI). Runtime behavior against live Firebase/Supabase services or emulators was not verified (no credentials are used).

### macOS verification (2026-12-27)

Environment: macOS 27.2.1 arm64, JDK 21.0.11, Android SDK at the default `~/Library/Android/sdk` (no `ANDROID_HOME`/`ANDROID_SDK_ROOT`), Gradle Wrapper `9.6.0` (plus AGP `9.3.0`/Gradle `9.9.3` Android Studio project copies), AGP `9.5.3`, Kotlin `2.4.10`.

| Check | Result | Zero-secret / notes |
| --- | --- | --- |
| `./gradlew test installDist` | 275 tests, 0 failures | — |
| `.github/scripts/setup-menu-smoke.py` (PTY) | PASS (10/10 flows incl. backend add `firebase`, switch `firebase -> supabase`, remove `none`) | no prompts in non-TTY |
| Firebase Compose (new project, no `app/google-services.json`) | **PASSED** | no credential files created; value-free guidance printed |
| Supabase Compose (new project, no `local.properties`) | **PASSED** | no `local.properties` created; value-free guidance printed |
| Supabase Kotlin+XML | **PASSED** | `buildConfig = true` edit applied |
| Firebase Kotlin+XML | **PASSED** | no credential files |
| `room + retrofit + hilt + orbit + firebase` | **PASSED** | 0 `doctor`/`validate` findings |
| `datastore + ktor + koin + viewmodel + supabase` | **PASSED** | single `ktor-client-okhttp` catalog entry/dependency (shared reuse) |
| Chain on fresh `ktor + orbit` project: `backend=none -> firebase -> supabase -> none` | each step **PASSED** | `app/build.gradle.kts` and `gradle/libs.versions.toml` restored byte-identical after roundtrip; no backend scaffold files left; rerun `--backend none --state orbit` -> `No changes needed` (no-op) |
| Android Studio project copies (AGP `9.3.0`, Gradle `9.9.3`): `backend=firebase` and `backend=supabase` | each **PASSED** | clean `validate`/`doctor`; schema v3 config migrated/created as v4 |
| Migration/init/edge checks | PASS | v3 config refused with `acli migrate` guidance (exit 1); `acli migrate` v3 -> v4 + `acli.yaml.v3.bak` + `Validation: PASSED`; `acli init` writes v4 with `backend: none`; invalid `--backend` exit 2; Java projects refused (exit 2, no writes); `--json` single-line document with `backend` current/selections |

Commands verified (macOS):

```bash
./gradlew test installDist --console=plain
python3 .github/scripts/setup-menu-smoke.py "$PWD/build/install/acli/bin/acli"
./build/install/acli/bin/acli setup <project> --name ... --package ... --language kotlin --ui compose --backend firebase --validate
./build/install/acli/bin/acli setup <project> --name ... --package ... --language kotlin --ui xml --backend supabase --validate
./build/install/acli/bin/acli validate <project> --json
./build/install/acli/bin/acli doctor <project> --json
```

Automated coverage delivered in `ACLI-050`: schema/loader/migration; planner/service add/switch/remove, conflicts, rollback, idempotence, zero-secret guidance; CLI/automation and JSON; PTY smoke extension; docs and test-count updates (`TASK.md`, `README.md`, `AGENTS.md`).

## Rejected and deferred candidates

Research date 2026-12-25 (Google Maven / Maven Central metadata, POM/AAR metadata, release notes, and project docs; no Gradle builds run for this contract). These candidates are **not** offered by catalogue v3.

| Candidate | Version | Decision | Reason | Revisit condition | Evidence |
| --- | --- | --- | --- | --- | --- |
| `supabase-kt` | `3.9.0` (2026-11-03) | **Defer** (pin `3.8.0`) | Requires Ktor `3.6.0`, whose OkHttp engine pulls OkHttp `5.5.0` (`minCompileSdk=37` > baseline `compileSdk` `36`), and stdlib `2.4.21` > baseline Kotlin `2.4.10`. | Baseline moves to `compileSdk` ≥ `37` and a Kotlin release ≥ `2.4.21` (or Ktor 3.6.x lands on a compatible OkHttp), then re-evaluate with real builds. | [supabase-kt BOM metadata](https://repo1.maven.org/maven2/io/github/jan-tennert/supabase/bom/maven-metadata.xml), [GitHub releases](https://github.com/supabase-community/supabase-kt/releases) |
| `supabase-kt` | `4.0.0-alpha-2` | **Reject** | Prerelease; moves to the `io.supabase` namespace — not stable and not compatible with the pinned `io.github.jan-tennert.supabase` catalogue shape. | A stable `4.x` release plus a new contract/catalogue review. | [Maven Central group](https://repo1.maven.org/maven2/io/github/jan-tennert/supabase/), [GitHub releases](https://github.com/supabase-community/supabase-kt/releases) |
| Firebase Storage | — | **Defer** | Additive later; Firestore + Auth are the initial support scope and Storage brings different rules/emulator setup without being needed for the client + sample repository depth. | A future additive contract after the core Firebase option is verified. | [Firebase Android release notes](https://firebase.google.com/support/release-notes/android) |
| Crashlytics / Analytics / Performance | — | **Out of scope** | Known AGP 9 / Kotlin 2.4 plugin issues affect these Gradle plugins; they need extra consent/config and are not part of the Firestore + Auth client scaffold. | Separate contract with baseline validation. | [Firebase Android release notes](https://firebase.google.com/support/release-notes/android) |
| Other database/backend options (SQLDelight, Realm, ObjectBox, other providers) | — | **Defer out of Phase 9** | Locked scope: Firebase + Supabase first; other databases/providers are evaluated later. Local database options remain `none|room|datastore`. | A later phase/contract with its own catalogue research and real-build gate. | User decision 2026-12-25; [docs/roadmap.md](../roadmap.md) |
| Manual `FirebaseOptions` initialization (no Google Services plugin) | — | **Not selected** | Avoids the plugin, but requires generated code to read project ids/keys from resources or build config (closer to secrets in the repo), duplicates the plugin's resource generation, and still needs config values ACLI must not know. | Only if the Google Services plugin proves incompatible with the baseline and the WARN strategy cannot hold. | [Firebase Android setup docs](https://firebase.google.com/docs/android/setup) |
| Supabase REST/Auth via existing Ktor/Retrofit | — | **Not selected** | No new SDK, serialization plugin, or desugaring, but manual auth/session/token-refresh and PostgREST query boilerplate; `supabase-kt 3.8.0` is MIT and fits the baseline with Ktor `3.5.4`. | If `supabase-kt` fails the real-build gate, re-evaluate as a lighter fallback. | [Supabase Kotlin docs](https://supabase.com/docs/reference/kotlin/introduction) |

The decisions above come from metadata/docs research; catalogue v3 shipped only providers that passed the `ACLI-049`/`ACLI-050` real-build gate (both `firebase` and `supabase` passed).

## Non-goals and limitations

- No multi-select backend; one provider per project at a time (`none|firebase|supabase`).
- No custom versions, repository overrides, or user-selectable coordinates; versions are pinned and changed only with new evidence.
- No generated tests, `MainActivity`, screen, navigation, manifest wiring, or DI modules for backend scaffolds; DI uses normal Hilt/Koin providers.
- No credentials/secrets written by ACLI; no committed synthetic `google-services.json`; no `local.properties` creation/overwrite; no runtime verification against live Firebase/Supabase services or emulators.
- No new `networking` option: Supabase does not implicitly select `networking=ktor`; local database options are unchanged; other database/backend providers are out of Phase 9.
- No Groovy DSL, custom catalog paths, or multi-module generation; setup targets the primary app module as in catalogue v1.
- No automatic removal of hand-edited generated files; conflicts refuse and require manual resolution.
- No implicit schema migration of existing `acli.yaml`; v3 files remain readable and are upgraded explicitly with `acli migrate`.
- Older CLI releases reject `backend`/v4 (forward-compat limitation).
- Shipped only after verified `ACLI-049`/`ACLI-050` real builds: both providers passed on Windows/JDK 21/Android SDK and on macOS 27.2.1 arm64/JDK 21/default Android SDK (2026-12-27); the Firebase WARN strategy holds with AGP `9.5.3` (no preflight fallback needed). Linux real builds remain unverified (automated tests and PTY smoke run on Linux CI).

## Research evidence and sources

Research performed 2026-12-25 against Google Maven and Maven Central metadata/POM/AAR artifacts, release notes, and project docs. No Gradle builds were run for the `ACLI-048` contract itself; all baseline-compatibility statements were subsequently verified by the `ACLI-049`/`ACLI-050` real-build matrix above.

Firebase sources:

- Firebase Android BoM: [Google Maven metadata](https://dl.google.com/dl/android/maven2/com/google/firebase/firebase-bom/maven-metadata.xml), [Firebase Android release notes](https://firebase.google.com/support/release-notes/android) (BoM `35.3.0`, 2026-12-09; `firebase-auth` `25.0.0`, 2026-10-07; `firebase-firestore` `27.3.0`, 2026-12-09; `firebase-common` `23.0.0`).
- Firebase Auth/Firestore module POM/AAR metadata: [auth metadata](https://dl.google.com/dl/android/maven2/com/google/firebase/firebase-auth/maven-metadata.xml), [firestore metadata](https://dl.google.com/dl/android/maven2/com/google/firebase/firebase-firestore/maven-metadata.xml) (`minSdk 24`, `minCompileSdk 1`, Auth POM license declaration).
- KTX removal / API locations: [Firebase Android setup docs](https://firebase.google.com/docs/android/setup), [Firebase KTX migration guidance](https://firebase.google.com/docs/android/learn-more#ktx).
- Google Services plugin: [Google Services plugin docs](https://developers.google.com/android/guides/google-services-plugin), [plugin metadata](https://dl.google.com/dl/android/maven2/com/google/gms/google-services/maven-metadata.xml) (`4.6.0`, 2026-11-11; `missingGoogleServicesStrategy` `IGNORE|WARN|ERROR`).

Supabase and Ktor sources:

- `supabase-kt` BOM/module metadata: [BOM metadata](https://repo1.maven.org/maven2/io/github/jan-tennert/supabase/bom/maven-metadata.xml), [auth-kt metadata](https://repo1.maven.org/maven2/io/github/jan-tennert/supabase/auth-kt/maven-metadata.xml), [postgrest-kt metadata](https://repo1.maven.org/maven2/io/github/jan-tennert/supabase/postgrest-kt/maven-metadata.xml) (`3.8.0`, 2026-08-26; `3.9.0`, 2026-11-03; MIT).
- `supabase-kt` release notes/docs: [GitHub releases](https://github.com/supabase-community/supabase-kt/releases), [Supabase Kotlin docs](https://supabase.com/docs/reference/kotlin/introduction) (minSdk floor 26, Ktor requirement ≥ `3.5.1`, typed `decodeList`/serialization usage).
- Ktor engine: [ktor-client-okhttp metadata](https://repo1.maven.org/maven2/io/ktor/ktor-client-okhttp/maven-metadata.xml) (`3.5.4`), [OkHttp metadata](https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/maven-metadata.xml) (`5.3.2` via Ktor `3.5.4`, `minCompileSdk=1`; `5.5.0` via Ktor `3.6.0`, `minCompileSdk=37`).
- Kotlin serialization plugin: [Kotlin serialization docs](https://kotlinlang.org/docs/serialization.html), [Gradle plugin portal](https://plugins.gradle.org/plugin/org.jetbrains.kotlin.plugin.serialization) (`org.jetbrains.kotlin.plugin.serialization` at `2.4.10`).
- Core library desugaring: [desugar_jdk_libs metadata](https://dl.google.com/dl/android/maven2/com/android/tools/desugar_jdk_libs/maven-metadata.xml) (`2.1.5`).

## Related documents

- [guided-setup.md](guided-setup.md) — implemented guided setup/reconfiguration contract, catalogues v1–v3, schema v4, and verification matrices
- [state-management-options.md](state-management-options.md) — catalogue v2 template/precedent (options, shared reuse, conflicts, verification matrix, rejected candidates)
- [project-configuration.md](project-configuration.md) — `acli.yaml` schema versions 1–4 (v4 current) and migration rules
- [cli-commands.md](cli-commands.md) — `acli setup`/`acli migrate` syntax, behavior, and exit codes
- [cli-automation.md](cli-automation.md) — JSON/non-interactive automation contract
- [generation-matrix.md](generation-matrix.md) — existing integration generation catalogue and real-build validation limits
- [docs/development/testing.md](../development/testing.md) — testing strategy and conventions
- [TASK.md](../../TASK.md) — Phase 9 tasks (`ACLI-048`–`ACLI-050`)
- [docs/roadmap.md](../roadmap.md) — Phase 9 outcome and exit criteria
