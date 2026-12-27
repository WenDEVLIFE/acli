# Extended State Management Options Contract

> **Status: Implemented and verified (`ACLI-045`–`ACLI-047`, 2026-12-25).** Catalogue v2 (`acli-structure-catalogue/2`) is implemented in `acli setup`, the `acli.yaml` loader, and generated-project planning, and is covered by automated tests and real `--validate` builds on Windows (JDK 21, Android SDK `E:\Android`). macOS real builds for the catalogue v2 options were not executed in this environment; see [Verification matrix and evidence](#verification-matrix-and-evidence-acli-047).

## Purpose and outcome

Catalogue v2 extends the guided-setup `stateManagement` selection beyond `none|viewmodel` with a small, pinned, deterministically generated set of Kotlin state-management options. The extended catalogue keeps the Phase 7 contracts unchanged: single-select groups, `acli.yaml` schema-v3 persistence without a bump, shared dependency/plugin reuse, unmodified-output-only removals, hand-edit conflict refusal, idempotent no-op reruns, byte-for-byte `--validate` rollback, cancellation writing nothing, and non-interactive/`--json` parity.

The outcome is that `acli setup` can select `orbit`, `molecule`, or `ballast` in addition to `viewmodel`, add or remove the option through the normal change-plan boundary, and switch between options safely while keeping `viewmodel` behavior unchanged.

## Catalogue v2 overview

Catalogue identifier: `acli-structure-catalogue/2`. Like catalogue v1 (`acli-structure-catalogue/1`), this identifier is **documentation-only**: it is not stored in `acli.yaml` and adds no JSON field.

`stateManagement` remains **single-select** with default `none`. Fixed option order: `none`, `viewmodel`, `orbit`, `molecule`, `ballast`. The other structure groups (`database`, `networking`, `di`) are unchanged from catalogue v1.

All scaffold files live under `app/src/main/kotlin/<packagePath>/presentation/` (the module prefix follows the existing setup conventions; `package <package>.presentation`). Each option generates exactly one state-holder scaffold file at the same depth as the existing `viewmodel` scaffold; there is no `MainActivity`, screen, navigation, or manifest wiring and no generated test.

| Id | Library | Pinned version | License | Artifacts (catalog aliases) | Scaffold file | State shape |
| --- | --- | --- | --- | --- | --- | --- |
| `none` | — | — | — | — | — | — |
| `viewmodel` | AndroidX Lifecycle ViewModel + kotlinx.coroutines | `2.9.4` / `1.10.2` | Apache-2.0 | `lifecycle-viewmodel-ktx`, `kotlinx-coroutines-android` | `presentation/AppViewModel.kt` | `AppUiState(message = "Ready")` via `StateFlow` (unchanged) |
| `orbit` | Orbit MVI | `12.0.1` (2026-08-28) | Apache-2.0 | `orbit-viewmodel`, `orbit-compose`; plus shared `lifecycle-viewmodel-ktx`, `kotlinx-coroutines-android` | `presentation/AppOrbitViewModel.kt` | `AppState(message = "Ready")` via an AndroidX-ViewModel-backed Orbit container (`OrbitContainerHost`, `orbitContainer(AppState())`, `StateFlow`) |
| `molecule` | Molecule | `2.3.0` (2026-12-02) | Apache-2.0 | `molecule-runtime`; plus shared `kotlinx-coroutines-android` | `presentation/AppPresenter.kt` | `AppUiState(message = "Ready")` via `@Composable fun AppPresenter(): AppUiState` and `launchMolecule(RecompositionMode.Immediate)` returning `StateFlow` |
| `ballast` | Ballast | `5.1.0` (2026-06-10) | **BSD-3-Clause** | `ballast-core`; plus shared `lifecycle-viewmodel-ktx`, `kotlinx-coroutines-android` | `presentation/AppBallastViewModel.kt` | `AppUiState(message = "Ready")` via an AndroidX `AndroidViewModel`-backed Ballast state holder (`FifoInputStrategy.typed`, `observeStates()`, `StateFlow`) |

Notes:

- Library versions and release dates come from Maven Central metadata (`maven-metadata.xml`, `lastUpdated`) and GitHub releases checked on 2026-12-25 (see [Research evidence and sources](#research-evidence-and-sources)).
- All new libraries are permissive open source. Ballast is **BSD-3-Clause**, which is distinct from the Apache-2.0 libraries and is recorded explicitly for license review.
- No new Gradle plugin, KSP plugin, or annotation processor is added for any option. Platform baseline pins remain Kotlin `2.4.10`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, Compose BOM `2025.06.01`.

### Catalog alias, dependency, plugin, and DI conventions

New options follow the existing `IntegrationPlanner`/`StructureSetupPlanner` conventions rather than introducing new syntax:

- Version Catalog libraries are appended to `[libraries]` as inline entries `alias = { module = "<group:artifact>", version = "<pinned>" }`.
- The Gradle accessor is derived from the alias by replacing `-` with `.` (for example `orbit-viewmodel` → `libs.orbit.viewmodel`), and dependencies are appended to the module's `dependencies { }` block as exact `implementation(libs.<accessor>)` lines.
- New dependencies use the shared libraries only where listed below; no plugin, KSP, or DI artifact is added for `orbit`, `molecule`, or `ballast`.
- Shared libraries use the existing catalogue aliases and pins:

| Alias | Coordinate | Version | License | Dependency line |
| --- | --- | --- | --- | --- |
| `lifecycle-viewmodel-ktx` | `androidx.lifecycle:lifecycle-viewmodel-ktx` | `2.9.4` | Apache-2.0 | `implementation(libs.lifecycle.viewmodel.ktx)` |
| `kotlinx-coroutines-android` | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 | `implementation(libs.kotlinx.coroutines.android)` |

Scaffold source text and API symbols were finalized in `ACLI-046` against the pinned library APIs and are proven by real `--validate` builds. The contract fixes file paths, primary symbol names, package placement, dependency set, and behavior-level shape.

## Schema, loader, and migration decision

- **Additive in schema version 3 — no schema bump and no new migration step.** `acli.yaml` `structure.stateManagement` keeps the same field and version.
- `StateManagementOption` includes `ORBIT("orbit")`, `MOLECULE("molecule")`, and `BALLAST("ballast")` after `VIEWMODEL("viewmodel")` in the fixed order above.
- `AcliConfigLoader` validates `structure.stateManagement` against `StateManagementOption.entries` ids, so the new ids are valid in schema v3 with no format change.
- All existing v1/v2/v3 files remain valid; v1/v2 continue to reject a `structure` block as unknown fields.
- `acli init` and migration `config-v2-to-v3-structure` keep writing all-`none` structure values. No migration rewrites an existing selection.
- **Forward compatibility:** older CLI releases (released before this change) reject `orbit`, `molecule`, or `ballast` as an invalid `structure.stateManagement` value (`config-invalid`). They remain valid for `none|viewmodel` files. Use a CLI version that includes this catalogue to read or modify the new values; ACLI never silently downgrades or rewrites them.

## Per-option contract

All new options are **Kotlin-only**. Existing Java behavior is unchanged: existing Java Android projects are refused for setup/reconfiguration with exit `2`; new Java+XML projects may be created only with all structure groups `none`; Java+Compose remains rejected. Catalogue v1 `viewmodel` behavior (dependencies, `AppViewModel.kt`, removal, reconfiguration) remains unchanged apart from the shared-dependency reuse rule below.

### `viewmodel` (unchanged baseline)

- **Dependencies:** `lifecycle-viewmodel-ktx` `2.9.4`, `kotlinx-coroutines-android` `1.10.2`.
- **Scaffold:** `presentation/AppViewModel.kt` — `AppUiState(message = "Ready")` data class and `AppViewModel : ViewModel()` exposing `uiState: StateFlow<AppUiState>`.
- **Plugins/DI:** none.

### `orbit`

- **Library:** Orbit MVI `12.0.1`, Apache-2.0.
- **Catalog aliases / dependency set:**
  - `orbit-viewmodel` = `org.orbit-mvi:orbit-viewmodel:12.0.1` → `implementation(libs.orbit.viewmodel)`
  - `orbit-compose` = `org.orbit-mvi:orbit-compose:12.0.1` → `implementation(libs.orbit.compose)` (included for lifecycle-aware Compose state collection)
  - shared `lifecycle-viewmodel-ktx` and `kotlinx-coroutines-android` (see [Shared-dependency reuse](#shared-dependency-reuse))
- **Plugins / KSP / DI:** no Gradle plugin, no KSP/annotation processor, no special DI artifact. The generated ViewModel works with standard ViewModel factories for Hilt (`hiltViewModel()`) and Koin (`viewModel`).
- **Scaffold:** `presentation/AppOrbitViewModel.kt` (single file) — `AppState(message = "Ready")` data class; `class AppOrbitViewModel : ViewModel(), OrbitContainerHost<AppState, AppState, Nothing>` with `override val container: OrbitContainer<AppState, AppState, Nothing> = orbitContainer(AppState())`, exposing `val uiState: StateFlow<AppState> get() = container.stateFlow` and `fun updateMessage(message: String)` (an `intent { reduce { state.copy(message = message) } }`). Primary symbols: `AppState` and `AppOrbitViewModel`.

### `molecule`

- **Library:** Molecule `2.3.0`, Apache-2.0.
- **Catalog aliases / dependency set:**
  - `molecule-runtime` = `app.cash.molecule:molecule-runtime:2.3.0` → `implementation(libs.molecule.runtime)`
  - shared `kotlinx-coroutines-android`
- **Plugins / DI:** reuses the baseline Compose compiler plugin already applied to Kotlin+Compose projects; no extra Gradle plugin (the legacy `molecule-gradle-plugin` is **not** needed). Constructor injection only — no DI module or DI artifact is generated.
- **Compose requirement:** `molecule-runtime` requires `compileSdk` `36` (satisfied by the baseline). The scaffold is a `@Composable` presenter, so `molecule` requires the baseline Compose compiler plugin and is valid only for Kotlin+Compose projects; selecting it on a Kotlin+XML project is refused with exit `2` and guidance, with no writes.
- **Scaffold:** `presentation/AppPresenter.kt` — `AppUiState(message = "Ready")` data class, `@Composable fun AppPresenter(): AppUiState`, and `fun CoroutineScope.launchAppPresenter(): StateFlow<AppUiState>` using `launchMolecule(mode = RecompositionMode.Immediate) { AppPresenter() }`. Primary symbols: `AppUiState` and `AppPresenter`.

### `ballast`

- **Library:** Ballast `5.1.0`, **BSD-3-Clause** (permissive, distinct from the Apache-2.0 options above).
- **Catalog aliases / dependency set:**
  - `ballast-core` = `io.github.copper-leaf:ballast-core:5.1.0` → `implementation(libs.ballast.core)`
  - shared `lifecycle-viewmodel-ktx` and `kotlinx-coroutines-android`
- **Plugins / DI:** no plugin, no KSP/annotation processor, no Compose artifact (collect the exposed `StateFlow` with `collectAsState()` in Compose or the project's normal collection mechanism), no DI module. The ViewModel uses normal ViewModel factories / constructor injection.
- **Scaffold:** `presentation/AppBallastViewModel.kt` — `AppUiState(message = "Ready")` data class; `sealed interface AppInput` with `data class UpdateMessage(val message: String)`; and `class AppBallastViewModel : AndroidViewModel<AppInput, Nothing, AppUiState>` configured with `BallastViewModelConfiguration.Builder()`, `inputStrategy = FifoInputStrategy.typed<AppInput, Nothing, AppUiState>()`, `withViewModel(initialState = AppUiState(), inputHandler = AppBallastInputHandler(), name = "AppBallastViewModel")`, and `.build()`. It exposes `val uiState: StateFlow<AppUiState> = observeStates()` and `fun updateMessage(message: String)` (`trySend(AppInput.UpdateMessage(message))`), with a private `InputHandler` updating state. Imports include `com.copperleaf.ballast.build`, `com.copperleaf.ballast.withViewModel`, and `com.copperleaf.ballast.core.AndroidViewModel`. Primary symbols: `AppUiState` and `AppBallastViewModel`.

## Shared-dependency reuse

- The planner computes the required library set from the **final** selection across all structure groups/modules, not per option in isolation.
- An alias/accessor required by more than one selected feature is added **once** and removed only when no remaining selected feature requires it. This applies to `kotlinx-coroutines-android`, `lifecycle-viewmodel-ktx`, and the new options as well as `viewmodel`.
- Existing catalog entries/plugins are reused only when they match the expected coordinate/id (the existing planner rule). An existing catalog alias with a different coordinate, the same coordinate under another alias, or a build-file accessor in an unexpected form is a conflict, not a reuse or overwrite.
- Switching options keeps shared libraries that the new option still requires. For example:
  - `viewmodel` → `orbit`: keep `lifecycle-viewmodel-ktx` and `kotlinx-coroutines-android`, remove `AppViewModel.kt`, add `orbit-viewmodel`, `orbit-compose`, and `AppOrbitViewModel.kt`.
  - `orbit` → `molecule`: remove `orbit-viewmodel`, `orbit-compose`, and `AppOrbitViewModel.kt`; keep `kotlinx-coroutines-android`; remove `lifecycle-viewmodel-ktx` if nothing else selected requires it; add `molecule-runtime` and `AppPresenter.kt`.
  - `orbit` → `ballast`: remove `orbit-viewmodel`, `orbit-compose`, and `AppOrbitViewModel.kt`; keep both shared libraries; add `ballast-core` and `AppBallastViewModel.kt`.
  - any → `none`: remove the scaffold and exclusive libraries; remove shared libraries only when no other selected feature requires them.

## Conflicts, removal, and reconfiguration rules

- **Single-select switching:** changing `stateManagement` removes the previous option (scaffold plus its exclusive dependencies, catalog entries, and accessors) and adds the new option within one deterministic plan. Group order remains `database`, `networking`, `di`, `stateManagement`.
- **Conflict refusal (exit `1`, no writes):**
  - existing catalog alias with a different coordinate; existing coordinate under a different alias;
  - existing accessor/line mismatch or a build-file reference in an unexpected form;
  - scaffold target already exists when adding an option;
  - removal source file is not byte-equal to the generated content for the current package;
  - missing or ambiguous anchors (`[libraries]`, `dependencies {`, `build.gradle.kts`, catalog file);
  - any hand-edited generated file or modified catalog/build line.
- **Removal safety:** delete the scaffold only when it is byte-equal to the deterministic generated content for the package; remove catalog/build lines only when they exactly match the expected generated lines (with target-file line-ending handling). Hand-edited generated files are never deleted or rewritten; the whole reconfiguration refuses until the user resolves the conflict manually.
- **No-op reruns:** when target selections equal current selections and the project matches generated expectations, setup writes nothing, reports no-op, and exits `0`.
- **Rollback and cancellation:** `--validate` failure restores every changed/created/deleted file (including `acli.yaml` and catalog/build files) and exits `1`; interactive cancellation and `--dry-run` write nothing.
- **Never overwrite user code:** existing files are only added when absent; removals only apply to unmodified generated output.

## CLI, UX, JSON, and exit codes

- **Interactive prompt:** `State management (none, viewmodel, orbit, molecule, ballast)` with numeric choices in that fixed order (`1` = `none`, `2` = `viewmodel`, `3` = `orbit`, `4` = `molecule`, `5` = `ballast`); option names remain accepted. Default remains the current selection (new projects: `none`).
- **Explicit flag:** `--state` accepts all five ids (`none`, `viewmodel`, `orbit`, `molecule`, `ballast`); any other value is a usage error exiting `2`. Non-TTY/`--json` without explicit selection flags still exits `2` with guidance and never prompts.
- **JSON:** `selections.stateManagement` (and `currentSelections.stateManagement`) writes the chosen id string. No new JSON fields, no catalogue-version field; the single compact deterministic JSON document contract is unchanged.
- **Exit codes:** unchanged — `0` applied/dry-run/no-op/cancel; `1` conflict/apply/validation failure/rollback/unsafe target/outdated schema; `2` usage errors, invalid option values, unsupported project/Java/UI combinations, non-TTY without flags; `4` unexpected.
- **PTY smoke script:** `.github/scripts/setup-menu-smoke.py` uses the updated prompt literal and menu indices (fixed order above). In addition to the existing create/cancel/remove flows, it exercises selecting `orbit` through the interactive menu and then switching `orbit` → `molecule` through a second reconfigure run, asserting exit `0`, all prompts answered, selected-structure output, `acli.yaml` updates, and scaffold add/remove (`AppOrbitViewModel.kt` then `AppPresenter.kt`). It runs in CI (`.github/workflows/ci.yml`) and release verification (`.github/workflows/release.yml`).

## Compatibility and verification policy

Baseline: Kotlin `2.4.10`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, Compose BOM `2025.06.01`.

- Research on 2026-12-25 (Maven Central metadata/POM/AAR metadata and release docs) indicated that Orbit MVI `12.0.1`, Molecule `2.3.0`, and Ballast `5.1.0` are compatible with the baseline.
- `--validate` real builds (`assembleDebug` + `testDebugUnitTest`, through the project's own Gradle wrapper) are mandatory for shipping a catalogue option. If any option fails the baseline build, it must be removed from the catalogue and moved to deferred/rejected in the same change; no unvalidated option ships. All five options in catalogue v2 passed real builds on Windows on 2026-12-25 (see below).
- Automated coverage in `ACLI-046`/`ACLI-047`: per-option planner/spec coverage through `SetupServiceTest` and `SetupCommandTest`, reconfiguration/conflict/rollback/idempotence tests, CLI option/exit-code tests, `--json` single-document tests, non-TTY refusal, schema loader tests, and the extended PTY menu smoke.

## Verification matrix and evidence (ACLI-047)

Environment: Windows, JDK 21 (`temurin-21`), Android SDK `E:\Android`, installed `build/install/acli/bin/acli.bat`; verification date 2026-12-25. `--validate` runs `assembleDebug testDebugUnitTest` through the generated project's own Gradle wrapper.

### Automated coverage

| Behaviour / case | Automated coverage | Result |
| --- | --- | --- |
| Each option alone on a new Kotlin+Compose project (`viewmodel`, `orbit`, `molecule`, `ballast`) | `SetupServiceTest`, `SetupCommandTest` | PASS: deterministic scaffold/dependencies; real build `Build validation: PASSED`, `doctor`/`validate` 0 findings |
| Representative combinations with database/networking/DI (`Room+Retrofit+Hilt+orbit`, `DataStore+Ktor+Koin+molecule`, `Room+Ktor+Hilt+ballast`, `DataStore+Retrofit+Koin+viewmodel`) | `SetupServiceTest`, `SetupCommandTest`, `GenerationMatrixTest` | PASS: deterministic plans; all four real builds `Build validation: PASSED`, `doctor`/`validate` 0 findings |
| Reconfiguration chain `viewmodel -> orbit -> molecule -> ballast -> none` with shared-dependency retention/release, scaffold swap, `acli.yaml` update, and no-op rerun | `SetupServiceTest` | PASS: exclusive scaffold/catalog/dependency removal, shared `lifecycle-viewmodel-ktx`/`kotlinx-coroutines-android` kept/released correctly, rerun `result: "no-op"` |
| Hand-edited scaffold refusal, catalog alias/coordinate/build-accessor conflicts, validation rollback on switch | `SetupServiceTest` | PASS: exit `1` conflict/rollback with no partial writes; byte-for-byte restore |
| Molecule on Kotlin+XML refused (new and existing projects, no writes) | `SetupServiceTest`, `SetupCommandTest` | PASS: exit `2` with Compose guidance, no writes |
| Invalid `--state` value (for example `circuit`) | `SetupCommandTest` | PASS: exit `2` |
| Extended ids valid in schema v3, unknown values rejected | `AcliConfigLoaderTest` | PASS |
| `--state orbit --json` single compact deterministic document with `selections.stateManagement = orbit` and unchanged keys | `AutomationContractTest` | PASS |
| Interactive menu lists all five options and applies extended selection; cancel writes nothing | `SetupCommandTest` | PASS |
| PTY menu smoke: create flow, cancel, remove selection, `orbit` add, `orbit -> molecule` switch, non-TTY refusal | `.github/scripts/setup-menu-smoke.py` (CI `ci.yml`, release `release.yml`) | Script extended and syntax-checked; runs in CI and release verification |
| Full suite | `.\gradlew.bat test --rerun-tasks --console=plain` | **256 tests, 39 suites, 0 failures** (independently re-verified 2026-12-25) |

### Real-build matrix

| Case | Verification | Result |
| --- | --- | --- |
| Option alone on new Kotlin+Compose: `viewmodel`, `orbit`, `molecule`, `ballast` | `acli setup <dir> ... --state <option> --validate` | `Build validation: PASSED` for all four; `doctor`/`validate` clean (0 findings) |
| `Room + Retrofit + Hilt + orbit` | `acli setup ... --validate` | `Build validation: PASSED` |
| `DataStore + Ktor + Koin + molecule` | `acli setup ... --validate` | `Build validation: PASSED` |
| `Room + Ktor + Hilt + ballast` | `acli setup ... --validate` | `Build validation: PASSED` |
| `DataStore + Retrofit + Koin + viewmodel` | `acli setup ... --validate` | `Build validation: PASSED` |
| Reconfiguration chain on an existing project: `viewmodel -> orbit -> molecule -> ballast -> none` | Repeated `acli setup <dir> --state <next> --validate` | Each step `Build validation: PASSED` with clean `doctor`/`validate` (0 findings) and scaffold/library transitions verified; rerun `--state none --json` reports `no-op` |
| Molecule on Kotlin+XML (new and existing) | `acli setup ... --state molecule` | Refused exit `2` with guidance; no writes |
| Invalid `--state` value | `acli setup ... --state circuit` | Exit `2` |
| Independent re-run of `DataStore + Ktor + Koin + molecule` | Orchestrator re-ran `acli setup ... --validate` | `Build validation: PASSED`; `doctor`/`validate` clean |

Commands verified on Windows/JDK 21:

```powershell
.\gradlew.bat test --rerun-tasks --console=plain
.\gradlew.bat build installDist --console=plain
.\build\install\acli\bin\acli.bat setup <dir> --name <Name> --package <package> --language kotlin --ui compose --state <option> --validate
.\build\install\acli\bin\acli.bat setup <dir> --database room --networking retrofit --di hilt --state orbit --validate
.\build\install\acli\bin\acli.bat setup <existing-project> --state molecule --validate
.\build\install\acli\bin\acli.bat doctor <dir> --json
.\build\install\acli\bin\acli.bat validate <dir> --json
python -m py_compile .github/scripts/setup-menu-smoke.py
```

**Platform verification:** Windows real builds ran on 2026-12-25; macOS 27.2.1 arm64/JDK 21/default Android SDK (`~/Library/Android/sdk`) verified on 2026-12-27 on copies of an existing Android Studio Compose project (AGP `9.3.0`/Gradle `9.9.3`): `orbit`, `molecule`, and `ballast` each `--validate` PASSED, `orbit -> molecule` switch PASSED (removed Orbit scaffold/deps, added Molecule, updated `acli.yaml`), and `molecule` on Kotlin+XML refused with exit `2` and no writes. The automated suite and the PTY smoke run on Linux CI; Linux real builds remain unverified.

## Rejected and deferred candidates

Research date 2026-12-25 (Maven Central metadata/POM/AAR metadata, release notes, and project docs; no builds run at research time). These candidates are **not** offered by catalogue v2.

| Candidate | Version | Decision | Reason | Revisit condition | Evidence |
| --- | --- | --- | --- | --- | --- |
| Circuit (Slack) | `0.40.0` | **Reject** | `circuit-foundation-android` AAR declares `minCompileSdk 37` (0.36.0–0.40.0) against baseline `compileSdk` `36`; invasive architecture framework (screens/presenters/backstack); first-class Hilt support needs the KSP codegen plugin and there is no Koin mode. | Revisit if the baseline moves to `compileSdk` ≥ `37` and an architecture-level catalogue is designed. | [Maven Central](https://repo1.maven.org/maven2/com/slack/circuit/circuit-foundation-android/maven-metadata.xml), [GitHub releases](https://github.com/slackhq/circuit/releases) |
| MVIKotlin | `4.4.0` | **Defer** | No Compose artifact and no AndroidX ViewModel integration; needs a tested flow/lifecycle bridge and pulls the Essenty lifecycle library. | A future contract with a tested Compose/ViewModel bridge and baseline validation. | [Maven Central](https://repo1.maven.org/maven2/com/arkivanov/mvikotlin/), [GitHub releases](https://github.com/arkivanov/MVIKotlin/releases) |
| Mavericks (Airbnb) | `3.1.1` | **Defer** | POM still pins Kotlin `1.9.22`, Compose `1.2.1`, Lifecycle `2.6.1`, and Hilt `2.50`; requires app-level `Mavericks.initialize`; Hilt-first with no first-class Koin artifact. | A release aligned with the baseline toolchain and a Koin story. | [Maven Central](https://repo1.maven.org/maven2/com/airbnb/android/mavericks/maven-metadata.xml), [GitHub releases](https://github.com/airbnb/mavericks/releases) |
| Decompose | `3.7.0` | **Defer** | Full component/navigation architecture, not a state-holder; does not fit the single-file state-management catalogue. | A future navigation/architecture catalogue. | [Maven Central](https://repo1.maven.org/maven2/com/arkivanov/decompose/decompose/maven-metadata.xml), [GitHub releases](https://github.com/arkivanov/Decompose/releases) |

The rejected/deferred conclusions above come from metadata/docs research; catalogue v2 ships only the options that passed the `ACLI-046`/`ACLI-047` real-build gate.

## Non-goals and limitations

- No multi-select state management; one option per project at a time.
- No custom versions, repository overrides, or user-selectable artifact coordinates; versions are pinned in the catalogue and changed only with new evidence.
- No `MainActivity`, screen, navigation, back-stack, or manifest wiring; no generated tests for scaffolds.
- No DI modules or DI-specific artifacts; Hilt/Koin integration relies on standard ViewModel factories and constructor injection.
- No Gradle plugins, KSP, or annotation processors for the new state-management options.
- No new schema version, migration step, or config/JSON catalogue-version field.
- No forward compatibility for older CLI releases reading new `stateManagement` ids; they report `config-invalid`.
- No Groovy DSL, custom catalog paths, or multi-module generation; setup targets the primary app module as in catalogue v1.
- No automatic removal of hand-edited generated files; conflicts refuse and require manual resolution.
- Accepted options ship only after `ACLI-046`/`ACLI-047` real builds pass; all five catalogue v2 options passed real builds on Windows on 2026-12-25, and `orbit`, `molecule`, and `ballast` passed real builds on macOS on 2026-12-27.

## Research evidence and sources

Research performed 2026-12-25 against Maven Central metadata (`repo1.maven.org/maven2/.../maven-metadata.xml`, including `lastUpdated` dates), POM/AAR metadata, and GitHub release notes; no Gradle builds were run for this contract.

Accepted option sources:

- Orbit MVI: [orbit-viewmodel metadata](https://repo1.maven.org/maven2/org/orbit-mvi/orbit-viewmodel/maven-metadata.xml), [orbit-compose metadata](https://repo1.maven.org/maven2/org/orbit-mvi/orbit-compose/maven-metadata.xml), [GitHub releases](https://github.com/orbit-mvi/orbit-mvi/releases) (release `12.0.1`).
- Molecule: [molecule-runtime metadata](https://repo1.maven.org/maven2/app/cash/molecule/molecule-runtime/maven-metadata.xml), [GitHub releases](https://github.com/cashapp/molecule/releases) (release `2.3.0`).
- Ballast: [ballast-core metadata](https://repo1.maven.org/maven2/io/github/copper-leaf/ballast-core/maven-metadata.xml), [GitHub releases](https://github.com/copper-leaf/ballast/releases) (release `5.1.0`, BSD-3-Clause).

Rejected/deferred candidate sources:

- Circuit: [circuit-foundation-android metadata](https://repo1.maven.org/maven2/com/slack/circuit/circuit-foundation-android/maven-metadata.xml), [GitHub releases](https://github.com/slackhq/circuit/releases) (release `0.40.0`).
- MVIKotlin: [Maven Central group](https://repo1.maven.org/maven2/com/arkivanov/mvikotlin/), [GitHub releases](https://github.com/arkivanov/MVIKotlin/releases) (release `4.4.0`).
- Mavericks: [mavericks metadata](https://repo1.maven.org/maven2/com/airbnb/android/mavericks/maven-metadata.xml), [GitHub releases](https://github.com/airbnb/mavericks/releases) (release `3.1.1`).
- Decompose: [decompose metadata](https://repo1.maven.org/maven2/com/arkivanov/decompose/decompose/maven-metadata.xml), [GitHub releases](https://github.com/arkivanov/Decompose/releases) (release `3.7.0`).

## Related documents

- [guided-setup.md](guided-setup.md) — implemented guided setup/reconfiguration contract, catalogue v1 and v2, and verification matrices
- [project-configuration.md](project-configuration.md) — `acli.yaml` schema v3 and migration rules
- [cli-commands.md](cli-commands.md) — `acli setup` syntax, behavior, and exit codes
- [cli-automation.md](cli-automation.md) — JSON/non-interactive automation contract
- [generation-matrix.md](generation-matrix.md) — existing integration generation catalogue and real-build validation limits
- [docs/development/testing.md](../development/testing.md) — testing strategy and conventions
- [TASK.md](../../TASK.md) — Phase 8 tasks (`ACLI-045`–`ACLI-047`)
- [docs/roadmap.md](../roadmap.md) — Phase 8 outcome and exit criteria
