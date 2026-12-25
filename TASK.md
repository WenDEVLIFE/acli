# ACLI Task Tracker

This file is the **operational task tracker** for ACLI. It holds concrete, actionable tasks with IDs, checkboxes, dependencies, and evidence of completion.

- For strategic phases, outcomes, and exit criteria, see [docs/roadmap.md](docs/roadmap.md).
- For requirement statements (`FR-*`, `NFR-*`), see [docs/requirements.md](docs/requirements.md).
- For the verified project state, see [README.md](README.md).

**Rules for this tracker:**

- A task may be checked `[x]` **only when its acceptance criteria are met and evidence is recorded** (files, commands run, observed results). Partial work stays `[ ]` with a note in "In Progress".
- IDs are permanent and unique (`ACLI-001`, `ACLI-002`, ...). Do not renumber completed tasks.
- Completed tasks are preserved as history; do not delete them.
- Clikt and Mordant are approved by [ADR-001](docs/decisions/ADR-001-cli-technology.md) (ACLI-014, Accepted) and implemented in the build (`ACLI-003`). KotlinPoet `2.5.0` and Mustache compiler `0.9.14` are approved by [ADR-003](docs/decisions/ADR-003-code-generation.md) (Accepted 2026-12-23) but not yet added; add them through the Version Catalog when generation code needs them. kotlinx.serialization and a YAML library are not adopted (configuration parsing uses [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)).

## Project Status

| Field | Value |
| --- | --- |
| Project | ACLI — Android Command Line Interface |
| Repository | `acli` (`https://github.com/WenDEVLIFE/acli.git`) |
| Phase | Phases 1–6 complete (`ACLI-001`–`ACLI-037`); release engineering `ACLI-037` complete; `v1.0.1` published 2026-12-24 UTC (first release `v1.0.0` 2026-12-23 UTC); Phase 7 Safe Remediation and Guided Selection in progress (`ACLI-038`–`ACLI-042` complete; `ACLI-043`–`ACLI-044` planned) |
| Usable as a CLI? | Implemented for the planned scope — root `AcliCommand` (`--help`, `-h`, `--version`), read-only `inspect`, `validate`, `deps` (report + safe edits), `doctor`, `create` (with optional `--validate`), `init` (`acli.yaml` schema v2 generation), `migrate` (`acli.yaml` versioned migrations), `generate screen` (Compose/XML screens), and `generate integration` (room, datastore, retrofit, ktor, hilt, koin), with `--json` on all commands and normalized automation exit codes; reproducible `zip`/`tar` distributions with checksums and tag-driven release workflow; broader feature catalogue beyond TASK.md does not exist |
| Build | Gradle build, `test`, `run`, and `installDist` succeed via wrapper (`gradlew.bat build --console=plain`, 230 tests pass) |
| Tests | **230 tests**: `AcliHelpTest` (4), `ProjectInspectorTest` (12), `InspectCommandTest` (2), `ProjectGeneratorTest` (4), `CreateProjectServiceTest` (10), `CreateCommandTest` (9), `InitProjectServiceTest` (6), `InitCommandTest` (5), `WrapperBuildValidatorTest` (13), `AcliConfigLoaderTest` (10), `ConfigConsistencyCheckerTest` (3), `CompatibilityValidatorTest` (8), `ValidateProjectServiceTest` (4), `ValidateCommandTest` (5), `DependencyReportBuilderTest` (8), `DependenciesReportServiceTest` (2), `DepsCommandTest` (4), `ProjectFileEditorTest` (5), `ProjectFileWriterTest` (3), `DependencyEditServiceTest` (9), `DepsEditCommandTest` (6), `DoctorServiceTest` (5), `DoctorCommandTest` (12), `RemediationServiceTest` (5), `GenerationPlanBuilderTest` (5), `GenerationPlanApplierTest` (7), `IntegrationPlannerTest` (2), `ConfigMigrationEngineTest` (5), `MultiModuleDiagnosticsTest` (5), `AutomationContractTest` (6), `GenerateFeatureServiceTest` (9), `GenerateCommandTest` (6), `GenerateIntegrationServiceTest` (11), `GenerateIntegrationCommandTest` (5), `GenerationMatrixTest` (4), `MigrateProjectServiceTest` (6), `MigrateCommandTest` (5); deterministic, temp directories, no network |
| Project inspection | **Implemented**: read-only `acli inspect [path]` reports project/module/plugin/wrapper/catalog/language/UI/manifest/SDK facts, declared dependencies with resolved coordinates where statically known, and basic diagnostics (errors/warnings with evidence and remediation) |
| Language detection fix | **2026-12-24**: Kotlin/Java source detection scans both `src/main/kotlin` and `src/main/java` for `.kt`/`.java` files, so existing Android Studio projects with Kotlin under `src/main/java` work with `acli inspect`/`acli init`/`acli generate` without `--language` overrides; regression tests in `ProjectInspectorTest`, `InitProjectServiceTest`, and `GenerateFeatureServiceTest`; verified against `android/compose-samples` JetNews (`init` default exit `0`, `generate screen Home --dry-run` exit `0`) |
| Android SDK detection | **2026-12-24**: `--validate` preflight recognizes platform default SDK locations (`~/Library/Android/sdk` on macOS, `~/Android/Sdk` on Linux, `%LOCALAPPDATA%\Android\Sdk` on Windows) when `ANDROID_HOME`/`ANDROID_SDK_ROOT` and `local.properties` `sdk.dir` are unset, and exports the discovered directory as `ANDROID_HOME` to the wrapper process because AGP does not fall back to them; `WrapperBuildValidatorTest` (13); verified on macOS (JDK 21, no SDK env vars): `acli create ... --validate` -> `Build validation: PASSED` (exit `0`) |
| Remediation fixes | **2026-12-24**: fixed seven verified defects — POSIX permissions (new files use default creation permissions, existing permissions preserved across atomic replacement; `gradlew` stays executable), `--validate` Gradle output streamed to stderr so `--json` stdout stays a single JSON object, symlink escapes rejected in `create`/`deps`/`generate`/`migrate` path resolution (`ProjectPaths`), inserted text matches target file line endings, `validate` reports `minSdk > compileSdk` when `targetSdk` is absent, plain-string Version Catalog entries parsed into module/version (duplicate-module check works), package validation rejects reserved Java/Kotlin keywords; regression tests in `ProjectFileWriterTest` (3), `ProjectFileEditorTest` (5), `GenerationPlanBuilderTest` (5), `GenerationPlanApplierTest` (7), `WrapperBuildValidatorTest` (13), `CompatibilityValidatorTest` (8), `DependencyEditServiceTest` (9), `DependencyReportBuilderTest` (8), `CreateProjectServiceTest` (10); full suite 218 tests, 0 failures; verified on macOS (JDK 21): `acli create --validate --json` -> single JSON object on stdout, PASSED, exit `0` |
| macOS validation | **2026-12-24**: macOS 27.2.1 arm64/JDK 21/default Android SDK (`~/Library/Android/sdk`, no `ANDROID_HOME`): full generation matrix re-validated — 3 screen combinations (`Home` Compose, `Settings` XML, `Profile` Java XML) and 12 integration combinations (room/datastore/retrofit/ktor/hilt/koin × Compose/XML) `Build validation: PASSED` via `acli generate ... --validate`; combined all-six Compose and XML projects `BUILD SUCCESSFUL` with `doctor` `0` findings; Java integration attempts rejected (exit `2`); API 35 `Pixel_Tablet` arm64 emulator smoke: Kotlin+Compose APK installed, `MainActivity` cold-launched (`topResumedActivity`, `0` FATAL), Kotlin+XML APK installed (`SettingsActivity` non-exported by design); docs updated in [generation-matrix.md](docs/specifications/generation-matrix.md), README, cli-commands.md |
| Terminal UI | **Implemented**: shared Mordant-based `TerminalUi` theme (branded headers, bold key/value labels, colored severity/status badges, section rules, success/warning/error roles) applied to human output; non-TTY output remains plain without ANSI and `--json` output is unchanged |
| Project creation | **Implemented**: `acli create` generates deterministic Android projects (Kotlin+Compose, Kotlin+XML, Java+XML) with conflict-safe writes, dry-run, and optional `--validate` through the generated project's own Gradle wrapper with honest PASSED/FAILED/NOT RUN reporting; `acli init [path]` derives `acli.yaml` from inspection facts with overrides and refuses existing config unless `--force` |
| Configuration (`acli.yaml`) | **Implemented (`ACLI-024`, `ACLI-034`)**: strict dependency-free subset parser + schema versions 1 and 2 validation (v2 requires `project.namespace`) with field-path errors, missing/invalid distinction, and read-only consistency comparison against detected facts ([ADR-004](docs/decisions/ADR-004-configuration-parsing.md)); used read-only by `acli validate`/`acli doctor`; `acli init` writes schema v2 |
| Configuration migrations (`acli migrate`) | **Implemented (`ACLI-034`)**: versioned, previewable `acli.yaml` migrations (`acli migrate [path] [--dry-run] [--list]`); catalogue `config-v1-to-v2-namespace` (v1 -> v2 adds `project.namespace`); applies through the change-plan boundary with pre-migration backup (`acli.yaml.v<from>.bak`), conflict refusal, post-apply validation, and rollback; newer/unknown versions refused without changes; already-current files idempotent |
| Compatibility validation | **Implemented (`ACLI-025`)**: `acli validate [path]` evaluates declarative rule set `acli-compatibility-rules/1` (AGP/Gradle/JDK/Kotlin/SDK ordering) with evidence/remediation, unknown/uncovered INFO findings, `acli.yaml` `config-invalid`/`config-mismatch` findings, and blocking exit code `3` ([compatibility-rules.md](docs/specifications/compatibility-rules.md)) |
| Dependency management (`acli deps`) | **Implemented**: read-only report (`ACLI-026`) lists Version Catalog entries and per-module dependencies with resolved coordinates where statically known; findings for `duplicate-dependency`, `conflicting-dependency-version`, `missing-catalog-alias`, `missing-version-catalog`, `unresolved-dependency`, `duplicate-catalog-entry`, `invalid-catalog-entry` with evidence/remediation. Safe `add`/`remove`/`update` literal edits and `catalog add/update/remove` Version Catalog edits (`ACLI-027`) with plan/`--dry-run` preview, conflict/duplicate refusal, atomic replacement, optional wrapper validation, and rollback on failed validation |
| Project diagnostics (`acli doctor`) | **Implemented (`ACLI-028`)**: read-only consolidated diagnostics merging inspection diagnostics, `acli.yaml` config-invalid/mismatch findings, compatibility rules, and dependency findings into severity-prioritized output with evidence/remediation; exit `3` for blocking findings, `1` for missing/non-Android targets |
| Multi-module diagnostics (`ACLI-035`) | **Implemented**: read-only cross-module checks (`duplicate-module-namespace` ERROR, `missing-module-namespace` WARNING, `cross-module-compile-sdk-mismatch`/`target-sdk` WARNING, `cross-module-min-sdk-difference` INFO, `cross-module-jdk-version-mismatch` WARNING, `cross-module-plugin-version-mismatch` ERROR, `conflicting-module-dependency-version` WARNING) surfaced by `inspect`/`doctor`/`deps`; per-module validation `sdk-level-order`; unknown facts skipped for partial fixtures; deterministic ordering; source-scan short-circuit; performance budget and representative tree recorded in [multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md) |
| Automation contract (`--json`, exit codes) | **Implemented (`ACLI-036`)**: non-interactive commands (no prompts/stdin), `--json` compact deterministic JSON (schema version 1) on stdout for every command/subcommand, human output unchanged without the flag; Clikt parse/usage errors normalized to exit code `2`; unexpected exceptions exit `4` with concise stderr; errors on stderr with stream separation; CI automation smoke step; contract in [cli-automation.md](docs/specifications/cli-automation.md) |
| Release engineering (`ACLI-037`) | **Implemented**: Apache-2.0 `LICENSE`/`NOTICE` included in distributions; SemVer + immutable `v*` tag governance with validated `-PreleaseVersion`; reproducible `zip`/`tar` archives (`preserveFileTimestamps=false`, `reproducibleFileOrder=true`) and `SHA256SUMS` via `releaseArtifacts`; `.github/workflows/release.yml` builds/tests/verifies/publishes GitHub releases with least privilege; Linux CI release smoke; local Windows checksum/launcher verification; rollback/security guidance in [docs/development/release.md](docs/development/release.md) and [docs/decisions/ADR-005-release-licensing.md](docs/decisions/ADR-005-release-licensing.md) |
| Code generation dependencies | **Approved, not yet added (`ACLI-029`)**: [ADR-003](docs/decisions/ADR-003-code-generation.md) Accepted 2026-12-23 for KotlinPoet `2.5.0` (`com.squareup:kotlinpoet:2.5.0`) and Mustache compiler `0.9.14` (`com.github.spullara.mustache.java:compiler:0.9.14`), both Apache-2.0; configuration parsing remains dependency-free per ADR-004 |
| Generation change-plan boundary | **Implemented (`ACLI-030`)**: `GenerationChangePlan` (create/update/delete + preview), `GenerationPlanBuilder` (anchor-based text edits, conflict refusal for existing/missing/ambiguous/unreadable targets), `GenerationPlanApplier` (preflight checks, atomic writes, rollback/restore) |
| Feature generation (`acli generate screen`) | **Implemented (`ACLI-031`)**: generates Kotlin Compose screens or Kotlin/Java XML layout + Activity + manifest registration adapting to detected language/UI/package; `--dry-run`, conflict refusal, optional wrapper validation with rollback; Java+Compose rejected |
| Integration generation (`acli generate integration`) | **Implemented (`ACLI-032`)**: Room, DataStore, Retrofit, Ktor, Hilt, Koin; deterministic Version Catalog + app module build + source changes, Hilt manifest Application registration, Koin Compose dependency; Kotlin-only (Java rejected); conflict refusal for existing entries/build references/manifest Application; shared KSP reuse; `--dry-run`, optional wrapper validation/rollback; real-build validated for all six integrations |
| Generated project template | Kotlin baseline `2.4.10` (lowered from `2.5.0` in `ACLI-032` so Hilt `2.61` can read generated Kotlin metadata; KSP `2.3.16`, Room `2.8.5`, Hilt `2.61`, Ktor `3.5.4` validated together) |
| Generation validation matrix | **Implemented (`ACLI-033`)**: `GenerationMatrixTest` covers deterministic screens/integrations/combined projects, duplicates, unsupported combinations, and clean generated projects; real-build matrix (3 screen + 12 integration combinations) recorded in [generation-matrix.md](docs/specifications/generation-matrix.md) with limitations/not-validated notes |
| CLI technology | Accepted & Implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md)): Clikt `5.2.1` + Mordant `3.1.1` (resolved `kotlin-stdlib` `2.4.21`) |
| Project coordinates | Renamed from `org.example` to `wendev.acli` (2026-12-24): `group = "wendev.acli"`, root package `wendev.acli` under `src/main/kotlin/wendev/acli/`, `mainClass = "wendev.acli.MainKt"`, tests under `src/test/kotlin/wendev/acli/` |
| CLI runtime | Bootstrapped (`ACLI-003`): Gradle `application` plugin, `wendev.acli.MainKt`, root `AcliCommand` with Clikt and Mordant `Terminal` |
| Version Catalog | **Implemented** (`ACLI-010`): `gradle/libs.versions.toml` centralizes Kotlin `2.4.10`, Clikt `5.2.1`, Mordant `3.1.1`, and `kotlin-test` |
| CI | **Implemented** (`ACLI-011`, `ACLI-036`, `ACLI-037`): `.github/workflows/ci.yml` builds, tests, runs CLI automation smoke, and runs a Linux release-artifact smoke (checksums, zip extraction, POSIX launcher, LICENSE/NOTICE); `.github/workflows/release.yml` publishes tag-driven releases; first green CI run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 |
| License | **Apache License 2.0** — `LICENSE` and `NOTICE` added, included in distribution archives (`ACLI-037`) |
| Published release | **v1.0.1** — https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.1 (published 2026-12-24T15:35:59Z; assets `acli-1.0.1.zip`, `acli-1.0.1.tar`, `SHA256SUMS`; tag commit `2957dd5`; workflow run `51615969877`; downloaded assets verified on macOS). First release **v1.0.0** — https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0 (published 2026-12-23T16:23:13Z; tag commit `1439265`; workflow run `51380523762`) |
| Documentation baseline | Established (this documentation set) |

