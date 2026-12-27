# Guided Setup and Reconfiguration Contract

> **Status: Implemented and verified (`ACLI-042`–`ACLI-050`).** `acli setup [path]`, schema-v4 `structure` persistence/migration, guided selection/reconfiguration, ViewModel and extended state-management scaffolds (catalogue v2: `orbit`, `molecule`, `ballast`), and catalogue v3 `backend` (`none|firebase|supabase`) with zero-secret configuration are implemented; default `doctor` remains read-only. Schema version 4 is current (`acli init` writes v4; loader accepts 1–4; v3 files migrate through `config-v3-to-v4-backend`). Backend contract, scaffolds, and verification matrix: [backend-options.md](backend-options.md); extended state-management contract: [state-management-options.md](state-management-options.md).

## Purpose

`acli setup [path]` is the guided entry point for choosing project structure options in one flow instead of running several `acli generate integration` commands manually. Running the same command again on an existing project shows the current structure and applies only the requested safe changes.

Structure options are catalogue-backed and deterministic; there is no speculative or AI-generated code. Explicit flags provide automation parity, and non-interactive/CI/`--json` modes never prompt.

## Command shape

```text
acli setup [path]
  [--database <none|room|datastore>]
  [--networking <none|retrofit|ktor>]
  [--di <none|hilt|koin>]
  [--state <none|viewmodel|orbit|molecule|ballast>]
  [--backend <none|firebase|supabase>]
  [--name <name>] [--package <package>] [--application-id <id>]
  [--language <kotlin|java>] [--ui <compose|xml>]
  [--dry-run] [--validate] [--json]
```

- `path` defaults to the current working directory.
- The primary entry point is **`acli setup`**; there is no `acli create --interactive` mode.
- Interactive prompts appear only when running on an interactive TTY with no explicit structure-selection flags and without `--json`. Invoking `acli setup` is itself the explicit opt-in.
- Explicit selection flags (or `--json`) select non-interactive mode: no prompts are shown, and the selected options are planned/applied deterministically.
- `--dry-run` prints the deterministic plan preview and writes nothing.
- `--validate` runs the project's own Gradle wrapper (`assembleDebug testDebugUnitTest --console=plain`) after apply, with the existing `BuildValidator` semantics: `PASSED` keeps changes; `FAILED` restores pre-change files and exits `1`; `NOT RUN` keeps changes and exits `0` with the reason reported.

## Selection catalogue

Catalogue identifiers: `acli-structure-catalogue/1` (baseline groups), `acli-structure-catalogue/2` (adds extended state management), and `acli-structure-catalogue/3` (adds the `backend` group). All identifiers are documentation-only and are not stored in `acli.yaml` or JSON.

All groups are **single-select**, with default `none`. Group order is fixed: `database`, `networking`, `di`, `stateManagement`, `backend`.