## Current Development Phase

**Phase 6 — Advanced Engineering complete. Phases 1–6 are complete (`ACLI-001`–`ACLI-037`). v1.0.1 is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.1 (2026-12-24 UTC; first release v1.0.0, 2026-12-23 UTC).**

**Phase 7 — Safe Remediation and Guided Selection is in progress (`ACLI-038`–`ACLI-042` complete; `ACLI-043`–`ACLI-044` planned/not started).** Plan finalized 2026-12-25; macOS validation completed 2026-12-24 (see the macOS validation status row). Safe remediation (`ACLI-038`–`ACLI-041`) and the guided selection/reconfiguration catalogue/UX contract (`ACLI-042`) are complete. Guided selection/reconfiguration implementation and verification remain (`ACLI-043`–`ACLI-044`): users select database, networking, DI, and state management in one guided `acli setup` flow instead of running per-option commands manually, and can re-run the CLI later to change the project structure safely. The guided entry point defaults to the current working directory: if it is an existing Android project it opens setup/reconfiguration; otherwise it offers to create a new project and run setup. Finalized decisions and the contract are recorded in the Phase 7 section below and `docs/specifications/guided-setup.md`.

Phase 6 progress:

- `core/domain/AcliConfiguration.kt` + `AcliConfigLoader.kt` + `InitProjectService.kt` + `ConfigConsistencyChecker.kt` + `GenerateFeatureService.kt`: schema version 2 adds required `project.namespace` (taken from detected module namespace, falling back to package); loader accepts versions 1 and 2 (v1 files remain readable; v2 requires namespace; newer versions rejected); consistency checks compare `project.namespace` for v2 and fall back to `project.package` for v1; `acli init` writes schema v2; generation uses configuration namespace as a fallback for `R` imports.
- `core/domain/ConfigMigration.kt` + `engines/migration/ConfigMigrationEngine.kt`: versioned migration contract (`ConfigMigrationStep`), contiguous `MigrationCatalog` (built-in step `config-v1-to-v2-namespace`), schema validator adapter, and `ConfigMigrationEngine` that plans migrations from the declared version to latest, refuses newer/unknown versions, validates source and migrated output, and returns an idempotent no-op plan for current files.
- `core/application/MigrateProjectService.kt` + `cli/MigrateCommand.kt` + `Main.kt`: `acli migrate [path] [--dry-run] [--list]` lists/previews/applies migrations through `GenerationPlanBuilder`/`GenerationPlanApplier` (backup create + config update), creates `acli.yaml.v<from>.bak` atomically, validates the written file after apply (`ConfigFilePostApplyValidator`), restores the original and removes the backup on validation failure, and refuses conflicts/missing files/newer versions with clear exit-1 errors; CLI/ANSI-independent; no new dependencies.
- Tests: `ConfigMigrationEngineTest` (5: real v1->v2 with comments, version refusals/source validation, multi-step injected chain, invalid output/catalog misconfiguration, version reader), `MigrateProjectServiceTest` (6: dry-run/apply/backup/validation/idempotent rerun, init v2 no-op, conflicts/missing/newer/invalid untouched, synthetic multi-step chain, invalid migrated output blocked before write, post-apply validation rollback), `MigrateCommandTest` (5: list, dry-run/apply/rerun, conflict/unsupported/invalid exit codes, rollback output, help), plus `AcliConfigLoaderTest` schema v1/v2 coverage and init/consistency test updates. Full suite: 182 tests.
- End-to-end CLI sanity on temporary projects (installed distribution): `migrate --list`, `migrate --dry-run`, `migrate` (backup + migrated v2), `acli validate`/`acli doctor` clean after migration, idempotent rerun, and `acli init` -> schema v2 already-current.
- `engines/project/MultiModuleDiagnostics.kt` + `ProjectInspector.kt` + `DependencyReportBuilder.kt` + `InspectionFacts.kt`: cross-module diagnostics for multi-module projects (duplicate/missing namespaces, compileSdk/targetSdk/minSdk differences, JDK target differences, shared non-AGP/Kotlin plugin version mismatches, cross-module dependency version conflicts), `ModuleSnapshot.pluginVersions`, deterministic ordering, unknown facts skipped for partial fixtures, and source-language scanning short-circuited on first match; exposed through `inspect`, `doctor`, and `deps` (per-module validation `sdk-level-order` already module-scoped).
- Tests: `MultiModuleDiagnosticsTest` (5: consistent clean project, inconsistent project with all cross-module findings + doctor/deps integration, partial fixture without false positives, per-module validation SDK ordering, large 40-module read-only/deterministic/no-execution/performance test), `DependencyReportBuilderTest` +2 (cross-module conflict + matching versions). Full suite: 189 tests.
- Performance record: 40 modules / 400 source files inspected in ~52 ms locally (Windows, JDK 21); test asserts under 15 s budget.
- `cli/JsonOutput.kt` + `cli/AutomationJson.kt`: dependency-free deterministic compact JSON writer and shared encoders for facts, findings, diagnostics, catalogs, build validation, dependency/edit/generate/migrate results; schema version `1`.
- `inspect`, `validate`, `deps` (report + add/remove/update/catalog add/update/remove), `doctor`, `create`, `init`, `generate screen/integration`, and `migrate` (including `--list`): explicit `--json` flag emits one compact deterministic JSON document on stdout; human output remains unchanged without it; errors stay on stderr; findings/exit-3 commands print JSON then exit `3`.
- `Main.kt`: custom CLI boundary using Clikt `parse` + `echoFormattedHelp`; Clikt usage/parse errors normalized to exit code `2`; unexpected `Exception` exits `4` with concise stderr (no stack trace); generate/catalog parent commands now exit `2` when invoked without a required subcommand.
- Tests: `AutomationContractTest` (5: inspect JSON determinism/validity/missing-target stream separation; validate/doctor JSON summaries + exit 3 with stdout JSON/stderr summary; deps report + edit JSON + duplicate error stream separation; create/init/generate/migrate JSON flows and non-interactive refusals; `--json` help coverage + usage-error exit-code mapping + no ANSI styling). Full suite: 194 tests.
- CI: `.github/workflows/ci.yml` adds a CLI automation smoke step (`installDist`, `--version`/`--help`, `create --json`, `init --json`, `inspect --json`, `deps --json`, `validate --json`, `doctor --json`, `migrate --list --json`, usage exit-code `2` check) requiring no Android SDK/network.
- Installed-distribution verification: `create`/`init`/`inspect`/`deps`/`validate`/`doctor`/`generate`/`migrate --list` JSON parsed successfully with PowerShell `ConvertFrom-Json`; usage errors reported exit code `2` with empty stdout; broken-wrapper `validate --json` exited `3` with valid JSON findings on stdout and concise `Validation failed...` on stderr.
- `LICENSE` + `NOTICE`: Apache License 2.0 (`Copyright 2026 WenDEVLIFE`); README/AGENTS/CONTRIBUTING/ADR-005 reflect the license and contribution terms; `LICENSE`/`NOTICE` are packaged in every distribution.
- `build.gradle.kts`: default version `1.0-SNAPSHOT`; validated `-PreleaseVersion=<semver>` sets project/archive/`acli.properties` version; `AbstractArchiveTask` configured with `preserveFileTimestamps=false` and `reproducibleFileOrder=true`; application distributions include `LICENSE` and `NOTICE`; `releaseChecksums` writes `SHA256SUMS` for the current version's `.tar`/`.zip`; `releaseArtifacts` builds `distZip`, `distTar`, and checksums.
- `.github/workflows/release.yml`: tag-triggered (`v*`) release job validates semver tag, runs `clean build releaseArtifacts -PreleaseVersion=...`, verifies checksums/zip/POSIX launcher/LICENSE/NOTICE, refuses existing releases, and publishes `.zip`, `.tar`, `SHA256SUMS` via `gh release create` with `GITHUB_TOKEN` and least-privilege `contents: write`; `.github/workflows/ci.yml` adds a Linux release-artifact smoke on every push.
- Verification (2026-12-24, Windows, JDK 21, Gradle wrapper `9.3.0`): two clean `releaseArtifacts -PreleaseVersion=1.0.0` builds produced identical `SHA256SUMS` (`acli-1.0.0.tar` `2ed0992d...fac6`, `acli-1.0.0.zip` `9a0489d4...0378`); checksums matched `Get-FileHash`; extracted zip contained `bin/acli`, `bin/acli.bat`, `lib/*.jar`, `LICENSE`, `NOTICE`; `bin\acli.bat --version` printed `acli version 1.0.0` (exit `0`); invalid `-PreleaseVersion=not-semver` failed with a clear semantic-version error.
- Documentation: added `docs/decisions/ADR-005-release-licensing.md` and `docs/development/release.md` (local build/verification, reproducibility check, tag/publish procedure, rollback, security, licensing); updated `README.md` (status, distribution/installation, license section, limitations, docs table), `CONTRIBUTING.md` (current status, license/release contribution rules), `docs/roadmap.md` (Phase 6 complete), `docs/development/build-system.md`, `docs/development/setup.md`, `docs/development/testing.md`, `docs/project.md`, `docs/requirements.md`, `docs/architecture.md`, `docs/specifications/android-support.md`, `AGENTS.md`, `TASK.md`.
- Published release: initial `v1.0.0` tag workflow run `51379797320` failed **before publication** because `AcliHelpTest` hardcoded `1.0-SNAPSHOT` while release builds embed `1.0.0`; fixed the test to assert embedded `AcliVersion.current`, committed `1439265`, deleted/recreated the unreleased `v1.0.0` tag on that commit, and release workflow run `51380523762` succeeded. GitHub release **v1.0.0** published 2026-12-23T16:23:13Z at https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0 with `acli-1.0.0.zip`, `acli-1.0.0.tar`, and `SHA256SUMS`; downloaded assets verified against published SHA256SUMS (`acli-1.0.0.tar` `77cb4219991479eb85c16424f808d47bdc0657f188ad055a3d452d49a591f1cb`, `acli-1.0.0.zip` `a562a987f3bb3d99ec8e582b5f4d615222f03ceb881a2d67e8b3540517da2c9b`); extracted Windows launcher printed `acli version 1.0.0`.
- Remaining Phase 6 tasks: none. All Phases 1–6 tasks (`ACLI-001`–`ACLI-037`) are complete, and `v1.0.0`/`v1.0.1` are published; future releases use new `v<semantic-version>` tags.

Phase 5 progress (complete):

- [ADR-003](docs/decisions/ADR-003-code-generation.md) accepted (2026-12-23) for KotlinPoet `2.5.0` (`com.squareup:kotlinpoet:2.5.0`) and Mustache compiler `0.9.14` (`com.github.spullara.mustache.java:compiler:0.9.14`), both Apache-2.0, verified on Maven Central; configuration input parsing remains dependency-free per [ADR-004](docs/decisions/ADR-004-configuration-parsing.md). No build/source changes were made.
- `core/domain/GenerationChanges.kt` + `engines/generator/GenerationPlanBuilder.kt` + `core/common/GenerationPlanApplier.kt`: deterministic generation change plans (create/update/delete + preview), anchor-based text edit operations with conflict refusal (existing targets, missing files, missing/ambiguous anchors, unreadable UTF-8, path escapes, duplicate paths), and safe apply/restore with preflight checks, atomic writes, and rollback on failure.
- `core/application/GenerateFeatureService.kt` + `cli/GenerateCommand.kt`: `acli generate screen <Name> [--path] [--package] [--dry-run] [--validate]` generates Kotlin Compose screens or Kotlin/Java XML layout + Activity + manifest registration, adapting to detected language/UI/package (with `acli.yaml` fallback); rejects Java+Compose, invalid names/packages, non-Android targets, existing files, missing manifest, and invalid `acli.yaml`; optional wrapper validation with rollback on failure.
- Real-build verification of generated features: Compose screen (`Home`) in a Kotlin+Compose project, XML screen (`Settings`) in a Kotlin+XML project, and XML screen (`Profile`) in a Java+XML project each succeeded with `gradlew.bat assembleDebug testDebugUnitTest --console=plain` (JDK 21, `ANDROID_HOME=E:\Android`).
- `engines/generator/IntegrationPlanner.kt` + `IntegrationSources.kt` + `GenerateFeatureService.generateIntegration` + `cli/GenerateCommand.kt`: `acli generate integration <room|datastore|retrofit|ktor|hilt|koin> [--path] [--package] [--dry-run] [--validate]` adds Version Catalog entries (inline versions), app module plugins/dependencies, deterministic Kotlin sources, and Hilt manifest `android:name` registration; conflict checks for duplicate/conflicting catalog entries, plugin alias/id conflicts, existing build references, existing manifest Application class, missing files/anchors; shared KSP reuse across Room/Hilt; Java projects and invalid names/packages rejected; optional wrapper validation rollback.
- Generated project template Kotlin baseline lowered from `2.5.0` to `2.4.10` so generated projects are compatible with Hilt `2.61` (Kotlin metadata <= 2.4.0); re-validated `acli create --validate`, `generate screen Home`, and all integration builds.
- Real-build verification of integrations (JDK 21, `ANDROID_HOME=E:\Android`): Room (`--validate` PASSED), DataStore, Retrofit, Ktor, Hilt, Koin Compose, and Koin Kotlin XML projects each built with `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`; a combined project with all six integrations also built successfully.
- Generation validation matrix and catalogue (`ACLI-033`): `GenerationMatrixTest` (4) covers deterministic screen/integration/combined output across supported combinations, duplicate/unsupported/failure cases, and clean generated projects; real-build matrix verified 3 screen combinations and 12 integration combinations (6 integrations × Kotlin Compose/XML) on Windows/JDK 21/Android SDK; documented in [docs/specifications/generation-matrix.md](docs/specifications/generation-matrix.md) with explicit not-validated notes (macOS/Linux, Groovy DSL, multi-module generation, device/runtime tests).
- Tests: 165 total (`IntegrationPlannerTest` 2, `GenerateIntegrationServiceTest` 11, `GenerateIntegrationCommandTest` 5, `GenerationMatrixTest` 4 added).
- Phase 5 is complete. Phase 6 is complete: `ACLI-034`, `ACLI-035`, `ACLI-036`, and `ACLI-037` complete.

Phase 4 progress (`src/main/kotlin/wendev/acli/`):