| Group / CLI flag | Options (default first) | Generated behavior |
| --- | --- | --- |
| `database` / `--database` | `none`, `room`, `datastore` | `room`: existing Room integration — catalog `room-runtime`/`room-ktx`/`room-compiler` `2.8.5`, KSP plugin `2.3.16`, `data/local/AppDatabase.kt`. `datastore`: `androidx-datastore-preferences` `1.3.0`, `data/local/UserPreferences.kt`. |
| `networking` / `--networking` | `none`, `retrofit`, `ktor` | `retrofit`: `retrofit`/`retrofit-converter-gson` `3.0.0`, `data/remote/ApiClient.kt`. `ktor`: Ktor client core/okhttp/content-negotiation/kotlinx-json `3.5.4`, `data/remote/HttpClientFactory.kt`. |
| `di` / `--di` | `none`, `hilt`, `koin` | `hilt`: `hilt-android`/`hilt-compiler` `2.61`, KSP `2.3.16` + Hilt plugin `2.61`, `AppApplication.kt`, manifest `android:name="<package>.AppApplication"`. `koin`: `koin-android` `4.2.2`, `koin-androidx-compose` `4.2.2` for Compose, `di/AppModule.kt`. |
| `stateManagement` / `--state` | `none`, `viewmodel`, `orbit`, `molecule`, `ballast` | `viewmodel`: add `androidx-lifecycle-viewmodel-ktx` `2.9.4` and `kotlinx-coroutines-android` `1.10.2` to the Version Catalog/module, and generate `presentation/AppViewModel.kt` with a deterministic `AppUiState` + `StateFlow` ViewModel scaffold (Kotlin only). `orbit`: Orbit MVI `12.0.1` (`orbit-viewmodel`, `orbit-compose`) + shared deps, `presentation/AppOrbitViewModel.kt` (`AppState`, `OrbitContainerHost`, `orbitContainer(AppState())`). `molecule`: Molecule `2.3.0` (`molecule-runtime`) + shared coroutines, `presentation/AppPresenter.kt` (`@Composable AppPresenter`, `launchAppPresenter` via `launchMolecule`); Kotlin+Compose only. `ballast`: Ballast `5.1.0` (**BSD-3-Clause**, `ballast-core`) + shared deps, `presentation/AppBallastViewModel.kt` (`AndroidViewModel`, `FifoInputStrategy`, `observeStates()`). |
| `backend` / `--backend` | `none`, `firebase`, `supabase` | `firebase`: Firebase BoM `35.3.0` (`firebase-auth` `25.0.0`, `firebase-firestore` `27.3.0`), Google Services plugin `4.6.0` with `missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN`, `data/backend/FirebaseProvider.kt` + `FirebaseSampleRepository.kt`; user-supplied `app/google-services.json` (never generated). `supabase`: `supabase-kt` `3.8.0` (`auth-kt`, `postgrest-kt`), `ktor-client-okhttp` `3.5.4` (shared with `networking=ktor` or added), serialization plugin `2.4.10`, `desugar_jdk_libs` `2.1.5`, `BuildConfig` fields from gitignored `local.properties` (`supabase.url`, `supabase.anonKey`), `data/backend/SupabaseProvider.kt` + `SupabaseSampleRepository.kt`. |

All generated source paths are under `app/src/main/kotlin/<packagePath>/` (existing integration conventions apply). Versions are pinned deterministically; catalogue v2/v3 options were validated by real-build matrices (`ACLI-046`–`ACLI-050`, Windows/JDK 21/Android SDK and macOS 27.2.1 arm64/JDK 21/default Android SDK) and are changed only with new evidence.

### Extended state management (catalogue v2, implemented `ACLI-045`–`ACLI-047`)

Catalogue v2 (`acli-structure-catalogue/2`, documentation-only identifier like v1, not stored in `acli.yaml` or JSON) keeps `stateManagement` single-select and adds `orbit` (Orbit MVI `12.0.1`), `molecule` (Molecule `2.3.0`), and `ballast` (Ballast `5.1.0`; BSD-3-Clause) after `viewmodel`, in the fixed order `none`, `viewmodel`, `orbit`, `molecule`, `ballast`. The extension is additive in schema version 3 (no schema bump or new migration step; v1/v2 still reject `structure`; `acli init` and `config-v2-to-v3-structure` stay all-`none`). `--state`, the interactive prompt (`State management (none, viewmodel, orbit, molecule, ballast)`), and schema-v3 values accept all five ids. `molecule` requires Kotlin+Compose (refused with exit `2` on Kotlin+XML, no writes). Shared dependencies (`lifecycle-viewmodel-ktx`, `kotlinx-coroutines-android`) follow final-selection retention/release rules; exclusive scaffolds/dependencies switch in one deterministic plan; conflicts, rollback, no-op, and JSON behavior match Phase 7. Full contract, scaffold shapes, and verification matrix: [state-management-options.md](state-management-options.md).

### Backend options (catalogue v3, implemented `ACLI-048`–`ACLI-050`)

**Implemented and verified (`ACLI-049`–`ACLI-050`, 2026-12-27).** Catalogue v3 (`acli-structure-catalogue/3`, documentation-only like v1/v2) appends a single-select `backend` group (`none|firebase|supabase`) after `stateManagement`, so group order is `database`, `networking`, `di`, `stateManagement`, `backend`. Local database options are unchanged. It requires **schema version 4** (`structure.backend` required; `config-v3-to-v4-backend` migration adds `backend: none`; `acli init` writes v4; loader accepts 1–4; setup requires v4 and refuses v1/v2/v3 with `acli migrate` guidance). Each provider generates two files under `data/backend/` (`FirebaseProvider.kt`/`FirebaseSampleRepository.kt`, `SupabaseProvider.kt`/`SupabaseSampleRepository.kt`), Kotlin-only but valid for both Compose and XML projects, with zero-secret configuration (Firebase: user-supplied `app/google-services.json`, never generated, with value-free guidance and the WARN strategy; Supabase: URL/anon key read from gitignored `local.properties` into `BuildConfig` with empty defaults, never written by ACLI or logged). The interactive prompt appends `Backend (none, firebase, supabase)`, the explicit flag is `--backend <none|firebase|supabase>` (invalid value exits `2`), and `--json` includes `selections.backend`/`currentSelections.backend`. Shared Ktor `ktor-client-okhttp` `3.5.4` is reused/retained across `networking=ktor` and `backend=supabase`; exclusive artifacts/build edits switch atomically; hand-edit conflicts refuse; `--validate` failure rolls back byte-for-byte. Full contract, verification matrix, platform limitation (Windows real builds; macOS not executed), and rejected/deferred candidates: [backend-options.md](backend-options.md).