- `core/domain/AcliConfiguration.kt`: typed schema-v1 configuration models (`AcliConfiguration`, `AcliProjectConfig`, `AcliBuildConfig`, `AcliAndroidConfig`, `AcliTemplatesConfig`, `AcliGenerationConfig`).
- `core/configuration/AcliConfigLoader.kt`: read-only strict YAML-subset parser + schema validator returning `Valid`/`Invalid` (field-path errors) / `Missing`; rejects malformed syntax, duplicate keys, unknown fields, unsupported versions, invalid enums/identifiers/versions/API levels, tabs/lists/inline collections; documented in [ADR-004](docs/decisions/ADR-004-configuration-parsing.md).
- `core/configuration/ConfigConsistencyChecker.kt`: compares configured values with detected project facts (name, package, applicationId, language, UI, build versions, SDK levels) and reports mismatches without rewriting either side; unknown detected facts are ignored.
- `core/domain/ValidationFinding.kt` + `engines/compatibility/CompatibilityRules.kt` + `CompatibilityValidator.kt`: declarative versioned rule set `acli-compatibility-rules/1` (AGP 9.5→Gradle 9.6, AGP 9.3–9.4→Gradle 9.5, AGP 9.0→Gradle 9.1, AGP 9→JDK 17, AGP 9+Kotlin→KGP 2.2.10, SDK level ordering), informational unknown/uncovered findings, config value fallback; `ProjectInspector` now detects JDK target version.
- `core/application/ValidateProjectService.kt` + `cli/ValidateCommand.kt`: `acli validate [path]` combines inspector facts, `acli.yaml` config-invalid/mismatch findings, and compatibility findings with evidence/remediation; exits `0`/`3`/`1`.
- `core/domain/DependencyReport.kt` + `engines/dependency/DependencyReportBuilder.kt` + `core/application/DependenciesReportService.kt` + `cli/DepsCommand.kt`: read-only `acli deps [path]` report for Version Catalog entries and per-module declared dependencies with findings for duplicates, conflicting versions, missing catalog aliases/catalog, unresolved/dynamic notations, duplicate/invalid catalog entries; `GradleFileParser` no longer deduplicates scanned dependency calls so duplicate declarations are visible.
- `core/domain/DependencyChanges.kt` + `core/common/ProjectFileEditor.kt` + `engines/dependency/DependencyEditPlanner.kt` + `core/application/DependencyEditService.kt` + `cli/DepsEditCommands.kt`: safe dependency edits (`acli deps add/remove/update`, `acli deps catalog add/update/remove`) with deterministic edit plans, `--dry-run` preview, conflict/duplicate/malformed-syntax refusal, atomic file replacement, conflict check against original content, optional wrapper validation via `BuildValidator`, and rollback when validation fails.
- `core/application/DoctorService.kt` + `cli/DoctorCommand.kt`: `acli doctor [path]` combines inspection diagnostics (mapped to findings), validation findings (`config-invalid`, `config-mismatch`, compatibility rules), and dependency findings with severity prioritization, evidence/remediation, and exit codes `0`/`3`/`1`; validates the target is a recognized Android project; read-only and does not probe local JDK/SDK installs.
- Tests: 120 total (`DoctorServiceTest` 5, `DoctorCommandTest` 6 added).

All Phase 4 exit criteria in [docs/roadmap.md](docs/roadmap.md) are met. Phase 5 (`ACLI-029`–`ACLI-033`) and Phase 6 (`ACLI-034`–`ACLI-037`) are complete; all planned TASK.md phases are complete.

Phase 1 foundation (complete): Kotlin/JVM Gradle scaffold with Version Catalog, Gradle Wrapper `9.3.0`, JVM toolchain 21, Gradle `application` plugin, Clikt `5.2.1` + Mordant `3.1.1`, root `AcliCommand` (`--help`, `-h`, `--version`), engineering documentation baseline, logging/exit-code conventions, detection catalogue, and CI.

Phase 2 inspection (complete): read-only `acli inspect [path]` with facts, declared dependencies, and diagnostics, plus automated fixture tests.

Phase 3 creation progress (`src/main/kotlin/wendev/acli/`):

- `core/domain/ProjectCreation.kt`: `ProjectLanguage`, `UiToolkit`, `ProjectSpec`, `PlannedFile`, `ChangePlan`.
- `core/common/ProjectFileWriter.kt`: conflict-checked, temp-file/atomic-move safe writer; refuses existing paths and marks `gradlew` executable on POSIX.
- `engines/generator/ProjectGenerator.kt`: deterministic templates for Kotlin+Compose, Kotlin+XML, and Java+XML with Gradle Kotlin DSL, Version Catalog, wrapper resources, manifest/resources/source/unit test; Java+Compose is explicitly unsupported.
- `core/application/CreateProjectService.kt`: input validation, compatibility check, target conflict detection, dry-run, and delegation to the generator/writer.
- `cli/CreateCommand.kt`: `acli create <directory> --name <name> --package <pkg> [--application-id <id>] --language <kotlin|java> --ui <compose|xml> [--dry-run]`; invalid input exits `2`, target conflict exits `1`.
- `cli/InitCommand.kt` + `core/application/InitProjectService.kt`: `acli init [path]` derives `acli.yaml` (schema version 1) from detected project name/package/applicationId/language/UI/build/Android SDK facts, supports overrides (`--name`, `--package`, `--application-id`, `--language`, `--ui`), refuses an existing `acli.yaml` unless `--force`, rejects non-Android targets, and never modifies other project files.
- Optional post-create validation: `core/common/BuildValidator.kt` contract, `engines/generator/WrapperBuildValidator.kt` (runs the generated project's own wrapper with `assembleDebug testDebugUnitTest --console=plain`, 600s timeout, Android SDK prerequisite check, PASSED/FAILED/NOT_RUN outcomes), `CreateProjectService` validation hook (`validate` flag, dry-run skips validation), and `acli create --validate` reporting.
- `core/application/ProjectValidation.kt`: shared project-name/package/applicationId validation; `ProjectInspector` now detects `rootProject.name`; `ProjectFileWriter` supports validated single-file writes with explicit overwrite.
- Tests: 53 total (`WrapperBuildValidatorTest` 3 added; create service/command validation tests added).
- Real-build verification: generated Kotlin+Compose, Kotlin+XML, and Java+XML projects each succeeded with `gradlew.bat assembleDebug testDebugUnitTest --console=plain` (Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.5.0`, compileSdk `36`, JDK 21, Android SDK `E:\Android`). End-to-end `acli create ... --validate` through the installed distribution reported `Build validation: PASSED` (exit `0`).

What was not present at that point: the `generate` command (added in Phase 5), broader CLI use of `acli.yaml`, architecture Gradle modules, and a license (still absent).

All Phase 4 exit criteria in [docs/roadmap.md](docs/roadmap.md) are met. Phase 5 (`ACLI-029`–`ACLI-033`) and Phase 6 (`ACLI-034`–`ACLI-037`) are complete; all planned TASK.md phases are complete.

## Phase 4 — Engineering Features Tasks

All Phase 4 tasks (`ACLI-024`–`ACLI-028`) are complete; see Completed Tasks.

## Phase 5 — Code Generation Tasks

- [x] **ACLI-032 — Add integration templates (Room, DataStore, Retrofit, Ktor, Hilt, Koin)**
  - **Goal:** Generate Android library integration scaffolding with dependency and configuration planning.
  - **Depends on:** ACLI-031, ACLI-025 (compatibility), ACLI-027 (dependency/catalog changes).
  - **Scope hints:** Each integration declares its required dependencies/Version Catalog entries, source/resources, and compatibility constraints; project-level and module-level wiring must respect existing project conventions; generated code validated with real builds/tests where feasible.
  - **Acceptance criteria:**
    - Supported integrations generate deterministic, conflict-aware changes for applicable language/UI combinations and add required dependency/catalog entries through the safe plan.
    - Integrations that are already present or conflict are reported safely; unsupported combinations fail clearly.
    - Automated tests cover each integration's happy path, duplicate/conflict handling, and dependency planning; real-build validation results are documented and reported honestly.
  - **Evidence:**
    - `engines/generator/GenerationPlanBuilder.kt`: allows multiple text-edit operations on the same existing file to be composed sequentially into one update (needed for Version Catalog + build-file edits); create/delete combined with other operations still conflict.
    - `engines/generator/IntegrationPlanner.kt`: `Integration` enum (`room`, `datastore`, `retrofit`, `ktor`, `hilt`, `koin`), deterministic specs for catalog libraries/plugins (inline versions), dependency lines, Kotlin sources, and Hilt Application/manifest registration. Conflict detection: duplicate/conflicting Version Catalog alias or coordinate, plugin alias/id mismatch, existing build-file library reference, existing manifest application class, missing files/sections/anchors. Shared KSP plugin (`com.google.devtools.ksp` `2.3.16`) is reused when already declared (for example Room then Hilt). Versions: Room `2.8.5`, DataStore `1.3.0`, Retrofit `3.0.0`, Ktor `3.5.4` (latest compatible with compileSdk `36`; Ktor 3.6.x pulls OkHttp 5.5.x requiring compileSdk 37), Hilt `2.61`, Koin `4.2.2`.
    - `engines/generator/IntegrationSources.kt`: deterministic Kotlin templates `AppDatabase.kt` (`@Entity`/`@Dao`/`@Database`), `UserPreferences.kt` (DataStore preferences delegate), `ApiClient.kt` (Retrofit + Gson converter), `HttpClientFactory.kt` (Ktor OkHttp + ContentNegotiation JSON), `AppApplication.kt` (`@HiltAndroidApp`), `AppModule.kt` (Koin module); Koin adds `koin-androidx-compose` for Compose projects.
    - `core/application/GenerateFeatureService.kt`: shared `executePlan` tail and new `generateIntegration(target, integration, packageOverride, dryRun, validate)`; requires recognized Android project, valid/absent `acli.yaml`, Kotlin project (Java rejected with `InvalidGenerationInputException`), resolves package/UI/language like `screen`, plans via `IntegrationPlanner`, applies through `GenerationPlanBuilder` + `GenerationPlanApplier`; supports `--dry-run` and optional `BuildValidator` with rollback.
    - `cli/GenerateCommand.kt`: registered `IntegrationCommand` (`acli generate integration <name> [--path] [--package] [--dry-run] [--validate]`) with shared error/exit-code mapping and result rendering; `generate` without subcommand reports `screen or integration` (exit `2`).
    - Template baseline: `TemplateVersions.KOTLIN` lowered `2.5.0` -> `2.4.10` because Hilt `2.61` fails on Kotlin `2.5.0` metadata ("Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0"); `CreateProjectServiceTest` updated accordingly.
    - Tests: `IntegrationPlannerTest` (2: catalog/app build file requirements, anchors/application element), `GenerateIntegrationServiceTest` (11: Room determinism/catalog/ksp/source, DataStore, Retrofit, Ktor, Hilt plugin+manifest, Koin Compose/XML, KSP sharing + duplicates, catalog/build/manifest/missing-file conflicts, Java/invalid names/packages/targets/invalid config, package override, dry-run + validation rollback), `GenerateIntegrationCommandTest` (5: Room CLI, dry-run, conflict/usage exits, validation rollback reporting, help). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 161 tests, 0 failures.
    - Real-build verification (JDK 21, `ANDROID_HOME=E:\Android`, fresh `acli create` projects): Room (Compose) with `acli generate integration room --validate` -> `Build validation: PASSED`; DataStore, Retrofit, Ktor, Hilt, Koin (Compose), and Koin (Kotlin XML) projects each `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`; combined project with all six integrations -> `BUILD SUCCESSFUL`; `acli create --validate` and `generate screen Home` re-validated on the Kotlin `2.4.10` template.
  - **Note:** Integration templates use deterministic Kotlin string builders; KotlinPoet/Mustache remain approved by ADR-003 and are not yet added. Java projects are rejected for integrations (Kotlin-only catalogue). Hilt requires generated projects with Kotlin metadata <= 2.4.0; the template baseline is pinned to `2.4.10`.

- [x] **ACLI-033 — Generated-project validation matrix and documentation**
  - **Goal:** Prove generation quality across supported combinations and document the supported catalogue.
  - **Depends on:** ACLI-031, ACLI-032.
  - **Scope hints:** Build a fixture/matrix of generated outputs (language × UI × integration) and run available real Android build/test validation; document environment-dependent checks and unsupported areas.
  - **Acceptance criteria:**
    - Automated tests cover deterministic output and the full supported generation matrix, including failure/conflict cases.
    - Real-build validation results are recorded per combination where the environment supports them (Android SDK/JDK/network), with explicit "not validated" notes otherwise.
    - Documentation (cli-commands, android-support, README) reflects the implemented generation catalogue and limitations.
  - **Evidence:**
    - `src/test/kotlin/wendev/acli/core/application/GenerationMatrixTest.kt` (4 tests): (1) screen matrix for Kotlin+Compose, Kotlin+XML, Java+XML — dry-run writes nothing, deterministic preview/content across two fresh projects, clean generated project (inspector + `DependencyReportBuilder` no findings + `ValidateProjectService` no `ERROR`), duplicate refusal; (2) integration matrix for all 6 integrations × {Kotlin+Compose, Kotlin+XML} — dry-run writes nothing, deterministic preview/content, Koin Compose vs XML dependency difference, Hilt manifest registration, clean generated project, duplicate refusal; (3) combined all-six integration project per UI — deterministic output across two fresh projects, single `ksp` entry/alias (shared Room/Hilt), Hilt plugin/manifest, duplicates refused; (4) unsupported/failure matrix — all integrations rejected on Java XML and Java+Compose fixtures, Java+Compose screen rejected, Java XML screen still works, invalid integration/screen names, non-Android targets, missing targets.
    - Full suite on 2026-12-23: `gradlew.bat test --rerun-tasks --console=plain` -> 165 tests, 0 failures; `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; documentation link check -> `LINKS_OK`.
    - Real-build matrix (JDK 21 `%USERPROFILE%\.jdks\temurin-21`, `ANDROID_HOME=E:\Android`, Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.4.10`, compileSdk/targetSdk `36`, Windows, 2026-12-23; fresh `acli create` projects then `acli generate ...` then `gradlew.bat assembleDebug testDebugUnitTest --console=plain`): screens — Kotlin Compose `Home` (1 change), Kotlin XML `Settings` (3), Java XML `Profile` (3) -> all `BUILD SUCCESSFUL`; integrations on both Kotlin Compose and Kotlin XML projects — Room, DataStore, Retrofit, Ktor, Hilt (4 changes each Hilt case), Koin -> all 12 `BUILD SUCCESSFUL`; Java integration attempts rejected (exit `2`).
    - Documentation: added `docs/specifications/generation-matrix.md` (catalogue, versions, automated matrix, real-build per-combination results, environment, explicit not-validated notes: macOS/Linux real builds, device/runtime tests, Groovy DSL, custom catalogs, multi-module generation, newer dependency versions); updated `docs/specifications/android-support.md` support matrix and profile status, `docs/specifications/cli-commands.md` generate status/matrix link, `README.md` status/rows/tests/docs table/limitations, plus `docs/roadmap.md`, `docs/architecture.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/project.md`, `docs/requirements.md`, `AGENTS.md`, `CONTRIBUTING.md`, `TASK.md`.
    - Remaining Phase 5 work: none. Phase 6 is complete (`ACLI-034`–`ACLI-037` complete). KotlinPoet/Mustache remain approved by ADR-003 and not added; templates use deterministic string builders.
  - **Note:** Real-build validation covered debug assembly and JVM unit tests on Windows; no release/minified builds, instrumentation/device tests, or macOS/Linux execution were performed.

## Phase 6 — Advanced Engineering Tasks

- [x] **ACLI-034 — Implement migration engine with versioned, previewable migration steps**
  - **Goal:** Support evolving ACLI configurations and project setups through explicit, validated migrations.
  - **Depends on:** ACLI-024, ACLI-027, ACLI-030.
  - **Scope hints:** Versioned migration steps for `acli.yaml` (and future project configuration changes); previewable, re-runnable where feasible, backup/rollback, validation after apply; never silently upgrades a user's file.
  - **Acceptance criteria:**
    - Migrations are versioned, listed/documented, previewable, and apply through the safe-write boundary with conflict detection and recovery information.
    - Unsupported/newer versions are refused with clear messages and no modification; already-current files are handled idempotently.
    - Validation runs after migration when applicable; automated tests cover single-step, multi-step, already-current, conflict, and failure/rollback cases.
  - **Evidence:**
    - Schema evolution: `core/domain/AcliConfiguration.kt` adds `ConfigSchema` (versions 1 and 2; current 2) and optional `AcliProjectConfig.namespace`; `AcliConfigLoader` validates v1 (original fields) and v2 (requires `project.namespace`; v1 rejects a namespace as unknown), rejects newer versions with `Unsupported schema version: N (supported: 1, 2)`; `InitProjectService` writes `version: 2` with detected module namespace (fallback package); `ConfigConsistencyChecker` compares `project.namespace` for v2 (v1 keeps package-as-namespace fallback); `GenerateFeatureService` uses config namespace as a fallback for `R` imports.
    - Migration engine: `core/domain/ConfigMigration.kt` (`ConfigMigrationStepInfo`, `ConfigMigrationPlan` with `backupRelativePath`, `UnsupportedSchemaVersionException`, `InvalidMigrationSourceException`, `MigrationValidationException`, `MigrationConflictException`); `engines/migration/ConfigMigrationEngine.kt` (`ConfigMigrationStep`, `ConfigMigrationValidator`/`AcliConfigMigrationValidator`, `AddProjectNamespaceMigration` = `config-v1-to-v2-namespace`, contiguous `MigrationCatalog`, `ConfigMigrationEngine.plan` validating source/output and refusing newer/unknown versions, idempotent no-op plan for current version).
    - Safe apply: `core/application/MigrateProjectService.kt` builds a `GenerationChangePlan` (create `acli.yaml.v<from>.bak` backup + update `acli.yaml` content) via `GenerationPlanBuilder`, previews on `--dry-run`, applies via `GenerationPlanApplier` (preflight conflict detection/atomic writes), validates the written file with `ConfigFilePostApplyValidator`, and calls `applier.restore` on validation failure (original restored, backup removed); existing backup/missing config/missing dir/newer or invalid configs leave the project untouched.
    - CLI: `cli/MigrateCommand.kt` wired into `AcliCommand` as `acli migrate [path] [--dry-run] [--list]`; lists versioned steps and latest version; prints dry-run/apply/rollback previews, `Validation: PASSED`, `Backup: acli.yaml.v1.bak`, or `already at schema version N`; unsupported versions, invalid config, validation failures, and conflicts exit `1` with concise messages.
    - Tests: `ConfigMigrationEngineTest` (5), `MigrateProjectServiceTest` (6), `MigrateCommandTest` (5), `AcliConfigLoaderTest` schema v1/v2 cases (now 10), plus init/consistency test updates; `gradlew.bat test --rerun-tasks --console=plain` -> 182 tests, 0 failures; `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; docs link check `LINKS_OK`.
    - Real CLI sanity (installed distribution on temp projects): `migrate --list`, `migrate --dry-run`, `migrate` (v1 -> v2 with backup), `acli validate`/`doctor` clean after migration, idempotent rerun, `acli init` writes v2 and is already current.
    - Documentation: `docs/specifications/project-configuration.md` (schema v2, namespace field, migration catalogue/behavior), `docs/specifications/cli-commands.md` (`acli migrate`), `README.md`, `TASK.md`, `docs/roadmap.md`, `docs/architecture.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/project.md`, `docs/requirements.md`, `docs/specifications/android-support.md`, `docs/decisions/ADR-004-configuration-parsing.md`, `AGENTS.md`, `CONTRIBUTING.md`.
  - **Note:** Migration scope is `acli.yaml` configuration only (single production step v1 -> v2); project build/dependency migrations remain future work. Existing v1 files remain readable; `acli migrate` is never run implicitly by other commands.

- [x] **ACLI-035 — Advanced multi-module diagnostics and maintenance workflows**
  - **Goal:** Extend inspection/diagnostics/validation to larger and multi-module Android projects.
  - **Depends on:** ACLI-028 (`doctor`), ACLI-025 (`validate`), ACLI-026 (`deps`).
  - **Scope hints:** Cross-module consistency checks (namespaces, SDK levels, plugin versions, dependencies), clearer module-scoped diagnostics, performance safeguards for large trees; read-only unless an explicit maintenance command is added.
  - **Acceptance criteria:**
    - Multi-module fixtures report per-module and cross-module findings with evidence and severity without false positives on consistent projects.
    - Large/multi-module inspection remains read-only and deterministic; no target code execution.
    - Automated tests cover multi-module clean, inconsistent, and partial fixtures; performance expectations recorded for representative trees.
  - **Evidence:**
    - `core/domain/InspectionFacts.kt`: `ModuleSnapshot.pluginVersions` (explicit/resolved plugin versions per module) added with default empty map.
    - `engines/project/MultiModuleDiagnostics.kt`: read-only cross-module analyzer for multi-module projects (≥2 modules) emitting `missing-module-namespace` (WARNING), `duplicate-module-namespace` (ERROR), `cross-module-compile-sdk-mismatch` (WARNING), `cross-module-target-sdk-mismatch` (WARNING), `cross-module-min-sdk-difference` (INFO), `cross-module-jdk-version-mismatch` (WARNING), `cross-module-plugin-version-mismatch` (ERROR; non-AGP/Kotlin plugins where AGP/Kotlin remain `plugin-version-conflict`); compares only detected facts so partial/unknown modules do not create false mismatches.
    - `engines/project/ProjectInspector.kt`: merges cross-module diagnostics into snapshot diagnostics with deterministic severity/code/path/message ordering; populates module plugin versions; source-language detection short-circuits on the first matching source file (performance safeguard). Diagnostics surface through `acli inspect` and `acli doctor`.
    - `engines/dependency/DependencyReportBuilder.kt`: adds `conflicting-module-dependency-version` (WARNING) when the same `group:artifact` has different resolved versions across modules (skips `project(...)` and versionless/BOM coordinates); surfaces through `acli deps` and `acli doctor`.
    - Validation: existing per-module `sdk-level-order` findings remain module-scoped (message names module, file is module build script); verified by a multi-module validation test alongside clean/inconsistent fixtures.
    - Tests: `MultiModuleDiagnosticsTest` (5: consistent fixture with no inspection/deps/doctor findings; inconsistent fixture covering all cross-module rules + dependency conflict + doctor integration/ordering; partial fixture with missing module directory/build script and no cross-module false positives; per-module SDK ordering validation; large 40-module tree verifying determinism, read-only file hashes, no `gradlew` execution, and <15 s budget), `DependencyReportBuilderTest` (now 7: cross-module conflict finding and matching-versions no-finding). Full suite: 189 tests.
    - Performance: 40 modules (1 app + 39 libraries), 400 Kotlin source files, manifests/build scripts; measured ~52 ms on Windows/JDK 21; recorded with budget/safeguards in [multi-module-diagnostics.md](docs/specifications/multi-module-diagnostics.md).
    - Documentation: added `docs/specifications/multi-module-diagnostics.md` (rule catalogue, command integration, maintenance/read-only scope, performance expectations, limitations); updated `docs/specifications/cli-commands.md`, `docs/specifications/android-support.md`, `README.md`, `TASK.md`, `docs/roadmap.md`, `docs/architecture.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/project.md`, `docs/requirements.md`, `AGENTS.md`, `CONTRIBUTING.md`.
  - **Note:** Multi-module analysis is read-only; no mutating multi-module maintenance command was added. Generation still targets the primary module; Groovy DSL and convention-plugin-derived values remain out of scope.

- [x] **ACLI-036 — CI and automation contract: non-interactive operation and machine-readable reporting**
  - **Goal:** Make ACLI predictable in CI and scripts.
  - **Depends on:** ACLI-025, ACLI-026, ACLI-028; conventions from ACLI-009 and ACLI-012 (complete).
  - **Scope hints:** Non-interactive operation for all commands; stable stdout/stderr/exit codes; opt-in machine-readable output (for example JSON) with a documented schema if a dependency/decision requires it; no prompts when explicit options are supplied; no secrets in output.
  - **Acceptance criteria:**
    - Commands never block on interactive prompts in non-interactive environments and follow the documented exit-code contract.
    - Machine-readable output mode is explicit, documented, deterministic, and free of decorative styling; human output remains stable for scripts.
    - Automated tests verify non-interactive behavior, stream separation, exit codes, and structured output; CI smoke usage documented.
  - **Evidence:**
    - `cli/JsonOutput.kt` + `cli/AutomationJson.kt`: dependency-free JSON value model with deterministic compact rendering (sorted catalog keys/aliases, escaped strings, no whitespace/ANSI) and schema-version-1 encoders for facts (detected/inferred/unknown + source/confidence/reason), findings, diagnostics, summaries, build validation, dependency/generation changes, and migrate steps/results.
    - Commands: `--json` flag added to `inspect`, `validate`, `deps` report and all `deps add/remove/update` / `deps catalog add/update/remove` subcommands, `doctor`, `create`, `init`, `generate screen`, `generate integration`, and `migrate` (including `--list`); human output remains unchanged when the flag is absent; JSON is written to stdout and errors/short summaries to stderr.
    - Exit codes: `Main.kt` now parses args explicitly and maps Clikt `UsageError` (default 1) to the documented usage exit code `2`, preserves command status codes (`1`/`2`/`3`), and maps unexpected exceptions to `4` with a concise stderr message and no stack trace; `generate` and `deps catalog` invoked without a subcommand return exit `2` with their usage message instead of printing help at exit `0`.
    - Non-interactive behavior: no command prompts or reads stdin; refusals/conflicts exit non-zero with stderr messages (verified for create/init/generate/deps duplicates/conflicts and missing targets).
    - Tests: `AutomationContractTest` (6) covering inspect JSON determinism/single-line/no-ANSI/missing-target stream separation; validate/doctor clean JSON and ERROR exit `3` with valid JSON on stdout and concise stderr; deps report/edit JSON dry-run/applied and duplicate error separation; create/init/generate/migrate JSON flows (including dry-run, duplicate conflicts, already-current, v1->v2 dry-run/apply) and non-interactive init refusal; `--json` exposure in all command help outputs plus Clikt usage-error mapping to exit `2`. Full suite: 194 tests, 0 failures.
    - CI smoke: `.github/workflows/ci.yml` runs `installDist`, `--version`/`--help`, JSON smoke (`create`, `init`, `inspect`, `deps`, `validate`, `doctor`, `migrate --list`) and asserts usage exit code `2` with stderr `Error:`.
    - Installed-distribution verification: JSON outputs parsed with PowerShell `ConvertFrom-Json` for all reporting commands/generate/migrate; usage exit `2` with empty stdout; broken-wrapper `validate --json` produced valid JSON findings on stdout, `Validation failed with 1 blocking finding(s).` on stderr, exit `3`.
    - Documentation: added `docs/specifications/cli-automation.md` (non-interactive rules, exit-code table, stream contract, shared shapes, per-command JSON fields/examples, CI smoke usage, limitations); updated `docs/specifications/cli-commands.md` exit-code/automation notes, `README.md`, `TASK.md`, `docs/roadmap.md`, `docs/architecture.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/project.md`, `docs/requirements.md`, `docs/specifications/android-support.md`, `AGENTS.md`, `CONTRIBUTING.md`.
  - **Note:** JSON is the only structured format (no `--format`/schema files yet); human wording is not covered by a stability guarantee (use `--json`); unexpected exceptions have no verbose stack-trace flag yet.

- [x] **ACLI-037 — Release engineering: license, packaging, distribution, and reproducible release process**
  - **Goal:** Prepare ACLI for public distribution with licensing and reproducible releases.
  - **Depends on:** ACLI-024–ACLI-036 for full release readiness (licensing/process work may start earlier).
  - **Scope hints:** Choose and add a `LICENSE`; decide release/versioning governance; produce reproducible distribution artifacts for supported platforms; document installation, verification, and release steps; ensure no secrets/credentials.
  - **Acceptance criteria:**
    - A license file is added and repository docs reflect it.
    - Distribution artifacts are built from a documented, reproducible process (versioned/tagged release, wrapper-based builds) with verification steps.
    - Cross-platform launcher/package behavior is documented and tested where feasible; release process includes rollback/security guidance and never embeds secrets.
    - README, docs/roadmap, and CONTRIBUTING reflect release and licensing status.
  - **Evidence:**
    - License: added `LICENSE` (official Apache License 2.0 text) and `NOTICE` (`ACLI — Android Command Line Interface`, `Copyright 2026 WenDEVLIFE`); README License section, CONTRIBUTING contribution-license rules, ADR-005, and distribution packaging updated.
    - Version/packaging (`build.gradle.kts`): default `version = "1.0-SNAPSHOT"`; `-PreleaseVersion=<semver>` validated (fails clearly for invalid values) and applied to project version, archive names, and `acli.properties` (`--version`); `AbstractArchiveTask` settings `preserveFileTimestamps = false` / `reproducibleFileOrder = true`; distributions include `LICENSE` + `NOTICE`; `releaseChecksums` writes version-specific `SHA256SUMS`; `releaseArtifacts` builds `distZip`, `distTar`, and checksums.
    - Release automation: `.github/workflows/release.yml` (tags `v*`) validates tag semver, runs `clean build releaseArtifacts -PreleaseVersion=<version>`, verifies checksums/zip/POSIX launcher/License files, refuses an existing release, and publishes `.zip`, `.tar`, `SHA256SUMS` using `GITHUB_TOKEN` with `contents: write`; `.github/workflows/ci.yml` adds Linux release-artifact smoke on every push.
    - Verification (2026-12-24, Windows/JDK 21/Gradle wrapper `9.3.0`): two clean release builds of `1.0.0` produced identical `SHA256SUMS` (`acli-1.0.0.tar` `2ed0992d9d1b84a2f93dbd9aadf832bf8b12f818c51f23a10dbaa83e4f70fac6`, `acli-1.0.0.zip` `9a0489d4687e836b5bdcea13dc10bdb9704e0a7e1e8760774db1910d20b10378`); PowerShell `Get-FileHash` checksums matched; extracted zip contained `bin/acli`, `bin/acli.bat`, `lib/*.jar`, `LICENSE`, `NOTICE`; `bin\acli.bat --version` printed `acli version 1.0.0`; tar listing confirmed artifact layout; invalid release version rejected.
    - Docs: added `docs/decisions/ADR-005-release-licensing.md` and `docs/development/release.md` (versioning/tags, local build & reproducibility verification, publishing, rollback, security, licensing); updated `README.md`, `CONTRIBUTING.md`, `docs/roadmap.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/development/testing.md`, `docs/project.md`, `docs/requirements.md`, `docs/architecture.md`, `docs/specifications/android-support.md`, `AGENTS.md`, `TASK.md`.
  - **Note:** `v1.0.0` is published; published tags/releases are immutable and future releases use new `v<semantic-version>` tags. macOS uses the POSIX launcher script (not separately executed here); POSIX launcher verified in Linux CI/release verification, Windows batch launcher verified locally; archive hashes are environment/commit-specific (Linux release hashes match the published `SHA256SUMS`).

## Phase 7 — Safe Remediation and Guided Selection Tasks

**In progress: `ACLI-038`–`ACLI-042` complete (2026-12-25); `ACLI-043`–`ACLI-044` planned, not started.** macOS validation completed 2026-12-24. Task IDs continue after `ACLI-037` (`ACLI-038`–`ACLI-044`).

**Finalized plan decisions (2026-12-25):**

- **Remediation entry point:** `acli doctor [path] --fix [--dry-run]`. Default `doctor` remains read-only. Catalogue v1 auto-fixes only supported `config-mismatch` findings by aligning `acli.yaml` scalar fields to HIGH-confidence detected project facts, preserving comments/unrelated content and refusing unsafe/ambiguous edits. Compatibility and dependency findings are not auto-fixed in v1.
- **Remediation safety/contract:** reuse `GenerationChangePlan`/`GenerationPlanApplier`; preflight conflicts, atomic writes, byte-for-byte restore on failure, and post-apply re-diagnosis. `--fix --dry-run` writes nothing. Exit codes: `0` when no blocking findings remain or no-op, `3` when blocking findings remain, `1` for conflict/apply failure, `2` for usage errors; `--json` extends `doctor` output with a `remediation` object (additive, schema version `1`).
- **Guided setup entry point:** `acli setup [path]` (path defaults to cwd); no `create --interactive`. TTY-only interactive prompts; explicit flags for automation: `--database <none|room|datastore>`, `--networking <none|retrofit|ktor>`, `--di <none|hilt|koin>`, `--state <none|viewmodel>`, plus new-project inputs `--name`, `--package`, `--application-id`, `--language <kotlin|java>`, `--ui <compose|xml>`, and `--dry-run`, `--json`, `--validate`.
- **Selection catalogue v1 (`acli-structure-catalogue/1`):** single-select per group, defaults `none`: database = `none|room|datastore`; networking = `none|retrofit|ktor`; di = `none|hilt|koin`; stateManagement = `none|viewmodel`. `viewmodel` adds lifecycle ViewModel/StateFlow dependencies and a deterministic `AppViewModel` scaffold (Kotlin only). Structure options are Kotlin-only: existing Java Android projects are refused (`exit 2`) for reconfiguration; new Java+XML projects may be created only with all structure groups `none` (Java+Compose remains rejected).
- **Routing:** existing Android project at target/cwd -> guided reconfiguration; missing/empty directory -> create-new-project flow (name/package/language/UI) then guided selection; non-empty non-Android directory -> safe refusal (`exit 1`), no writes. Existing projects without `acli.yaml` may create `acli.yaml` v3 on apply after confirmation.
- **Persistence:** `acli.yaml` schema version 3 adds required `structure:` block (`database`, `networking`, `di`, `stateManagement`). Loader accepts versions 1/2/3; migration chain adds `config-v2-to-v3-structure` (all `none`); `acli init` writes v3; `acli setup` requires current schema (v1/v2 must run `acli migrate` first) or creates v3 when config is absent.
- **Re-run semantics:** load current selections, diff against selected state, apply only necessary changes through the change-plan boundary. Additions/changes reuse existing integration generation; removals remove only unmodified generated output and refuse hand-edited conflicts; cancellation/no-op write nothing; validation failure rolls back all changes (including config); re-run is idempotent.
- **Guided setup exit/automation contract:** `acli setup`: `0` success/no-op/cancel, `1` conflict/apply/validation failure or unsafe target, `2` usage/unsupported non-TTY/unsupported project combination, `4` unexpected; non-TTY without explicit selection flags exits `2` with guidance (never prompts); `--json` emits a single JSON document.

- [x] **ACLI-038 — Define the safe remediation contract and fix catalogue**
  - **Goal:** Turn read-only diagnostic findings into deterministic, catalogue-backed remediation plans without silent or speculative fixes.
  - **Depends on:** ACLI-028 (`doctor`), ACLI-030 (generation change-plan boundary), ACLI-036 (`--json`/exit-code contract).
  - **Scope hints:** Document catalogue v1 in `docs/specifications/safe-remediation.md`: only supported `config-mismatch` findings are auto-fixable in v1 (align `acli.yaml` scalar values to HIGH-confidence detected facts; preserve comments/unrelated content). Define remediation operation shapes, evidence/refusal rules, and `doctor --fix` integration with change-plan/apply/restore primitives; compatibility/dependency findings stay advisory.
  - **Acceptance criteria:**
    - A documented, versioned remediation catalogue lists only deterministic fixes with preconditions, planned edits, and verification steps; non-auto-fixable findings report a clear reason and are never guessed.
    - Design reuses the existing change-plan/safe-write boundary and defines `--fix`/`--dry-run`, conflict, byte-for-byte rollback, post-apply re-diagnosis, exit-code, and JSON behavior per the finalized decisions.
  - **Evidence:**
    - Added `docs/specifications/safe-remediation.md` defining `acli-remediation-catalogue/1`: supported `config-mismatch` scalar fields and preconditions (HIGH-confidence detected facts, unambiguous module/language/UI, existing scalar field, schema-valid replacement), planned literal edits preserving comments/unrelated content, explicit `not-auto-fixable` reasons, plan/action model, `GenerationChangePlan`/`GenerationPlanApplier` reuse, conflict/atomic/byte-for-byte rollback rules, post-apply re-diagnosis, exit-code/stream contract, additive `doctor --json` `remediation` shape, testing requirements, and non-goals.
    - Decision sources: finalized Phase 7 plan decisions in `TASK.md` (2026-12-25) and current diagnostics/change-plan code (`ValidateProjectService`/`ConfigConsistencyChecker`, `DoctorService`, `GenerationChangePlan`/`GenerationPlanApplier`).
    - Verification (2026-12-25): documentation link check -> `LINKS_OK`; design-only task, no source/build changes.
  - **Note:** Design accepted; implementation remains `ACLI-039`–`ACLI-041`.

- [x] **ACLI-039 — Implement remediation planner and `doctor --fix` (dry-run, apply, rollback)**
  - **Goal:** Add a safe mutation path for supported `doctor` findings while keeping `doctor` read-only by default.
  - **Depends on:** ACLI-038; ACLI-028; ACLI-030.
  - **Scope hints:** Implement the catalogue-v1 planner for `config-mismatch` and add opt-in `--fix` plus `--dry-run` to `doctor`; preserve default read-only behavior. Preflight conflicts, apply atomically via `GenerationChangePlan`/`GenerationPlanApplier`, restore byte-for-byte on apply/validation failure, and re-diagnose after apply. Report applied, skipped, and not-auto-fixable findings explicitly; extend `doctor --json` with the additive `remediation` object.
  - **Acceptance criteria:**
    - Default `acli doctor` remains read-only with unchanged output/exit behavior; `--fix --dry-run` prints a deterministic preview and writes nothing.
    - `--fix` applies only catalogue-v1 supported findings with conflict detection; failed write/post-apply validation restores original files; unsupported findings are reported explicitly.
    - Exit codes follow the finalized contract (`0` no remaining blocking findings/no-op, `3` blocking findings remain, `1` conflict/apply failure, `2` usage); `--json` stays a single deterministic document.
  - **Evidence:**
    - Added `core/domain/Remediation.kt` (catalogue/status/action/plan/apply-exception models), `engines/remediation/RemediationPlanner.kt` (catalogue-v1 `config-mismatch` planner with HIGH-confidence/unambiguous fact checks, scalar line edits preserving comments/quotes/unrelated content, per-edit schema validation, deterministic action/change ordering), and `core/application/RemediationService.kt` (dry-run/apply via `GenerationPlanApplier`, post-apply reload + mismatch verification, byte-for-byte restore with rollback result).
    - Updated `DoctorService` (`diagnoseSnapshot` reuse), `DoctorCommand` (`--fix`, `--dry-run`; default doctor path unchanged; exit codes `0`/`3`/`1`/`2`; explicit applied/dry-run/not-auto-fixable output), `Main` wiring, and `AutomationJson.remediationJson` additive `doctor --json` remediation object (`enabled`, `dryRun`, `catalogueVersion`, `applied`, `rolledBack`, `failureMessage`, `actions`, `changes`).
    - Tests added: `RemediationServiceTest` (3: dry-run/apply/comment+quote preservation/multi-field composition/rerun idempotence; post-apply validation failure rollback byte-for-byte; schema v1 package mismatch not-auto-fixable); `DoctorCommandTest` +6 (dry-run preview/no writes, apply clean, JSON remediation document, `--dry-run` without `--fix` exit `2`, clean no-op, apply + remaining blocking exit `3`). Full suite: `gradlew.bat clean test --rerun-tasks --console=plain` -> 227 tests, 0 failures; `gradlew.bat build installDist --console=plain` -> `BUILD SUCCESSFUL`.
    - Smoke verification (2026-12-25, temp Compose project): `doctor --fix --dry-run` previewed `align project.name to 'Demo App'` without writing; `doctor --fix` updated `acli.yaml`, re-diagnosed clean, exit `0`; rerun `--fix --json` emitted single-line JSON no-op with empty actions/changes.
  - **Note:** Implemented; formal verification/test-doc closeout remains `ACLI-040`–`ACLI-041`.

- [x] **ACLI-040 — Add post-remediation verification and regression tests**
  - **Goal:** Prove remediation leaves the project valid and prove failure paths roll back safely.
  - **Depends on:** ACLI-039; ACLI-036; testing conventions from ACLI-006/ACLI-033.
  - **Scope hints:** Re-run `doctor`/relevant validation after apply; add unit tests for catalogue/planner, service tests for `--dry-run`/apply/conflict/validation-failure rollback/idempotence, CLI tests for help/exit codes, automation-contract JSON tests, and representative fixture tests. Cover config-mismatch fields and byte-for-byte restore.
  - **Acceptance criteria:**
    - Automated tests cover each catalogue-v1 rule's happy path, unsupported/no-op cases, conflicts, validation failure rollback, and rerun idempotence.
    - `doctor`/`validate` after a successful fix no longer report the remediated finding; original files are restored byte-for-byte on failure.
    - Full suite passes through the Gradle Wrapper; macOS/Linux behavior is verified where feasible (macOS validation completed 2026-12-24).
  - **Evidence:**
    - Expanded `RemediationServiceTest` (now 5): all catalogue-v1 scalar fields (name, namespace, applicationId, language, ui, build.gradle/agp/kotlin, compileSdk/minSdk/targetSdk) applied with quoted/unquoted style preservation and clean re-diagnosis; conflict after planning refused by `GenerationPlanApplier` with no writes; plus existing dry-run/apply/idempotence, rollback byte-for-byte, and schema v1 not-auto-fixable cases.
    - Expanded `AutomationContractTest` (now 6): `doctor --fix --dry-run --json` deterministic single-line no-ANSI JSON with `remediation` object (`enabled`, `dryRun`, `catalogueVersion`, `applied`, `rolledBack`, `actions`, `changes`), apply result, no-op rerun, and `validate --json` clean after fix.
    - Expanded `DoctorCommandTest` (now 12): help exposes `--fix`/`--dry-run`; dry-run preview/no writes; apply clean + no `validate` findings; JSON output; usage error; remaining-blocking exit `3`.
    - Verification (2026-12-25, Windows/JDK 21): `gradlew.bat clean test --rerun-tasks --console=plain` -> 230 tests, 0 failures; `gradlew.bat build installDist --console=plain` -> `BUILD SUCCESSFUL`; docs link check `LINKS_OK`. Remediation-specific execution on macOS/Linux was not available in this Windows environment; baseline macOS validation was completed 2026-12-24.
  - **Note:** Verification complete; docs/verification-matrix closeout remains `ACLI-041`.

- [x] **ACLI-041 — Document Phase 7 remediation behavior, limitations, and verification matrix**
  - **Goal:** Make the remediation scope discoverable and honest about what is and is not auto-fixable.
  - **Depends on:** ACLI-038–ACLI-040; docs rules in AGENTS.md.
  - **Scope hints:** Finalize `docs/specifications/safe-remediation.md`, update `docs/specifications/cli-commands.md` (`doctor --fix` syntax/behavior), automation JSON contract notes, README/TASK/status/limitations, roadmap status, and record real verification evidence (macOS/Windows where available).
  - **Acceptance criteria:**
    - Docs explain the remediation catalogue, `--dry-run`/`--fix` safety semantics, exit codes/JSON, rollback, and explicit non-goals (no compatibility/dependency auto-fixes in v1).
    - README and TASK reflect implemented status only after evidence is recorded; limitations remain explicit.
    - Documentation link check passes and `TASK.md` task evidence is recorded when executed.
  - **Evidence:**
    - Finalized `docs/specifications/safe-remediation.md` with verification matrix/evidence (`ACLI-040`/`ACLI-041`), commands/results (230 tests/0 failures; build/installDist success; docs `LINKS_OK`; temp Compose smoke dry-run/apply/no-op), platform limitation (Windows remediation verification; baseline macOS validation 2026-12-24), and explicit non-goals.
    - Updated `docs/specifications/cli-commands.md` (`doctor --fix`/`--dry-run` syntax, behavior, exit codes, safety), `docs/specifications/cli-automation.md` (exit codes, additive `remediation` JSON shape, doctor row, styling/limitations, related links), `README.md` (status/row/limitations/docs table), `docs/roadmap.md` status, `docs/development/testing.md` remediation coverage note, and `TASK.md`.
  - **Note:** Documentation and verification matrix complete; remediation track `ACLI-038`–`ACLI-041` complete.

- [x] **ACLI-042 — Define the guided selection and reconfiguration catalogue/UX contract**
  - **Goal:** Let users choose project structure options (database, networking, DI, state management) in one guided flow instead of running `acli generate integration ...` per feature, and re-run the CLI later to change the structure safely.
  - **Depends on:** ACLI-036 (`--json`/non-interactive contract), ACLI-030 (change-plan boundary), ACLI-024/ACLI-034 (`acli.yaml` schema/migrations), ACLI-032 (integration catalogue).
  - **Scope hints:** Document the finalized catalogue/UX contract in `docs/specifications/guided-setup.md`: `acli setup [path]` (cwd default), TTY-only prompts with explicit flags for automation, catalogue v1 groups (`database`, `networking`, `di`, `stateManagement`) with defaults `none`, `viewmodel` generation contract, Kotlin-only structure options, current-directory routing, cancellation/preview/conflict semantics, `acli.yaml` schema v3 `structure:` block, `config-v2-to-v3-structure` migration, and re-run/reconfiguration diff rules (remove only unmodified generated output; hand-edited conflicts refuse).
  - **Acceptance criteria:**
    - Documented versioned selection catalogue lists option groups, defaults, generated changes, dependency/conflict rules, and explicit non-goals; no speculative or AI-generated code.
    - UX/routing contract matches finalized decisions: TTY-only interactive selection; non-TTY/CI without explicit flags exits `2`; explicit flags provide automation parity; existing Android project -> reconfigure; missing/empty -> create-new-project + setup; non-empty non-Android -> safe refusal; target defaults to cwd.
    - `acli.yaml` v3 representation, migration chain, current-schema requirement, no-config creation path, and re-run semantics are documented before implementation.
  - **Evidence:**
    - Added `docs/specifications/guided-setup.md` defining `acli-structure-catalogue/1`: `acli setup [path]` command/flags, single-select groups/defaults (`database`, `networking`, `di`, `stateManagement`), deterministic generated changes/versions (including `viewmodel` lifecycle/coroutines deps + `AppViewModel` scaffold), combination/KSP reuse and Kotlin-only rules, cwd routing (existing/new/non-empty non-Android), TTY-only interactive flow/cancellation, non-interactive explicit-flag parity/defaults, schema-v3 `structure:` block + `config-v2-to-v3-structure` migration, re-run diff/removal/hand-edit conflict rules, JSON/exit-code contract, verification plan, and non-goals.
    - Updated `docs/specifications/project-configuration.md` with planned schema-v3 section and `acli setup` interaction row; `docs/specifications/cli-commands.md` with planned guided setup syntax/contract link; `README.md` docs table.
    - Verification (2026-12-25): docs link check -> `LINKS_OK`; design-only task, no source/build changes.
  - **Note:** Design accepted; implementation remains `ACLI-043`–`ACLI-044`.

- [ ] **ACLI-043 — Implement guided selection and reconfiguration flow**
  - **Goal:** Implement `acli setup [path]` and safe re-run reconfiguration for existing projects.
  - **Depends on:** ACLI-042; ACLI-030; ACLI-032; ACLI-024/ACLI-034; ACLI-039 where shared change-plan/rollback primitives apply.
  - **Scope hints:** Add the `acli setup [path]` command with TTY-only interactive selection (Clikt/Mordant) and explicit flags (`--database`, `--networking`, `--di`, `--state`, create inputs `--name/--package/--application-id/--language/--ui`, `--dry-run`, `--json`, `--validate`). Implement current-directory routing, selection persistence in `acli.yaml` v3, `config-v2-to-v3-structure` migration, `viewmodel` generation, and mapping selections to existing integration generation through `GenerationChangePlan` (preview, conflict checks, atomic writes, rollback, optional validation). On re-run, diff selections/project state, apply only necessary changes, refuse hand-edited conflicts, and never silently overwrite user files.
  - **Acceptance criteria:**
    - A user can select database, networking, DI, and state management in one guided flow without running `acli generate integration` repeatedly; selected options produce deterministic output equivalent to explicit commands including shared plugin reuse.
    - Running `acli setup` from an existing Android project reconfigures it without `--path`; running outside offers create-new-project + setup; non-empty non-Android directories are refused safely; Java structure selections follow the finalized rules.
    - Re-runs detect existing selections, show current structure, apply only safe changes, restore pre-change files on validation failure, and write nothing on cancellation/no-op; non-interactive automation and `--json` never prompt.
  - **Note:** Planned only; no code changes yet.

- [ ] **ACLI-044 — Add guided selection/reconfiguration tests, docs, and verification**
  - **Goal:** Prove selection and re-run reconfiguration are deterministic, safe, and platform-correct.
  - **Depends on:** ACLI-042; ACLI-043; ACLI-036; testing conventions from ACLI-006/ACLI-033.
  - **Scope hints:** Unit tests for selection catalogue/planner/config v3 migration; service tests for initial selection, re-run add/change/remove, no-op, conflicts, rollback, persistence/migration; CLI tests for interactive flow (simulated TTY input), cwd routing (existing project vs empty vs non-Android non-empty), cancellation, non-TTY refusal, explicit-flag parity, `--dry-run`/`--json`; automation contract tests; docs updates (`guided-setup.md`, `cli-commands.md`, `cli-automation.md`, `project-configuration.md`, README/TASK/roadmap); real-build verification of representative selected combinations on macOS/Windows.
  - **Acceptance criteria:**
    - Automated tests cover selection happy paths, cwd routing, re-run changes, cancellation, conflicts, rollback, idempotence, and non-interactive/JSON behavior.
    - Real builds of representative selected combinations pass on macOS and Windows where feasible; `doctor`/`validate` are clean after apply.
    - Docs describe selection groups, re-run/reconfiguration behavior, limitations, and verification evidence; TASK evidence is recorded.
  - **Note:** Planned only; no code changes yet.

## In Progress

None.

## Completed Tasks

- [x] **ACLI-001 — Initialize the Kotlin/JVM Gradle project**
  - **Evidence:** `build.gradle.kts` (Kotlin JVM plugin `2.4.10`, `group = "wendev.acli"`, `version = "1.0-SNAPSHOT"`, Maven Central, `testImplementation(kotlin("test"))`, `kotlin { jvmToolchain(21) }`, `tasks.test { useJUnitPlatform() }`), `settings.gradle.kts` (Foojay resolver convention `1.0.0`, `rootProject.name = "acli"`), `gradle.properties` (`kotlin.code.style=official`), `src/main/kotlin/wendev/acli/Main.kt` (default Kotlin template).
  - **Note:** No `application` plugin and no CLI dependencies were added. Verified build on 2026-12-21: `gradlew.bat build --console=plain` succeeded with `:test NO-SOURCE`.

- [x] **ACLI-002 — Configure Gradle Wrapper**
  - **Evidence:** `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (`distributionUrl` for `gradle-9.3.0-bin.zip`). `gradlew.bat --version` reported Gradle `9.3.0` on 2026-12-21.
  - **Note:** Wrapper verification was performed on Windows. The Unix `gradlew` script is present but was not exercised in the recorded verification.

- [x] **ACLI-004 — Implement CLI help command**
  - Root and short help options verified.
  - Doctor subcommand help verified.
  - Three automated CLI tests passing.
  - Evidence:
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`


- [x] **ACLI-005 — Implement version command**
  - Added `--version` using Clikt's version option.
  - Version is generated from the Gradle project version.
  - Added automated version output test.
  - Tests and build executed successfully.
  - Evidence:
    - `.\gradlew.bat run --args="--version" --console=plain`
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`


- [x] **ACLI-006 — Establish initial testing infrastructure**
  - Kotlin Test and JUnit Platform configured.
  - Added automated CLI tests under `src/test/kotlin/wendev/acli/`.
  - Tests cover root help, short help, doctor help, and version output.
  - Tests are deterministic and require no network access.
  - Verified through Gradle Wrapper.
  - Evidence:
    - `.\gradlew.bat test --console=plain`
    - `.\gradlew.bat build --console=plain`
  - Result: BUILD SUCCESSFUL; automated tests executed successfully.


- [x] **ACLI-008 — Establish initial engineering documentation**
  - **Evidence:** Initial documentation baseline created: `README.md`, `AGENTS.md`, `CONTRIBUTING.md`, `TASK.md`, and the `docs/` tree (`docs/project.md`, `docs/architecture.md`, `docs/roadmap.md`, `docs/requirements.md`, `docs/development/setup.md`, `docs/development/coding-standards.md`, `docs/development/testing.md`, `docs/development/build-system.md`, `docs/decisions/ADR-001-cli-technology.md`, `docs/decisions/ADR-002-project-architecture.md`, `docs/decisions/ADR-003-code-generation.md`, `docs/specifications/cli-commands.md`, `docs/specifications/project-configuration.md`, `docs/specifications/android-support.md`).
  - **Note:** Documentation-only change; no source, build, or configuration files were modified. Status claims reflect the verified repository state; proposed designs are labeled as such.

- [x] **ACLI-014 — Review and accept the CLI technology decision (ADR-001)**
  - **Evidence:** [ADR-001](docs/decisions/ADR-001-cli-technology.md) status updated to **Accepted** (2026-12-21). Approved CLI dependency list recorded: `com.github.ajalt.clikt:clikt:5.2.1` and `com.github.ajalt.mordant:mordant:3.1.1` (both Apache-2.0; scope `implementation` once added; Mordant declared explicitly; versions verified against Maven Central on 2026-12-21). Excluded options recorded (`clikt-core` alone, `clikt-markdown`, `mordant-coroutines`, `mordant-markdown`, `mordant-jvm-*`, `clikt-test`). Related docs updated: `README.md`, `AGENTS.md`, `docs/project.md`, `docs/architecture.md`, `docs/roadmap.md`, `docs/development/build-system.md`, `docs/development/coding-standards.md`, `docs/specifications/cli-commands.md`.
  - **Note:** Documentation-only decision task; no dependencies were added and no Gradle, source, or configuration files were changed. Follow-up for ACLI-003: add Clikt 5.2.1 + Mordant 3.1.1, verify compilation/resolution, and record the resolved `kotlin-stdlib` version (Clikt 5.2.1 declares 2.4.21; project Kotlin plugin is 2.4.10).

- [x] **ACLI-003 — Bootstrap CLI runtime and entry point**
  - **Evidence:**
    - `build.gradle.kts` applies the Gradle `application` plugin with `mainClass.set("wendev.acli.MainKt")` and declares `implementation("com.github.ajalt.clikt:clikt:5.2.1")` and `implementation("com.github.ajalt.mordant:mordant:3.1.1")`.
    - Dependency resolution note: `kotlin-stdlib` is declared at `2.4.10` through the Kotlin Gradle plugin, and Gradle resolves `kotlin-stdlib` to `2.4.21` via conflict resolution.
    - `AcliCommand` is implemented with Clikt and a Mordant `Terminal`; template greeting and loop removed; placeholder root command output and `--help` work.
    - Verified commands and outcomes:
      - `gradlew.bat build --console=plain` — succeeded (`:test NO-SOURCE`; zero tests exist).
      - `gradlew.bat run --console=plain` — succeeded.
      - `gradlew.bat installDist --console=plain` — succeeded.
      - Generated Windows launcher (`build\install\acli\bin\acli.bat`) and `--help` — succeeded using Java 21 at `%USERPROFILE%\.jdks\temurin-21` (Java 17 initially failed because the generated application was compiled for Java 21).
    - Related docs updated: `README.md`, `TASK.md`, `docs/development/build-system.md`, `docs/development/setup.md`, `docs/decisions/ADR-001-cli-technology.md`.
  - **Note:** No automated tests exist yet; `:test` still reports `NO-SOURCE`. No feature subcommands, AGP, or engine code were added.

- [x] **ACLI-007 — Define initial CLI command architecture**
  - **Evidence:**
    - [docs/architecture.md](docs/architecture.md) cleaned up to remove the duplicate `Initial CLI Command Architecture` section (preserving the command-to-service mapping, command responsibilities, layering rules, composition root/constructor-injection flow, and progressive implementation guidance) and updated `Current implementation status` to reflect the bootstrapped Clikt/Mordant root CLI.
    - [ADR-002](docs/decisions/ADR-002-project-architecture.md) status updated to **Accepted — 2026-12-22**, preserving the single-module baseline, no-speculative-modules rule, and progressive adoption plan.
  - **Note:** Documentation-only task; no Gradle modules or source files were created or modified.

- [x] **ACLI-009 — Establish logging conventions**
  - **Evidence:**
    - [docs/development/coding-standards.md](docs/development/coding-standards.md): `Logging and terminal output` section defines stdout vs. stderr separation, Mordant styling with plain/non-interactive degradation (piped output and CI contain no ANSI styling or interactive prompts), explicit verbosity levels (`--verbose` on stderr, `--quiet` keeping errors), prohibition on printing secrets, and the "no logging framework yet" rule.
    - [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md): `Output streams and formatting` updated to agree with the conventions; exit/error stream rules aligned with `ACLI-012`.
  - **Note:** Documentation-only task; conventions are not yet enforced by a shared output layer. No code or build changes.

- [x] **ACLI-010 — Adopt Gradle Version Catalog (`gradle/libs.versions.toml`)**
  - **Evidence:**
    - Added `gradle/libs.versions.toml` with `[versions]` (`kotlin = "2.4.10"`, `clikt = "5.2.1"`, `mordant = "3.1.1"`), `[libraries]` (`clikt`, `mordant`, `kotlin-test`), and `[plugins]` (`kotlin-jvm`).
    - `build.gradle.kts` now uses `alias(libs.plugins.kotlin.jvm)`, `implementation(libs.clikt)`, `implementation(libs.mordant)`, and `testImplementation(libs.kotlin.test)`; no versions are repeated inline.
    - `settings.gradle.kts` keeps `id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"` inline: `alias(libs.plugins...)` in the settings `plugins {}` block fails with `Unresolved reference 'libs'` because Gradle resolves settings plugins before the catalog is available. The Foojay version is removed from the catalog, so it is not duplicated.
    - Verified on 2026-12-22: `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; `gradlew.bat test --rerun-tasks --console=plain` -> `BUILD SUCCESSFUL`, `wendev.acli.AcliHelpTest` 4 tests, 0 failures; `gradlew.bat dependencies --configuration runtimeClasspath` still resolves `kotlin-stdlib:2.4.10 -> 2.4.21` with Clikt `5.2.1` and Mordant `3.1.1`.
    - [docs/development/build-system.md](docs/development/build-system.md) updated from "planned" to implemented (status table, build configuration, plugin/dependency declaration, catalog conventions, tasks, reproducibility).
  - **Note:** The Foojay settings plugin is the documented inline exception.

- [x] **ACLI-012 — Define CLI error and exit-code conventions**
  - **Evidence:**
    - [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md): `Exit codes (agreed, ACLI-012)` table defines `0` success, `1` operational failure, `2` usage error, `3` validation/check failure, `4` unexpected internal error; mapping table maps domain/engine errors to stderr/stdout output, concise messages, and exit codes, consistent with ACLI-009 stream rules.
    - Notes that current Clikt usage errors exit `1` until structured error mapping is implemented; no implementation was required by this task.
  - **Note:** Documentation-only task; no code or build changes.

- [x] **ACLI-013 — Draft Android project detection catalogue for Phase 2**
  - **Evidence:**
    - Added [docs/specifications/android-project-detection.md](docs/specifications/android-project-detection.md): read-only catalogue covering project identity, Gradle setup (settings, wrapper, modules, DSL), plugins and versions (AGP, Kotlin, Compose compiler), Version Catalogs, source languages/structure, Compose vs. XML UI signals, JDK/SDK levels, dependencies, tests and manifests. Each entry states what is detected, where it is read from, confidence (High/Medium/Low), and edge cases (multi-module, missing/malformed files, non-Android projects, Groovy DSL, runtime-computed values).
    - Explicitly states detection executes no target project code and modifies no files.
    - Linked from [docs/specifications/android-support.md](docs/specifications/android-support.md) and [README.md](README.md); consistent with [docs/architecture.md](docs/architecture.md).
  - **Note:** Documentation-only task; no detection implementation exists yet.

- [x] **ACLI-011 — Set up CI workflow (build + test)**
  - **Evidence:**
    - `.github/workflows/ci.yml` runs on `push` and `pull_request` (Ubuntu, Temurin Java 21), uses the Gradle Wrapper only, runs `./gradlew test --console=plain` and `./gradlew build --console=plain`, and fails when no `build/test-results/test/TEST-*.xml` reports exist (`NO-SOURCE` guard). No Android SDK or AGP is required.
    - Fixed `gradlew` file mode (`100644` -> `100755`) after the first run failed with exit code `126` (permission denied on Linux); commit `02c4669`.
    - First successful real run (commit `02c4669`): https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 — steps `Run tests`, `Fail if the test task reported NO-SOURCE`, and `Run build` all succeeded.
  - **Note (follow-up resolved 2026-12-24):** workflow action versions updated to `actions/checkout@v7`, `actions/setup-java@v6`, and `gradle/actions/setup-gradle@v6` in both `.github/workflows/ci.yml` and `.github/workflows/release.yml` to clear the Node 20/deprecated action warnings.

- [x] **ACLI-015 — Define inspection domain model and read-only Gradle project detection**
  - **Evidence:**
    - Added `src/main/kotlin/wendev/acli/core/domain/InspectionFacts.kt`: `Fact` (Detected/Inferred/Unknown with `FactSource` and `Confidence`), `ProjectSnapshot`, `ModuleSnapshot`, `CatalogSnapshot`, `LanguageFacts`, `UiFacts`, `AndroidSdkFacts`.
    - Added `src/main/kotlin/wendev/acli/engines/project/GradleFileParser.kt` (comment stripping, module `include` parsing, `plugins {}` parsing with catalog alias resolution, minimal TOML catalog parser) and `ProjectInspector.kt` detecting Android project presence, modules, wrapper version, AGP/Kotlin plugin versions, and Version Catalog presence/entries. Conflicts, versionless plugins, missing wrapper/catalog, and unreadable files are reported as `Unknown` with reasons.
    - Added `src/test/kotlin/wendev/acli/engines/project/ProjectInspectorTest.kt` covering single-module, multi-module + catalog, partial (versionless/no wrapper), non-Android, missing target, and read-only (tree unchanged) cases.
  - **Note:** Parsing is static text inspection only; no target code or Gradle build is executed. Custom catalog names, Groovy edge cases, and dynamically computed values are reported as unknown/not handled.

- [x] **ACLI-016 — Detect source languages, UI signals, manifests, IDs, and SDK levels**
  - **Evidence:**
    - `ProjectInspector` now reports per module: Kotlin/Java source files under `src/main/kotlin` and `src/main/java`; Compose signals (`buildFeatures.compose = true`, `androidx.compose` dependencies, Compose compiler plugin, referenced Compose catalog aliases); XML layout count under `src/main/res/layout*`; manifest presence; literal `applicationId`, `namespace`, `compileSdk`, `minSdk`, `targetSdk` with conflict/non-literal handling reported as `Unknown`.
    - Covered by the same `ProjectInspectorTest` cases (Compose single-module, XML layout multi-module, partial project).

- [x] **ACLI-017 — Implement the read-only `acli inspect` command**
  - **Evidence:**
    - Added `src/main/kotlin/wendev/acli/core/application/InspectProjectService.kt` and `src/main/kotlin/wendev/acli/cli/InspectCommand.kt`; wired `inspect` into `AcliCommand` in `src/main/kotlin/wendev/acli/Main.kt`.
    - `acli inspect [path]` (default: current directory) prints detected facts with sources; unknown facts show the reason; missing/invalid target prints an error to stderr and exits `1` (`CliktError(statusCode = 1)`).
    - Root placeholder output no longer prints before subcommand output (`AcliCommand.run()` returns when a subcommand was invoked).
    - Added `src/test/kotlin/wendev/acli/cli/InspectCommandTest.kt` (detected facts output, missing directory exit code `1`).
    - Verified on 2026-12-22: `gradlew.bat build --console=plain` -> `BUILD SUCCESSFUL`; `gradlew.bat test --console=plain` -> 12 tests, 0 failures (`AcliHelpTest` 4, `ProjectInspectorTest` 6, `InspectCommandTest` 2); `gradlew.bat run --args="inspect ." --console=plain` printed the inspection report for the ACLI repository.
  - **Note:** Dependency listing and basic diagnostics are tracked separately in `ACLI-018`.

- [x] **ACLI-018 — Detect declared dependencies and add basic inspection diagnostics**
  - **Evidence:**
    - Domain: `DependencyDeclaration`, `DiagnosticSeverity`, `Diagnostic`; `ModuleSnapshot.dependencies` and `ProjectSnapshot.diagnostics`.
    - Parser/engine: `GradleFileParser.parseDependencyCalls` scans `dependencies {}` calls; `ProjectInspector.resolveDependencies` resolves literal coordinates, `platform(...)`/`enforcedPlatform(...)`, `project(...)`, `kotlin(...)` (using the detected Kotlin plugin version), and Version Catalog aliases (including versionless/BOM entries). Dynamic references (`libs.versions.*`), bundles, unknown aliases, variables, interpolated strings, and non-literal notations are reported as `Unknown` with reasons. Diagnostics distinguish `ERROR`/`WARNING` with code, evidence source, and remediation for: no Gradle project, missing settings, missing Gradle wrapper, unreadable catalog, module outside root, missing module directory, missing module build script, missing Android manifest (Android projects only), versionless or conflicting AGP/Kotlin plugin declarations, and conflicting module configuration (applicationId/namespace/SDK levels).
    - CLI: `acli inspect` prints per-module dependency lists and a diagnostics section (or `Diagnostics: none`).
    - Tests: added 5 `ProjectInspectorTest` cases (dependency extraction + resolution/unknown handling, complete project has no diagnostics, missing wrapper/versionless plugin/manifest diagnostics, conflict + missing module directory diagnostics, no-Gradle project diagnostic) and extended `InspectCommandTest` output assertions.
    - Verified on 2026-12-22: `gradlew.bat test --console=plain` -> 17 tests (AcliHelpTest 4, ProjectInspectorTest 11, InspectCommandTest 2), 0 failures; `gradlew.bat run --args="inspect ." --console=plain` reported 3 resolved dependencies and `Diagnostics: none` for the ACLI repository; inspection remains read-only (tree snapshot test).

- [x] **ACLI-019 — Define project creation model, safe-write boundary, and `acli create` application service**
  - **Evidence:**
    - `src/main/kotlin/wendev/acli/core/domain/ProjectCreation.kt`: `ProjectLanguage`, `UiToolkit`, `ProjectSpec`, `PlannedFile`, `ChangePlan`.
    - `src/main/kotlin/wendev/acli/core/common/ProjectFileWriter.kt`: validates planned paths stay inside the target root, checks all conflicts before writing, writes via temp file + atomic move, and marks `gradlew` executable on POSIX.
    - `src/main/kotlin/wendev/acli/core/application/CreateProjectService.kt`: validates project name/package/applicationId, rejects Java+Compose with a clear message, refuses non-empty targets (listing existing entries), supports dry-run without writing, and delegates to the generator/writer.
    - Tests: `CreateProjectServiceTest` (6) covering creation + inspector round-trip, empty existing directory, non-empty target conflict without changes, dry-run, invalid inputs, and Java+Compose rejection.

- [x] **ACLI-020 — Maintained Android project templates (Gradle Kotlin DSL + Version Catalog)**
  - **Evidence:**
    - `src/main/kotlin/wendev/acli/engines/generator/ProjectGenerator.kt` emits deterministic file sets for Kotlin+Compose, Kotlin+XML, and Java+XML: Gradle wrapper (jar, scripts, properties), `settings.gradle.kts`, root/app `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `.gitignore`, `proguard-rules.pro`, manifest, strings/resources/layout/themes as applicable, `MainActivity`, and a JUnit4 unit test. Java+Compose is not supported and rejected by validation.
    - Template versions: Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.5.0`, compileSdk `36`, minSdk `24`, targetSdk `36`; Kotlin Compose uses AGP 9 built-in Kotlin plus the Compose compiler plugin; Kotlin XML aligns KGP via `kotlin-jvm apply false`; Java XML has no Kotlin entries. Dependency versions pinned to compileSdk-36-compatible stable releases (core-ktx `1.16.0`, appcompat `1.7.1`, material `1.12.0`, activity-compose `1.10.1`, Compose BOM `2025.06.01`, JUnit `4.13.2`).
    - Wrapper template resources copied into `src/main/resources/templates/wrapper/` (Gradle wrapper jar and scripts).
    - Tests: `ProjectGeneratorTest` (4) covering determinism, each combination, XML escaping, and catalog/plugin content. `ProjectInspector` updated to fall back to `org.jetbrains.kotlin.*` plugin declarations when no platform Kotlin plugin is declared (Compose plugin with AGP 9 built-in Kotlin).
  - **Note:** Neither Mustache nor KotlinPoet was added; ADR-003 remains Proposed. Templates are plain Kotlin string builders.

- [x] **ACLI-021 — Implement `acli create` CLI command and verify generated projects with real builds**
  - **Evidence:**
    - `src/main/kotlin/wendev/acli/cli/CreateCommand.kt` wired into `AcliCommand`: `acli create <directory> --name <name> --package <pkg> [--application-id <id>] --language <kotlin|java> --ui <compose|xml> [--dry-run]`; prints written files or dry-run plan; invalid input exits `2`, target conflict exits `1`.
    - Tests: `CreateCommandTest` (5) covering creation, dry-run, conflict exit code and untouched files, unsupported combination exit code, and help output. Full suite: `gradlew.bat test --console=plain` -> 32 tests, 0 failures.
    - Real build validation of generated projects (JDK 21 at `%USERPROFILE%\.jdks\temurin-21`, `ANDROID_HOME=E:\Android`):
      - Kotlin+Compose: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
      - Kotlin+XML: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
      - Java+XML: `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
    - Installed distribution (`installDist`, Java 21) verified with `acli create ...` for a generated project; `acli.bat` requires Java 21 as documented.
  - **Note:** Build validation is manual verification evidence here; CLI-integrated validation reporting is tracked in `ACLI-023`.

- [x] **ACLI-022 — Implement `acli init` to create `acli.yaml` in an existing Android project**
  - **Evidence:**
    - Added `ProjectInspector` project-name detection (`rootProject.name` from settings, reported as `Fact<String>` and shown in `acli inspect`).
    - Shared `core/application/ProjectValidation.kt` identifiers validation (used by both create and init).
    - Added `core/application/InitProjectService.kt`: requires a detected Android project (unsupported/missing targets throw `UnsupportedProjectException`, exit `1`), resolves name/package/applicationId/language/UI from inspection facts with explicit overrides (`InitOverrides`), refuses an existing `acli.yaml` with `ConfigurationConflictException` unless `force`, writes `acli.yaml` via `ProjectFileWriter.writeFile` (atomic temp-file move), and renders schema version `1` with quoted YAML strings: `project` (name/package/applicationId/language/ui), `build` (gradle/agp/kotlin when detected), `android` (compileSdk/minSdk/targetSdk when detected), `templates.set: default`, `generation.tests: true`.
    - Added `ProjectFileWriter.writeFile(..., overwrite)` with path-containment validation; existing `apply` refactored to share destination resolution.
    - Added `cli/InitCommand.kt` wired into `AcliCommand`: `acli init [path] --name --package --application-id --language --ui --force`; prints created/overwritten config path and content; invalid overrides exit `2`, unsupported/conflict exit `1`.
    - Tests: `InitProjectServiceTest` (6) covering detected facts + other files unchanged, Java/XML detection, conflict refusal + `--force` overwrite, non-Android/missing target no-write, overrides + validation errors; `InitCommandTest` (5) covering CLI creation, conflict/force, non-Android exit, overrides, help. Full suite on 2026-12-22: `gradlew.bat test --console=plain` -> 42 tests, 0 failures.
  - **Note:** Documentation task spec's proposed YAML schema used (no YAML library; rendered deterministically). No Gradle/source/resource files are modified; only `acli.yaml` is written. Nothing parses `acli.yaml` yet.

- [x] **ACLI-023 — Add optional post-create build validation reporting to `acli create`**
  - **Evidence:**
    - Domain: `BuildValidationStatus` (`PASSED`, `FAILED`, `NOT_RUN`) and `BuildValidationResult` (command, exit code, reason) in `core/domain/ProjectCreation.kt`; `CreateProjectRequest.validate` flag and `CreateProjectResult.buildValidation`.
    - Contract/implementation: `core/common/BuildValidator.kt`; `engines/generator/WrapperBuildValidator.kt` runs the generated project's own wrapper (`gradlew.bat` via `cmd /c` on Windows, `gradlew` otherwise) with `assembleDebug testDebugUnitTest --console=plain`, fixed working directory, 600s timeout, treats target as untrusted, and returns `NOT_RUN` with reasons for missing wrapper, missing Android SDK (`ANDROID_HOME`/`ANDROID_SDK_ROOT`/`local.properties sdk.dir`), or wrapper start failure. Output is streamed to the console; exit code `0` maps to `PASSED`, non-zero to `FAILED`, timeout/interruption to `FAILED` with null exit code.
    - Service/CLI: validation only runs when `--validate` is passed and files were written (dry-run reports `NOT RUN`); default `acli create` does not run Gradle. `acli create --validate` prints `Build validation: PASSED|FAILED|NOT RUN`, command, exit code/reason; failure exits `1` (acli prints an error to stderr) while `NOT RUN` exits `0` and never claims the project builds.
    - Tests: `WrapperBuildValidatorTest` (13) covering missing wrapper, missing Android SDK (Windows) and Unix wrapper naming/`local.properties` fallback; `CreateProjectServiceTest` (+4: default no validation, requested validation result, failure keeps files, dry-run skips) and `CreateCommandTest` (+4: no flag, PASSED output, FAILED exit `1`, NOT RUN exit `0`) using a fake `BuildValidator`. Full suite on 2026-12-22: `gradlew.bat test --console=plain` -> 53 tests, 0 failures.
    - Real end-to-end verification (JDK 21, `ANDROID_HOME=E:\Android`): installed distribution `acli create <temp> --name "Demo Validated" --package com.example.validated --language kotlin --ui xml --validate` printed `Build validation: PASSED`, command `cmd /c ...\gradlew.bat assembleDebug testDebugUnitTest --console=plain`, `Exit code: 0`; process exit `0`.
  - **Note:** Real build validation depends on Android SDK/JDK/network; automated suite covers the reporting contract with a stub runner. Validation output streams from Gradle directly.

- [x] **ACLI-024 — Load and validate `acli.yaml` (schema version 1)**
  - **Evidence:**
    - [ADR-004](docs/decisions/ADR-004-configuration-parsing.md) accepted: dependency-free strict YAML-subset parser for `acli.yaml` schema v1; no YAML library added; ADR-003 remains Proposed.
    - `core/domain/AcliConfiguration.kt`: typed models for version, project, optional build/android, templates, generation.
    - `core/configuration/AcliConfigLoader.kt`: read-only `load`/`loadFile`/`loadText` returning `ConfigLoadResult.Valid` / `Invalid(errors)` / `Missing`; strict parser handles comments, quoted/plain scalars, integers, booleans, nested mappings; rejects tabs, lists/inline collections, nulls, malformed lines, unterminated strings, duplicate keys, unsupported/missing/wrong-type version; schema validator enforces required `project` fields, enum values, identifier/version/API-level syntax, unknown-field rejection with field paths, and defaults (`templates.set=default`, `generation.tests=true`).
    - `core/configuration/ConfigConsistencyChecker.kt`: compares name/package/applicationId/language/UI/build versions/SDK levels with detected `ProjectSnapshot` facts, reporting mismatches with detected source; ignores unknown detected facts; never modifies files.
    - Tests: `AcliConfigLoaderTest` (9) covering complete/minimal configs, comments/escapes, missing vs invalid, `acli init` round-trip, duplicate/unknown/missing/version/type/enum/identifier/version/API-level/syntax error categories; `ConfigConsistencyCheckerTest` (3) covering matching, mismatched, and unknown-fact cases. Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 65 tests, 0 failures.
  - **Note:** No CLI command surfaces configuration values yet; loader/consistency checker are ready for `acli validate`, `acli deps`, and `acli doctor`. Schema version remains 1; richer YAML features require revisiting ADR-004.

- [x] **ACLI-025 — Implement `acli validate` compatibility rules engine**
  - **Evidence:**
    - `core/domain/ValidationFinding.kt`: finding model with ruleId, severity (ERROR/WARNING/INFO), message, file/value evidence, remediation.
    - `engines/compatibility/CompatibilityRules.kt`: declarative versioned rule set `acli-compatibility-rules/1` with `ToolVersion`, `VersionRange`, `MinimumVersionRule`, `SdkOrderingRule`. Rules: AGP 9.5+→Gradle 9.6.0; AGP 9.3–9.4→Gradle 9.5.0; AGP 9.0.x→Gradle 9.1.0; AGP 9.x→JDK 17; AGP 9.x + Kotlin declared→KGP 2.2.10 (absent Kotlin skipped); per-module `minSdk <= targetSdk <= compileSdk`. Sources documented in [docs/specifications/compatibility-rules.md](docs/specifications/compatibility-rules.md).
    - `engines/compatibility/CompatibilityValidator.kt`: read-only evaluation; uses inspection facts with `acli.yaml` build-version fallback when inspection is unknown; emits INFO findings `agp-unknown`, `agp-no-rule`, and `<rule>-unknown-<component>` instead of guessing; config `config-invalid` ERROR / `config-mismatch` WARNING findings in `ValidateProjectService`.
    - `ProjectInspector` now detects JDK target version from `targetCompatibility`/`sourceCompatibility`/`jvmTarget`/`jvmToolchain`; conflicts reported unknown.
    - `core/application/ValidateProjectService.kt` + `cli/ValidateCommand.kt` wired into `AcliCommand`: `acli validate [path]` prints findings with evidence/remediation; `0`/`3`/`1` exit codes; blocking findings print short stderr summary.
    - Tests: `CompatibilityValidatorTest` (8), `ValidateProjectServiceTest` (4), `ValidateCommandTest` (5); full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 81 tests, 0 failures.
  - **Note:** Rules cover tested AGP 9.x ranges; AGP 8.x/uncovered versions are informational. Numeric dotted versions only; no network lookups. No files or `acli.yaml` are modified.

- [x] **ACLI-026 — Implement read-only `acli deps` dependency report**
  - **Evidence:**
    - `core/domain/DependencyReport.kt`: `DependencyReport`, `ModuleDependencyReport`, `DependencyCatalogReport` models.
    - `engines/dependency/DependencyReportBuilder.kt`: builds Version Catalog report + per-module dependency report and findings: `duplicate-dependency` and `conflicting-dependency-version` (same group:artifact different versions) WARNING; `missing-catalog-alias` and `missing-version-catalog` WARNING; `unresolved-dependency` INFO for dynamic/non-literal notations; `duplicate-catalog-entry` and `invalid-catalog-entry` WARNING with file/value evidence and remediation. `GradleFileParser.parseDependencyCalls` no longer deduplicates repeated calls so duplicates are detectable.
    - `core/application/DependenciesReportService.kt` + `cli/DepsCommand.kt` wired into `AcliCommand`: `acli deps [path]` prints Version Catalog versions/libraries/plugins, modules with dependency declarations/configurations/resolved coordinates/unknown reasons, and findings; read-only report exits `0`, missing target exits `1`.
    - Tests: `DependencyReportBuilderTest` (5: generated project resolution/no findings, duplicates/conflicts/missing alias/unresolved notations, missing catalog, duplicate/invalid catalog entries, multi-module report), `DependenciesReportServiceTest` (2: read-only tree-hash unchanged, missing target), `DepsCommandTest` (4: report output, findings output, missing target exit `1`, help). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 92 tests, 0 failures.
  - **Note:** Read-only only; add/remove/update modifications are tracked in `ACLI-027`. No target builds executed; no files or caches modified.

- [x] **ACLI-027 — Implement safe dependency and Version Catalog modifications (`acli deps add/remove/update`)**
  - **Evidence:**
    - `core/domain/DependencyChanges.kt`: `PlannedEdit`, `DependencyChangePlan` (summary), `DependencyEditConflictException`, `InvalidDependencyInputException`.
    - `core/common/ProjectFileEditor.kt`: `AtomicFileWriter`/`DefaultAtomicFileWriter` (temp file + atomic move), conflict check against original/new content, apply and restore with rollback of earlier writes when a later write fails.
    - `engines/dependency/DependencyEditPlanner.kt`: line-oriented edit planner preserving line endings/comments: literal `add` (inserts into dependencies block or appends one; refuses duplicates, single-line/multiple blocks), `remove` (exact single-line literal; refuses missing/multiple), `update` (replaces version in single literal declaration; refuses missing/multiple/unchanged), catalog `add` (inline library entry; refuses duplicate alias/module and malformed syntax), catalog `update` (inline `version` or `version.ref` in `[versions]`; refuses versionless/missing/duplicate), catalog `remove`; input validation for coordinates/configurations/aliases/versions (rejects dynamic versions).
    - `core/application/DependencyEditService.kt`: computes plan before write, `dryRun` writes nothing, applies via `ProjectFileEditor` (maps conflicts/IO), `validate` runs `BuildValidator` and restores edits on `FAILED` (`rolledBack=true`, `applied=false`); `PASSED`/`NOT RUN` keep edits.
    - `cli/DepsEditCommands.kt` + `DepsCommand.kt` wired into `AcliCommand`: `deps add/remove/update`, `deps catalog add/update/remove` options (`--module`, `--configuration`, `--path`, `--dry-run`, `--validate`, `--alias`/`--version`), preview/apply/rollback/validation output, exit codes (`1` conflict/validation failure, `2` invalid input).
    - Tests: `ProjectFileEditorTest` (3: apply/restore, changed-file conflict, rollback on partial write failure), `DependencyEditServiceTest` (8: literal add/update/remove, dry-run, duplicates/invalid inputs/missing module, new dependencies block + multi-module selector, catalog add/update/remove incl. `version.ref`, catalog duplicate/malformed/versionless refusals, validation failure rollback, PASSED/NOT RUN keep), `DepsEditCommandTest` (6: CLI literal/catalog flows, dry-run, conflict/usage exits, validation PASSED/FAILED rollback, help). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 109 tests, 0 failures.
  - **Note:** Supports single-line literal declarations and inline catalog entries (`version` or `version.ref`); unsupported forms are refused rather than rewritten. Catalog remove does not remove dependency usages referencing a removed alias. Validation is opt-in via `--validate`.

- [x] **ACLI-028 — Replace `doctor` placeholder with consolidated project diagnostics**
  - **Evidence:**
    - Removed placeholder `DoctorCommand` from `Main.kt`; added `core/application/DoctorService.kt` and `cli/DoctorCommand.kt`, wired into `AcliCommand`.
    - `DoctorService.diagnose` inspects once, rejects non-Android targets with `UnsupportedProjectException`, maps inspection diagnostics to `ValidationFinding`, includes `ValidateProjectService.validateSnapshot` findings (`config-invalid`, `config-mismatch`, compatibility rules), includes `DependencyReportBuilder` findings, deduplicates, and sorts by severity/ruleId/file/message. Read-only; local JDK/SDK installation is not probed.
    - `ValidateProjectService` refactored to expose internal `validateSnapshot(root, snapshot)` shared by validate/doctor.
    - `acli doctor [path]` prints summary counts and prioritized findings with evidence/remediation; exits `0` with no errors, `3` with blocking findings (stderr summary), `1` for missing/non-Android targets; help updated.
    - Tests: `DoctorServiceTest` (5: clean project, warning-only missing manifest, blocking compatibility error, consolidated inspection/config/dependency findings ordered by severity, non-Android/missing targets), `DoctorCommandTest` (6: clean exit `0`, warning exit `0`, blocking exit `3`, non-Android exit `1`, missing exit `1`, help). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 120 tests, 0 failures.
  - **Note:** No files are modified; diagnostics cover declared project facts only.

- [x] **ACLI-029 — Review and accept the code-generation technology decision (ADR-003)**
  - **Evidence:**
    - [ADR-003](docs/decisions/ADR-003-code-generation.md) updated to **Accepted — 2026-12-23**, amended by [ADR-004](docs/decisions/ADR-004-configuration-parsing.md): approved generation dependencies are `com.squareup:kotlinpoet:2.5.0` (Apache-2.0; POM declares `kotlin-stdlib` `2.5.0` runtime — verify resolution when added) and `com.github.spullara.mustache.java:compiler:0.9.14` (Apache-2.0; no runtime dependencies), both verified on Maven Central on 2026-12-23. Configuration input parsing is superseded by ADR-004; kotlinx.serialization and a YAML library are not approved.
    - Docs updated: `README.md` technology stack/documentation table, `docs/project.md` technology table, `docs/development/build-system.md` dependency declaration, `AGENTS.md` technology/dependency rules, `docs/decisions/ADR-001-cli-technology.md`, `docs/decisions/ADR-004-configuration-parsing.md`, `docs/specifications/cli-commands.md`, `docs/roadmap.md`, `TASK.md`.
    - No build, source, or configuration files were changed (`build.gradle.kts`, `gradle/libs.versions.toml`, `src/` untouched); no dependencies added.
  - **Note:** Follow-up for `ACLI-031`/`ACLI-032`: add approved libraries through the Version Catalog with build/test verification and check resolved `kotlin-stdlib` alignment.

- [x] **ACLI-030 — Define generation change-plan and safe source-edit boundary**
  - **Evidence:**
    - `core/domain/GenerationChanges.kt`: `GenerationChange` (`GenerationCreate`, `GenerationUpdate`, `GenerationDelete`), `GenerationChangePlan` with deterministic `preview()` lines (`create`/`update`/`delete <path>: <description>`), `GenerationConflictException`.
    - `engines/generator/GenerationPlanBuilder.kt`: declarative `GenerationOperation` (`CreateFile`, `ReplaceText`, `InsertBefore`, `InsertAfter`, `DeleteFile`) and `GenerationPlanBuilder` producing deterministic plans; refuses existing create targets, missing files, non-regular targets, unreadable UTF-8 files, empty/missing/ambiguous anchors, identical replacements, empty inserted text, duplicate paths, and path escapes.
    - `core/common/GenerationPlanApplier.kt`: preflight conflict checks for all changes before writing (existing create target, missing/changed update/delete target), atomic writes via `AtomicFileWriter`, delete support, rollback of applied changes on write failure, and `restore` for post-validation rollback with post-state verification.
    - Tests: `GenerationPlanBuilderTest` (3: deterministic create/update/insert/delete plan + preview, conflict categories, unreadable/non-file targets), `GenerationPlanApplierTest` (6: apply/restore, preflight conflicts untouched, missing files, rollback on write failure, rollback of delete on failure, restore refusal after external change). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 129 tests, 0 failures.
  - **Note:** No CLI command uses this boundary yet; `ACLI-031` will build `acli generate` on top of it. No AGP on ACLI runtime.

- [x] **ACLI-031 — Implement `acli generate` with core feature and source templates**
  - **Evidence:**
    - `core/domain/GenerationChanges.kt`: added `InvalidGenerationInputException` for usage-level generation errors.
    - `core/application/GenerateFeatureService.kt`: `generateScreen(target, name, packageOverride, dryRun, validate)` inspects target, requires recognized Android project, loads valid `acli.yaml` as fallback (invalid config blocks), resolves language/UI/package from detected facts, rejects Java+Compose, builds `GenerationOperation`s, and applies through `GenerationPlanBuilder` + `GenerationPlanApplier`; supports `--dry-run` and optional `BuildValidator` validation with `restore` rollback on `FAILED`.
    - Templates: Kotlin Compose `ui/<Name>Screen.kt` composable; Kotlin/Java XML `res/layout/<snake>.xml` + `ui/<Name>Activity.kt|java` + manifest `<activity>` insertion before `</application>`; package override supported while `R` import uses namespace.
    - `cli/GenerateCommand.kt` wired into `AcliCommand`: `acli generate screen <Name> [--path] [--package] [--dry-run] [--validate]`; prints preview/apply/rollback lines and validation status; exit codes `2` invalid input/unsupported combination, `1` conflicts/unsupported target/validation failure.
    - Tests: `GenerateFeatureServiceTest` (8: Compose determinism, Kotlin XML layout/activity/manifest, Java XML, package override + namespace R import, dry-run, conflicts/invalid inputs/non-Android/missing manifest/invalid config/Java+Compose, validation failure rollback, PASSED/NOT RUN keep), `GenerateCommandTest` (6: Compose CLI, dry-run, XML CLI, conflict/usage exits, validation reporting/rollback, help). Full suite on 2026-12-23: `gradlew.bat test --console=plain` -> 143 tests, 0 failures.
    - Real-build verification (JDK 21, `ANDROID_HOME=E:\Android`): generated `Home` Compose screen in Kotlin+Compose project, `Settings` XML screen in Kotlin+XML project, and `Profile` XML screen in Java+XML project each built with `gradlew.bat assembleDebug testDebugUnitTest --console=plain` -> `BUILD SUCCESSFUL`.
  - **Note:** Initial templates use deterministic Kotlin string builders; KotlinPoet/Mustache remain approved by ADR-003 for later structured generation and are not yet added. Integration templates are tracked in `ACLI-032`.

## Blocked Tasks

None.

Known dependencies between tasks:

- ACLI-003 depended on ACLI-014 (completed; ADR-001 Accepted).
- ACLI-004, ACLI-005, ACLI-006, and ACLI-010 are complete.
- ACLI-011 is complete with an observed successful workflow run.
- ACLI-006, ACLI-007, ACLI-009, ACLI-012, and ACLI-013 completed in parallel where they did not require the CLI runtime (all complete).
- ACLI-018 depends on ACLI-015, ACLI-016, and ACLI-017 (all complete). Phase 2 is complete.
- ACLI-019, ACLI-020, and ACLI-021 are complete (create slice). ACLI-022 is complete (`acli init`). ACLI-023 is complete (`acli create --validate`). Phase 3 is complete.
- Phase 4 tasks: ACLI-024–ACLI-028 are complete (`acli.yaml` loader/validator, `acli validate`, `acli deps` report + safe edits, `acli doctor`). Phase 4 is complete.
- Phase 5 tasks: ACLI-029 (ADR-003 accepted), ACLI-030 (generation change-plan/safe-edit boundary), ACLI-031 (`acli generate screen`), ACLI-032 (`acli generate integration`), and ACLI-033 (validation matrix/docs) are complete. Phase 5 is complete; no Phase 5 tasks remain pending.
- Phase 6 tasks: ACLI-034 (migration engine), ACLI-035 (multi-module diagnostics), ACLI-036 (CI/automation contract), and ACLI-037 (release engineering) are complete. Phase 6 is complete; all planned tasks (`ACLI-001`–`ACLI-037`) are complete.

## Next Milestones

1. **CLI runtime bootstrapped** — ACLI-014 (ADR-001 reviewed and the CLI dependency list approved) and ACLI-003 complete; real ACLI entry point builds via the wrapper. (Reached.)
2. **Discoverable CLI** — ACLI-004 and ACLI-005 complete; `acli --help` and `acli --version` work with automated tests. (Reached.)
3. **First automated tests executing** — ACLI-006 complete; the test task runs and passes through the Gradle Wrapper (no longer `NO-SOURCE`). (Reached: 4 tests pass.)
4. **CI build and test** — ACLI-011 complete; every push and pull request is built and tested automatically. (Reached: run https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 succeeded.)
5. **Read-only project inspection** — ACLI-015, ACLI-016, and ACLI-017 complete; `acli inspect` reports project facts from fixtures and the repository. (Reached.)
6. **Phase 2 exit** — ACLI-018 complete; dependencies and diagnostics reported, representative fixtures verified. (Reached.)
7. **First project creation** — ACLI-019–ACLI-021 complete; `acli create` generates realistic Android projects for supported combinations. (Reached; templates verified by real builds.)
8. **Phase 3 exit** — ACLI-022 (`acli init`) and ACLI-023 (post-create validation reporting) complete; generated projects build-verified. (Reached.)
9. **Phase 4 exit** — ACLI-024–ACLI-028 complete (`acli.yaml` loader/validator, `acli validate`, `acli deps` report + safe edits, `acli doctor`). (Reached.)
10. **Phase 5 exit — Code Generation** — ACLI-029–ACLI-033 complete (ADR-003 accepted; generation change-plan boundary; `acli generate screen`; `acli generate integration` for Room/DataStore/Retrofit/Ktor/Hilt/Koin; validation matrix and documentation). (Reached.)
11. **Phase 6 exit — Advanced Engineering** — ACLI-034–ACLI-037 complete (migration engine, advanced multi-module diagnostics, CI/automation contract, and release engineering with Apache-2.0 license, reproducible distribution, checksums, and tag-driven release workflow); v1.0.0 published 2026-12-23 UTC. (Reached.)
12. **Phase 7 exit — Safe Remediation and Guided Selection (in progress)** — ACLI-038–ACLI-044: deterministic `doctor --fix` remediation catalogue with dry-run preview, conflict checks, rollback, post-apply validation, tests, and documentation, plus guided selection/reconfiguration (database, networking, DI, state management) with safe re-run changes and non-interactive parity. (`ACLI-038`–`ACLI-042` complete 2026-12-25; `ACLI-043`–`ACLI-044` not started.)

Each milestone is reached only when the corresponding tasks are checked in "Completed Tasks" with recorded evidence.