### Combination rules

- Groups combine freely (for example `room` + `retrofit` + `hilt` + `viewmodel` + `firebase`), reusing shared KSP plugin/catalog entries and shared Ktor engine entries exactly as the existing integration planner does.
- Single-select means switching an option (for example `room` → `datastore`, `hilt` → `koin`, `viewmodel` → `orbit`, `orbit` → `molecule`, or `firebase` → `supabase`) requires removing the previous option and adding the new one through the reconfiguration rules below; both cannot be active in the same group.
- Structure options are **Kotlin-only**:
  - Existing Java Android projects are refused for reconfiguration with exit `2` and guidance to use Kotlin or XML/manual setup.
  - New `java` + `xml` projects may be created only when all five groups are `none`; any non-`none` structure option is rejected (exit `2`).
  - `java` + `compose` remains rejected by the existing create rules.
- Kernel/default versions are pinned to the existing template/integration versions (Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.4.10`, compile/target SDK `36`, min SDK `24`); setup never rewrites project toolchain versions.

## Routing (target defaults to cwd)

Before any write, `acli setup [path]` classifies the target:

| Target state | Behavior |
| --- | --- |
| Existing recognized native Android project | Guided reconfiguration: inspect facts, load `acli.yaml`, show current structure, collect changes, plan, confirm (interactive) / apply (explicit flags), validate/re-diagnose. |
| Missing or empty directory | Guided create-new-project flow: collect `name`, `package` (with optional `application-id`), `language`, `ui` if not provided, then run selection flow. Apply creates the project through the existing `CreateProjectService` boundary and persists schema-v4 `acli.yaml`. |
| Non-empty non-Android directory | Safe refusal (`exit 1`) with guidance; no writes. |
| Missing/unreadable path permissions or invalid flags | Operational error (`exit 1`) / usage error (`exit 2`) respectively; no writes. |

Additional routing details:

- Existing project with `acli.yaml` schema **v1/v2/v3**: refuse with clear guidance to run `acli migrate` first (exit `1`); setup never migrates implicitly.
- Existing project without `acli.yaml`: allowed; apply may create `acli.yaml` schema v4 with the selected structure after confirmation (interactive) or with explicit flags (non-interactive). `--dry-run` previews the config creation without writing.
- Non-interactive selection defaults: for an **existing** project, unspecified structure flags preserve the current `acli.yaml` selections (`none` if no config exists); for a **new** project, unspecified groups default to `none`.
- Non-TTY/`--json` without explicit selection flags (or missing required create inputs for a new project) exits `2` with guidance and never prompts.
- `acli setup` never runs Gradle unless `--validate` is passed.

## Interactive UX

- Prompts use Clikt/Mordant terminal interaction and appear only on an interactive TTY without explicit flags/`--json`.
- Flow: show target/current structure (if existing) → select each group (keyboard multi/single-select; single-select per group with `none` first) → for new projects collect name/package/language/UI → show deterministic summary and change-plan preview → ask confirmation → apply or cancel.
- Cancellation is explicit: no files are written, no config is created/modified, and the command reports cancellation with exit `0`.
- Non-interactive `--json` output follows the automation contract: one compact deterministic JSON object on stdout, no ANSI, errors on stderr, never prompts.

## `acli.yaml` schema version 4 and migration

Schema version 4 requires the top-level `structure` mapping including `backend`:

```yaml
version: 4

structure:
  database: none          # none | room | datastore
  networking: none        # none | retrofit | ktor
  di: none                # none | hilt | koin
  stateManagement: none   # none | viewmodel | orbit | molecule | ballast
  backend: none           # none | firebase | supabase
```

Rules:

- The loader accepts schema versions `1`–`4` (`ACLI-024`, `ACLI-043`, `ACLI-046`, `ACLI-049`); version 3 requires the complete 4-field `structure` block (`database`, `networking`, `di`, `stateManagement`) and rejects `backend` as an unknown field; version 4 requires the complete 5-field `structure` block (`database`, `networking`, `di`, `stateManagement`, `backend`) with valid enum values and no unknown fields. `stateManagement` accepts `none|viewmodel|orbit|molecule|ballast` in schema v3/v4 — see [state-management-options.md](state-management-options.md).
- Version 1/2 files reject a `structure` block (strict unknown-field policy); v3/v4 remain strict.
- `acli init` writes schema version `4` with all structure groups `none` (`backend: none` included; no detection of existing integrations in this scope).
- Migration catalogue adds contiguous steps **`config-v2-to-v3-structure`** (`v2 -> v3`, "Add structure selections") and **`config-v3-to-v4-backend`** (`v3 -> v4`, "Add backend selection"): the latter inserts `  backend: none` inside the existing `structure:` block after `stateManagement` (preserving comments/unrelated content) and bumps `version` to `4`; backup for v3→v4 is `acli.yaml.v3.bak`. The full chain is `v1 -> v2 -> v3 -> v4`.
- `acli setup` requires schema version `4`; older v1/v2/v3 files are refused with clear `acli migrate` guidance and no writes. New config creation (existing project without `acli.yaml`) writes v4 directly.
- `acli validate`/`acli doctor` accept versions `1`–`4` and treat structure values as configuration to persist; they do not derive authoritative project state from them when project files disagree (existing integration findings remain the source of truth).

## Selection persistence and re-run semantics

The `structure` block records the last applied selections. Setup computes the target selections, then diffs:

1. **Load current state**: `acli.yaml` structure selections (or all `none` + absent config) and live project state (catalog/build/source/manifest).
2. **Compute additions/changes**: map target selections to existing integration/state/backend generation operations through `GenerationChangePlan` (deterministic order: database, networking, di, stateManagement, backend; combined KSP/plugin and shared Ktor reuse).
3. **Compute removals** for deselected options (switching or setting `none`):
   - Remove generated source files only when they exactly match the deterministic template content for the previous package/language/UI (unmodified generated output).
   - Remove catalog entries, module dependency/plugin lines, and manifest `android:name` registrations only when they exactly match the previously generated entries and are not referenced elsewhere.
   - If any generated file was hand-edited, or an entry/file cannot be proven to be ACLI-generated/unmodified, refuse the whole reconfiguration with a conflict message and exit `1`; write nothing. The user can resolve manually and rerun.
4. **No-op**: target equals current selections and project state matches generated expectations → no writes, exit `0`, deterministic no-change output.
5. **Apply**: build one combined change plan (source/catalog/build/manifest/config), preflight all conflicts before writing, apply atomically via `GenerationPlanApplier`, re-diagnose (`doctor`/`validate` heuristics) after apply. If `--validate` is requested and fails, restore every changed/created/deleted file including `acli.yaml` and exit `1`.
6. **Idempotence**: rerunning the same selections after a successful apply produces no changes and exits `0`. Cancellation and dry-run never write.
7. **Never overwrite user code**: existing generated paths that do not match the expected template or manual edits are conflicts; setup never silently overwrites, deletes, or rewrites unrelated files.

The `acli.yaml` structure update is part of the same change plan; it is written only after all target operations are composed and preflight checks pass.

## Preview, confirmation, and JSON output

Human output includes current structure, target structure, deterministic change preview (`create`/`update`/`delete` lines), value-free backend guidance when Firebase lacks `app/google-services.json` or Supabase keys are absent from `local.properties` (human mode only, never in JSON), validation result, and next-step guidance. On cancellation/no-op it says so explicitly and writes nothing.

`acli setup --json` emits one compact deterministic JSON object (schema version `1`, additive new command shape):

```json
{
  "schemaVersion": 1,
  "command": "setup",
  "target": "/abs/path",
  "mode": "reconfigure",
  "result": "applied",
  "dryRun": false,
  "currentSelections": {"database": "none", "networking": "none", "di": "none", "stateManagement": "none", "backend": "none"},
  "selections": {"database": "room", "networking": "retrofit", "di": "hilt", "stateManagement": "viewmodel", "backend": "none"},
  "changes": ["update gradle/libs.versions.toml: ..."],
  "rolledBack": false,
  "failureMessage": null,
  "configFile": "acli.yaml",
  "buildValidation": null
}
```

- `mode`: `reconfigure` for existing Android projects, `create` for new/missing/empty directories.
- `result`: `applied`, `dry-run`, `no-op`, `cancelled`, or `rolled-back`.
- `changes`: deterministic `GenerationChangePlan.preview()` strings.
- Non-TTY/`--json` without explicit selection flags or missing create inputs: exit `2`, stdout empty, guidance on stderr.

## Exit codes and automation contract

| Condition | Exit code |
| --- | --- |
| Applied, dry-run preview, no-op, or interactive cancellation | `0` |
| Conflict, apply/validation failure/rollback, unsafe non-Android non-empty target, outdated `acli.yaml` schema requiring migration | `1` |
| Usage errors, invalid option values, missing required create inputs, non-TTY/`--json` without explicit selection flags, Java existing project reconfiguration, Java+Compose, Java with non-`none` structure selection, `molecule` on Kotlin+XML | `2` |
| Unexpected exception | `4` (global mapping) |

- Interactive prompting only on explicit invocation in a TTY; `--json`, CI, piped output, and non-interactive flags never prompt or read stdin.
- `--validate` uses the project's own Gradle wrapper only when explicitly requested; missing SDK/reason -> `NOT RUN` (kept, exit `0`); wrapper failure -> rollback, exit `1`.
- `--dry-run` writes nothing even if `--validate` is present (validation reports `NOT RUN`/not executed).
- No secrets or sensitive values in output; target paths normalized to `/` in JSON.

## Verification and test plan (`ACLI-044`)

- **Catalogue/planner unit tests**: every group/option generates deterministic expected operations; `viewmodel` scaffold/deps; single-select mapping; Kotlin-only enforcement; no speculative changes.
- **Config v3 tests**: loader accepts v1/v2/v3, rejects unknown/invalid `structure` fields; `acli init` writes v3; `config-v2-to-v3-structure` migration preserves comments/order, round-trips v1→v2→v3, backs up/validates/rolls back.
- **Service/flow tests**: existing-project reconfiguration add/change/remove; missing/empty create-new + setup; non-empty non-Android refusal; non-TTY refusal; cancellation/no-op; conflict refusal for hand-edited files; combined multi-group generation with shared KSP; rollback on write/validation failure; rerun idempotence.
- **CLI tests**: simulated interactive input; explicit flag parity; `--dry-run`/`--json`; `--validate` PASSED/FAILED/NOT_RUN; exit codes `0`/`1`/`2`; stdout/stderr separation; no ANSI in JSON.
- **Automation contract**: one-line deterministic JSON document shape for setup; no prompts in non-interactive mode; help lists all flags.
- **Real-build verification**: representative selected combinations on macOS and Windows where feasible (at least Room+Hilt+ViewModel Compose, Retrofit+Koin, DataStore+ViewModel XML, and a reconfigure add/change/remove scenario); `doctor`/`validate` clean after apply; generated projects build with `assembleDebug testDebugUnitTest`.

## Verification matrix and evidence (`ACLI-044`)

Environment: Windows, JDK 21 (`%USERPROFILE%\.jdks\temurin-21`), Android SDK `E:\Android`, Gradle Wrapper `9.6.0` in generated projects; verification date 2026-12-25. Implementation/latest commits: feature `89a3861`, CI smoke fix `78ce1e7`, closeout commit follows.

| Behaviour / case | Automated coverage | Result |
| --- | --- | --- |
| Existing-project reconfigure add room+hilt (shared single KSP/alias), idempotent rerun, switch room → datastore keeping hilt/KSP | `SetupServiceTest`, `SetupCommandTest` | PASS: deterministic plan, generated files/catalog/build/manifest/config updated, unmodified Room files/catalog entries removed safely |
| ViewModel state-management add/remove (catalog/deps/`AppViewModel.kt`) | `SetupServiceTest` | PASS: added and removed cleanly |
| Validation failure rollback (existing project and new project cleanup) | `SetupServiceTest` | PASS: pre-change files restored byte-for-byte / created files removed |
| Routing/refusals: non-Android non-empty, Java existing, outdated schema (v2), hand-edited generated file conflict | `SetupServiceTest`, `SetupCommandTest` | PASS: safe refusal or conflict, no partial writes |
| Interactive prompt/confirm/cancel with deterministic input seam | `SetupCommandTest` | PASS: cancel writes nothing; confirm applies |
| Non-interactive/JSON behavior: missing explicit flags exit `2`, `--dry-run` no writes, apply, no-op rerun, single-line deterministic no-ANSI JSON, `setup --help` | `SetupCommandTest`, `AutomationContractTest` | PASS |
| Schema v3 loader/init/migration chain (`v1 -> v2 -> v3`, `config-v2-to-v3-structure`, v1/v2/v3 validation, CLI migrate) | `AcliConfigLoaderTest`, `ConfigMigrationEngineTest`, `InitProjectServiceTest`, `InitCommandTest`, `MigrateProjectServiceTest`, `MigrateCommandTest`, `AutomationContractTest` | PASS |
| New-project create flow with selections + schema-v3 config + Java restrictions | `SetupServiceTest`, `SetupCommandTest` | PASS |
| Real build: new Kotlin+Compose project with DataStore + Ktor + ViewModel | Local Windows/JDK 21/Android SDK (`acli setup`, then `assembleDebug testDebugUnitTest`) | **BUILD SUCCESSFUL** |
| Real build: new Kotlin+Compose project with Room + Retrofit + Hilt + ViewModel via `setup --validate`; `doctor`/`validate` JSON clean | Local Windows/JDK 21/Android SDK | **Build validation PASSED**; `doctor`/`validate` valid, 0 findings |
| Real build: reconfigure that project to DataStore + Ktor + Koin + ViewModel via `setup --validate` (removals + additions) | Local Windows/JDK 21/Android SDK | **Build validation PASSED**; `doctor`/`validate` clean, 0 findings |
| Docs link integrity | repository link scan | `LINKS_OK` |

Commands verified on Windows/JDK 21:

```powershell
.\gradlew.bat clean test --rerun-tasks --console=plain
.\gradlew.bat build installDist --console=plain
.\build\install\acli\bin\acli.bat setup <new-project> --name ... --package ... --language kotlin --ui compose --database room --networking retrofit --di hilt --state viewmodel --validate
.\build\install\acli\bin\acli.bat setup <existing-project> --database datastore --networking ktor --di koin --validate
.\build\install\acli\bin\acli.bat doctor <project> --json
.\build\install\acli\bin\acli.bat validate <project> --json
```

Platform limitation: setup-specific real builds and verification ran on Windows only; macOS/Linux execution of the setup feature was not available in this environment (baseline macOS validation was completed 2026-12-24). No Android build/device execution is involved in setup itself unless `--validate` is requested.

## Non-goals / limitations (v1)

- No multi-group multi-select within a group; no additional groups beyond `database`/`networking`/`di`/`stateManagement`/`backend` in the implemented v1/v2/v3 catalogue. Catalogue v2 state management (`none|viewmodel|orbit|molecule|ballast`) and catalogue v3 backend (`none|firebase|supabase`, zero-secret configuration) are implemented ([state-management-options.md](state-management-options.md), [backend-options.md](backend-options.md)); custom versions and additional state-management/backend options beyond the pinned catalogue are not supported.
- No Groovy DSL, custom catalog paths, multi-module generation (setup targets the primary app module), or Java structure options.
- No automatic removal of hand-edited generated code; conflicts refuse and require manual resolution.
- No device/emulator runtime tests, release/minified builds, or arbitrary third-party template mutation.
- No implicit schema migration of existing `acli.yaml`; the user runs `acli migrate` explicitly.
- No AI-generated code or prose-driven edits; every operation comes from the pinned catalogue.

## Related documents

- [cli-commands.md](cli-commands.md) — command syntax/exit-code contract
- [cli-automation.md](cli-automation.md) — JSON/stream/non-interactive contract
- [project-configuration.md](project-configuration.md) — `acli.yaml` schema and migrations
- [state-management-options.md](state-management-options.md) — implemented extended state-management catalogue v2 and verification matrix (`ACLI-045`–`ACLI-047`)
- [backend-options.md](backend-options.md) — implemented catalogue v3 `backend` group, schema v4, zero-secret contract, verification matrix, and rejected/deferred candidates (`ACLI-048`–`ACLI-050`)
- [generation-matrix.md](generation-matrix.md) — existing integration generation catalogue and real-build validation
- [safe-remediation.md](safe-remediation.md) — Phase 7 remediation catalogue/safety contract
- [TASK.md](../../TASK.md) — Phase 7–9 setup tasks (`ACLI-042`–`ACLI-050`)
