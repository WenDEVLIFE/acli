# Roadmap

> **Status: strategic plan.** Phases 1–10 are complete (all planned tasks `ACLI-001`–`ACLI-054` implemented); **Phase 9 (Firebase, Supabase, and Backend Support) is complete and verified** (`ACLI-048`–`ACLI-050`, 2026-12-27; [specifications/backend-options.md](specifications/backend-options.md)). The completed phases cover foundation, inspection, creation, engineering features, code generation, advanced engineering (versioned migrations, multi-module diagnostics, CI/automation contract, and Apache-2.0 release engineering with reproducible artifacts), Safe Remediation and Guided Selection (`ACLI-038`–`ACLI-044`), Extended State Management Options (`ACLI-045`–`ACLI-047`), and Firebase/Supabase Backend Support (`ACLI-048`–`ACLI-050`), and Gradle Plugin and Distribution (`ACLI-051`–`ACLI-054`). **v1.1.0** is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.1.0 (first release v1.0.0, 2026-12-23 UTC).

This roadmap describes **strategic phases, outcomes, and exit criteria**. It intentionally avoids schedules, dates, and version numbers — those will be decided when each phase starts. Concrete tasks, task IDs, and progress evidence live in [TASK.md](../TASK.md); requirement statements live in [docs/requirements.md](requirements.md).

## Phase overview

| Phase | Theme | Status |
| --- | --- | --- |
| Phase 1 | Foundation (complete; CLI runtime, help/version, tests, Version Catalog, conventions, CI) | **Implemented** |
| Phase 2 | Project Inspection (complete; read-only `acli inspect` with facts, dependencies, diagnostics) | **Implemented** |
| Phase 3 | Project Creation (complete; `acli create` with optional `--validate`, `acli init`) | **Implemented** |
| Phase 4 | Engineering Features (complete; `acli.yaml` loader, `acli validate`, `acli deps` report + safe edits, `acli doctor`) | **Implemented** |
| Phase 5 | Code Generation (complete; ADR-003 accepted, change-plan boundary, `acli generate screen`, `acli generate integration`, validation matrix/docs) | **Implemented** |
| Phase 6 | Advanced Engineering (complete; migrations, multi-module diagnostics, CI/automation contract, Apache-2.0 release engineering) | **Implemented** |
| Phase 7 | Safe Remediation and Guided Selection (complete; deterministic `doctor --fix` remediation catalogue, guided selection/reconfiguration for database, networking, DI, state management, schema v3, safe re-run changes) | **Implemented** |
| Phase 8 | Extended State Management Options (complete; catalogue v2 adds Orbit MVI, Molecule, and Ballast beyond `viewmodel`; Circuit rejected; MVIKotlin, Mavericks, and Decompose deferred; automated tests, PTY smoke, docs/matrix, and Windows real builds verified; macOS real builds for catalogue v2 not executed) | **Implemented** |
| Phase 9 | Firebase, Supabase, and Backend Support (complete; catalogue v3 `backend` group `none`/`firebase`/`supabase`, schema v4 + `config-v3-to-v4-backend`, zero-secret config, tests/PTY/docs and Windows real builds verified; macOS backend real builds not executed) | **Implemented** |
| Phase 10 | Gradle Plugin and Distribution (complete; multi-module split, plugin tasks/extension, publishing config/runbook, TestKit and macOS/Linux consumer verification; actual Portal/Central upload requires owner secrets) | **Implemented** |

A phase is complete only when its exit criteria are met and the corresponding work is recorded with evidence in [TASK.md](../TASK.md). Phases may overlap at their edges, but each phase builds on the previous one.

---

## Phase 1 — Foundation

**Status: Complete** (exit criteria met; CI run https://github.com/WenDEVLIFE/acli/actions/runs/51085100347 succeeded)

**Outcome:** ACLI exists as a real, tested, buildable CLI skeleton that users can invoke for help and version information, with the engineering infrastructure needed for later phases.

**Done in the repository:**

- Kotlin/JVM Gradle project scaffold (`build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`) and Gradle Wrapper `9.3.0`.
- JVM toolchain 21 configuration with the Foojay toolchain resolver.
- Version Catalog (`gradle/libs.versions.toml`) centralizing Kotlin, Clikt, Mordant, and `kotlin-test` versions (`ACLI-010`).
- CLI runtime bootstrap: Clikt `5.2.1`, Mordant `3.1.1`, Gradle `application` plugin, and the real ACLI entry point (`AcliCommand`) replacing the template.
- Working `acli --help`, `acli -h`, and `acli --version`, covered by automated tests (`ACLI-004`, `ACLI-005`).
- Initial test infrastructure with 4 CLI tests executing via the Gradle Wrapper (`ACLI-006`).
- Command/application architecture, logging/output conventions, error/exit-code conventions, and the Phase 2 detection catalogue (`ACLI-007`, `ACLI-009`, `ACLI-012`, `ACLI-013`).

**Delivered in this phase:**

- Continuous integration (`ACLI-011`): `.github/workflows/ci.yml` runs the wrapper test and build tasks on Java 21 and fails on `NO-SOURCE`; first successful run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347.

**Exit criteria:**

- The project builds through the Gradle Wrapper and produces a runnable ACLI CLI entry point.
- Help and version output are available and covered by automated tests.
- Running the test task executes tests (no longer `NO-SOURCE`) and the tests pass through the wrapper.
- CI builds and tests changes automatically.
- The repository no longer presents the template `Main.kt` as the application entry point.

---

## Phase 2 — Project Inspection

**Status: Complete** — read-only inspection engine, `acli inspect` command, dependency reporting, and diagnostics implemented (`ACLI-015`–`ACLI-018`).

**Delivered:**

- Read-only static detection of Android project presence, modules, Gradle wrapper version, AGP/Kotlin plugin versions (including Version Catalog aliases), Version Catalog entries, Kotlin/Java source presence, Compose/XML signals, manifest presence, `applicationId`, `namespace`, and SDK levels, with detected/unknown classification and sources.
- Declared dependency extraction per module (literal coordinates, `platform(...)`/`enforcedPlatform(...)`, `project(...)`, `kotlin(...)`, Version Catalog aliases), with dynamic/non-literal notations reported as unknown.
- Basic diagnostics (errors/warnings with evidence and remediation) for missing Gradle setup/wrapper/manifest/module files, versionless or conflicting plugin declarations, conflicting module configuration, and non-Gradle targets.
- `acli inspect [path]` command and 17 automated tests covering single-module, multi-module, partial, non-Android, dependency, diagnostics, read-only, and failure fixtures.

**Outcome:** ACLI can understand an existing native Android project without modifying it: detect what kind of project it is and report its structure, toolchain, and dependencies.

**Intended scope:**

- Android project detection (Gradle-based native Android projects) and clear handling of non-Android or ambiguous directories.
- Gradle inspection: settings and build scripts, included modules, Gradle Wrapper version, plugins (including AGP and Kotlin), Version Catalogs, and properties relevant to the toolchain.
- Language and UI detection: Kotlin and/or Java source sets, Jetpack Compose and/or XML Views signals.
- Manifests, application ID, namespaces, and module layout where discoverable.
- Basic diagnostics that report missing, inconsistent, or suspicious configuration without changing it.
- Read-only inspection output suitable for both humans and scripts.

**Exit criteria:**

- `acli inspect` (and the related diagnostics surface) reports reliable project facts on representative Kotlin/Java, Compose/XML, single- and multi-module fixtures.
- Inspection never modifies the target project and does not require AGP on the ACLI runtime.
- Findings distinguish detected facts from inferred or unknown values.
- Automated tests cover detection on positive, negative, and partial project fixtures.

---

## Phase 3 — Project Creation

**Status: Complete** — `acli create` (with optional `--validate`) implemented and verified with real builds (`ACLI-019`–`ACLI-021`, `ACLI-023`); `acli init` implemented (`ACLI-022`).

**Delivered:**

- Project-creation domain model, conflict-checked safe-write boundary with atomic file moves, and `CreateProjectService` validation.
- Deterministic Android project templates for Kotlin+Compose, Kotlin+XML, and Java+XML using Gradle Kotlin DSL, Version Catalog, and Gradle wrapper (`9.6.0`); `acli create` CLI with `--dry-run`, conflict refusal, and optional `--validate`.
- Post-create build validation through the generated project's own wrapper (`assembleDebug testDebugUnitTest`), with timeout, Android SDK prerequisite check, and honest PASSED/FAILED/NOT RUN reporting.
- `acli init` generating `acli.yaml` from inspection facts with overrides, refusal of non-Android targets, and explicit `--force` overwrite.
- Real-build verification of generated projects (`assembleDebug` + `testDebugUnitTest`) for all three supported combinations; 53 automated tests.

**Outcome:** ACLI can create new native Android projects and initialize ACLI configuration in existing projects using maintained templates.

**Intended scope:**

- `acli create` for new Android projects with Kotlin or Java and Jetpack Compose or XML Views.
- `acli init` to add ACLI project configuration (`acli.yaml`, proposed) to an existing Android project without disturbing user files.
- Maintained project templates using Gradle Kotlin DSL and Version Catalogs.
- Build validation of generated projects using their own Gradle Wrapper where feasible, with honest reporting when validation cannot run.
- Safe handling of existing directories and conflicts: never silently overwrite user files.

**Exit criteria:**

- Generated projects for each supported language/UI combination are produced deterministically and are validated with real builds/tests where feasible.
- Existing projects can be initialized with ACLI configuration, with conflicts detected and reported rather than overwritten.
- Template inputs and generated output are covered by automated tests.
- Command help, exit codes, and error messages follow the conventions established in Phase 1.

---

## Phase 4 — Engineering Features

**Status: Complete** — `acli.yaml` loader/validator (`ACLI-024`), `acli validate` (`ACLI-025`), `acli deps` report (`ACLI-026`), safe dependency/catalog edits (`ACLI-027`), and consolidated `acli doctor` diagnostics (`ACLI-028`) implemented.

**Delivered:**

- `acli.yaml` schema-v1 read-only loader/validator with field-path errors and strict dependency-free parsing (`ACLI-024`, [ADR-004](decisions/ADR-004-configuration-parsing.md)); consistency comparison against detected project facts.
- `acli validate [path]` with the versioned declarative catalogue `acli-compatibility-rules/1` ([compatibility-rules.md](specifications/compatibility-rules.md)), JDK target detection, `acli.yaml` config-invalid/mismatch findings, informational unknown/uncovered findings, and exit code `3` for blocking findings.
- Read-only `acli deps [path]` report with Version Catalog entries, per-module dependencies, and findings for duplicates, conflicting versions, missing aliases/catalog, unresolved notations, and duplicate/invalid catalog entries.
- Safe `acli deps add/remove/update` and `acli deps catalog add/update/remove` edits with plan/dry-run preview, conflict/duplicate refusal, atomic file replacement, optional wrapper validation, and rollback on failed validation.
- `acli doctor [path]` consolidating inspection diagnostics, configuration findings, compatibility rules, and dependency findings into prioritized read-only diagnostics with exit code `3` for blocking findings; 120 automated tests total.

**Outcome:** ACLI becomes useful for ongoing engineering of existing projects: managing dependencies and Version Catalogs, validating compatibility, and diagnosing project health.

**Intended scope:**

- Dependency management: inspect, add, remove, and update dependencies in managed projects.
- Gradle Version Catalog support: read and safely edit `libs.versions.toml` and related build declarations.
- Compatibility validation for Kotlin, JDK, Gradle, AGP, and Android SDK versions against explicit, versioned rules.
- Project health diagnostics that consolidate configuration, compatibility, and dependency findings with actionable remediation.
- Safe modification workflow: plan, preview, conflict detection, apply, validate.

**Exit criteria:**

- Dependency and Version Catalog changes are planned before writing, never overwrite conflicts silently, and are validated after applying.
- Compatibility findings identify the evidence (file and value), severity, and suggested remediation; ACLI does not blindly rewrite versions.
- Diagnostics run read-only and provide clear, consistent output and exit codes.
- Automated tests cover change planning, conflict handling, validation rules, and output.

---

## Phase 5 — Code Generation

**Status: Complete** — ADR-003 accepted (`ACLI-029`), generation change-plan boundary (`ACLI-030`), `acli generate screen` (`ACLI-031`), `acli generate integration` (`ACLI-032`), and the generated-project validation matrix and documentation (`ACLI-033`) delivered.

**Delivered:**

- ADR-003 accepted for KotlinPoet `2.5.0` and Mustache compiler `0.9.14` (not yet added; current templates use deterministic string builders; configuration parsing per ADR-004).
- Deterministic generation change plans (create/update/delete + preview), anchor-based text edits with conflict refusal (including sequential multi-edit composition per file), and safe apply/restore with preflight checks, atomic writes, and rollback (`ACLI-030`).
- `acli generate screen <Name>` for Kotlin Compose screens and Kotlin/Java XML layout + Activity + manifest registration, with `--dry-run`, conflict refusal, optional wrapper validation/rollback, and real-build verification of generated features (`ACLI-031`).
- `acli generate integration <name>` for Room, DataStore, Retrofit, Ktor, Hilt, and Koin (Kotlin projects), adding Version Catalog entries, app module plugins/dependencies, deterministic sources, and Hilt manifest registration through the same safe plan, with conflict refusal, shared KSP reuse, `--dry-run`, optional wrapper validation/rollback, and real-build verification of all six integrations (`ACLI-032`).
- Full generation matrix tests (`GenerationMatrixTest`), real-build validation results for 3 screen and 12 integration combinations, and the catalogue/limitations documentation in [generation-matrix.md](specifications/generation-matrix.md) (`ACLI-033`); 165 automated tests at Phase 5 exit (189 current).

**Remaining:** none for Phase 5.

**Outcome:** ACLI can generate Android features and source code into existing projects while respecting each project's language, UI toolkit, and conventions.

**Intended scope:**

- Feature and source generation (`acli generate`) for Kotlin and Java projects, Jetpack Compose and XML Views.
- Architecture templates and integration-aware generation for common Android building blocks, aligned with the proposed integrations in [docs/architecture.md](architecture.md).
- Structured Kotlin generation with KotlinPoet where appropriate and template-driven generation with Mustache for other files (approved by [ADR-003](decisions/ADR-003-code-generation.md), Accepted; dependencies not yet added).
- Safe modification of existing files: targeted edits, conflict detection, preview, no silent overwrites.
- Validation of generated code and modified projects through actual builds/tests where feasible.

**Exit criteria:**

- Generation produces deterministic, conflict-aware changes for the supported language/UI combinations.
- Existing user code is preserved; conflicts stop or require explicit user decisions.
- Generated features compile and pass generated tests in real project builds where feasible.
- Templates and generators are covered by automated tests, including failure and conflict cases.

---

## Phase 6 — Advanced Engineering

**Status: Complete** — the versioned `acli.yaml` migration engine and `acli migrate` command (`ACLI-034`), read-only multi-module diagnostics (`ACLI-035`), the CI/automation contract (`ACLI-036`), and release/licensing engineering (`ACLI-037`) are implemented.

**Delivered:**

- Schema version 2 for `acli.yaml` (required `project.namespace`, with versions 1 and 2 readable by the loader and `acli init` writing version 2).
- `acli migrate [path] [--dry-run] [--list]` with versioned contiguous migration steps (`config-v1-to-v2-namespace`), safe change-plan application, pre-migration backup (`acli.yaml.v<from>.bak`), post-apply validation, rollback on failure, refusal of newer/unknown versions without changes, and idempotent no-op handling for current files (`ACLI-034`).
- Read-only multi-module diagnostics: cross-module namespace, SDK/JDK, plugin-version, and dependency-version consistency findings with module-scoped evidence and severities, deterministic ordering, partial-fixture safety, source-scan performance safeguard, 40-module performance budget, and catalogue in [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md) (`ACLI-035`).
- Non-interactive CLI automation contract: `--json` on every command/subcommand (compact deterministic schema-version-1 output on stdout, errors on stderr, human output unchanged without the flag), normalized exit codes (Clikt usage errors `2`, unexpected exceptions `4`), stream separation, and a CI automation smoke step; documented in [cli-automation.md](specifications/cli-automation.md) (`ACLI-036`).
- Release engineering: Apache-2.0 `LICENSE`/`NOTICE` included in distributions, SemVer/tag governance (`-PreleaseVersion`, immutable `v*` tags), reproducible `zip`/`tar` archives with `SHA256SUMS` via `releaseArtifacts`, tag-driven `.github/workflows/release.yml` with least-privilege publishing, Linux CI release smoke, local Windows launcher/checksum verification, and rollback/security guidance in [release.md](development/release.md) and [ADR-005](decisions/ADR-005-release-licensing.md) (`ACLI-037`).

**Remaining:** none for Phase 6. `v1.0.0` is published (2026-12-23 UTC); future releases use new immutable `v<semantic-version>` tags.

**Outcome:** ACLI supports long-term project evolution and team workflows: migrations, deeper diagnostics, CI usage, and distribution.

**Intended scope:**

- Migration support for evolving project configurations, with versioned, previewable, validated steps.
- Advanced diagnostics and maintenance workflows across larger and multi-module projects.
- CI-oriented integration: non-interactive operation, stable output and exit codes, and automation-friendly reporting.
- Packaging, release, and distribution of the CLI.
- Establishing project licensing and release governance before any public release.

**Exit criteria:**

- Migrations are versioned, previewable, safe to re-run where feasible, and validated after application.
- ACLI behaves predictably in non-interactive CI environments across supported operating systems.
- Release artifacts are produced from a documented, reproducible process, with licensing in place.

---

## Phase 7 — Safe Remediation and Guided Selection

**Status: Implemented and verified (`ACLI-038`–`ACLI-044`, 2026-12-25).** `acli doctor [path] --fix [--dry-run]` and `acli setup [path]` are implemented; view the verification matrices in [safe-remediation.md](specifications/safe-remediation.md) and [guided-setup.md](specifications/guided-setup.md).

**Delivered:**

- `acli doctor [path] --fix [--dry-run]` with `acli-remediation-catalogue/1`: deterministic supported `config-mismatch` scalar `acli.yaml` fixes, comment/quote/line-ending preservation, conflict refusal, atomic apply, byte-for-byte rollback, post-apply re-diagnosis, additive JSON `remediation` object, and explicit not-auto-fixable reporting (`ACLI-038`–`ACLI-041`).
- `acli setup [path]` with `acli-structure-catalogue/1`: guided/reconfigurable single-select `database`/`networking`/`di`/`stateManagement` (Room/DataStore, Retrofit/Ktor, Hilt/Koin, ViewModel+StateFlow), TTY prompts/confirm/cancel with explicit-flag non-interactive parity, cwd routing (existing/new-project/non-Android refusal), shared KSP/plugin reuse, safe unmodified-output removals and hand-edit conflict refusal, validation rollback, idempotent rerun, and deterministic JSON (`ACLI-042`–`ACLI-044`).
- `acli.yaml` schema version 3 with required `structure` block, loader support for versions 1/2/3, `config-v2-to-v3-structure` migration, and `acli init` v3 output (`ACLI-043`).
- Verification: 244 automated tests, 0 failures; real builds on Windows/JDK 21/Android SDK for new setup-generated projects and reconfigure switches with `--validate`, `doctor`/`validate` clean; docs/verification matrices in [safe-remediation.md](specifications/safe-remediation.md) and [guided-setup.md](specifications/guided-setup.md) (`ACLI-040`, `ACLI-044`).

**Remaining:** none for Phase 7.
**Outcome:** `doctor` findings can be converted into deterministic, safe fixes without weakening the read-only default or the explicit change boundary, and users can choose project structure options (database, networking, DI, state management) in one guided flow and re-run the CLI to change them safely.

**Finalized scope (2026-12-25):**

- **Remediation command/catalogue:** `acli doctor [path] --fix [--dry-run]`; default `doctor` remains read-only. Catalogue v1 auto-fixes only supported `config-mismatch` findings by aligning `acli.yaml` scalar fields to HIGH-confidence detected project facts (preserve comments/unrelated content; refuse unsafe/ambiguous edits); compatibility/dependency findings are not auto-fixed in v1.
- **Remediation safety/contract:** reuse `GenerationChangePlan`/`GenerationPlanApplier`; preflight conflicts, atomic writes, byte-for-byte restore on failure, post-apply re-diagnosis. Exit `0` when no blocking findings remain/no-op, `3` when blocking findings remain, `1` conflict/apply failure, `2` usage; `--json` adds a `remediation` object (additive, schema version `1`).
- **Guided setup entry point:** `acli setup [path]` (path defaults to cwd); no `create --interactive`. TTY-only interactive prompts; explicit automation flags: `--database <none|room|datastore>`, `--networking <none|retrofit|ktor>`, `--di <none|hilt|koin>`, `--state <none|viewmodel>` plus new-project inputs `--name`, `--package`, `--application-id`, `--language <kotlin|java>`, `--ui <compose|xml>`, and `--dry-run`, `--json`, `--validate`.
- **Selection catalogue v1 (`acli-structure-catalogue/1`):** single-select per group, defaults `none`: database = `none|room|datastore`; networking = `none|retrofit|ktor`; di = `none|hilt|koin`; stateManagement = `none|viewmodel`. `viewmodel` adds lifecycle ViewModel/StateFlow dependencies and a deterministic `AppViewModel` scaffold (Kotlin only). Structure options are Kotlin-only: existing Java Android projects are refused (`exit 2`) for reconfiguration; new Java+XML projects may be created only with all groups `none` (Java+Compose remains rejected).
- **Current-directory routing:** existing Android project at target/cwd -> guided reconfiguration; missing/empty directory -> create-new-project flow then guided selection; non-empty non-Android directory -> safe refusal (`exit 1`), no writes. Existing projects without `acli.yaml` may create `acli.yaml` v3 on apply after confirmation.
- **Persistence and re-run:** `acli.yaml` schema v3 adds required `structure:` block (`database`, `networking`, `di`, `stateManagement`); loader accepts versions 1/2/3; migration chain adds `config-v2-to-v3-structure` (all `none`); `acli init` writes v3; `acli setup` requires current schema (`acli migrate` first) or creates v3 when config is absent. Re-run loads current selections, diffs against selected state, applies only necessary changes through the change plan, removes only unmodified generated output, refuses hand-edited conflicts, writes nothing on cancellation/no-op, rolls back on validation failure, and is idempotent.
- **Guided automation contract:** `acli setup` exits `0` success/no-op/cancel, `1` conflict/apply/validation failure or unsafe target, `2` usage/unsupported non-TTY/unsupported project combination, `4` unexpected; non-TTY without explicit selection flags exits `2` with guidance (never prompts); `--json` emits a single JSON document.

**Exit criteria:**

- Default diagnostic commands remain read-only and deterministic; only catalogue-v1 deterministic `config-mismatch` fixes can be applied; unsupported/ambiguous findings are never guessed or silently skipped.
- Dry-run writes nothing; apply is conflict-safe, restores byte-for-byte on failure, and re-validation confirms findings are resolved.
- Guided selection produces deterministic output equivalent to explicit integration commands; current-directory routing works for existing project, new project, and non-Android directories; re-running safely changes structure without duplicates or silent overwrites; Java structure restrictions hold; non-interactive automation never prompts.
- Tests, docs, and TASK evidence are recorded; macOS and Windows behavior is verified where feasible.

---

## Phase 8 — Extended State Management Options

**Status: Complete — implemented and verified (`ACLI-045`–`ACLI-047`, 2026-12-25).** Extended state-management contract, scaffold shapes, and verification matrix: [specifications/state-management-options.md](specifications/state-management-options.md); guided setup contract: [specifications/guided-setup.md](specifications/guided-setup.md).

**Delivered:**

- Catalogue v2 (`acli-structure-catalogue/2`, documentation-only identifier): single-select `stateManagement` extends additively in schema v3 to `none`, `viewmodel`, `orbit` (Orbit MVI `12.0.1`), `molecule` (Molecule `2.3.0`), `ballast` (Ballast `5.1.0`; BSD-3-Clause); Circuit `0.40.0` rejected; MVIKotlin, Mavericks, and Decompose deferred (`ACLI-045`).
- Implementation in `StateManagementOption`, `StructureSetupPlanner`, `SetupService`, `SetupCommand`, and `AcliConfigLoader`: pinned catalog aliases/dependencies/scaffolds (`AppOrbitViewModel.kt`, `AppPresenter.kt`, `AppBallastViewModel.kt`), shared-dependency retention/release across switches, conflict refusal, rollback, idempotent reruns, molecule Kotlin+Compose-only restriction (exit `2`), schema-v3 persistence without a bump or migration (`ACLI-046`).
- Automated tests: 256 tests / 39 suites, 0 failures, including extended setup planning/reconfiguration/conflicts/rollback, CLI option/exit-code coverage, schema loader, and `--json` contract (`ACLI-046`–`ACLI-047`).
- PTY menu smoke extended in `.github/scripts/setup-menu-smoke.py` (`orbit` add and `orbit` → `molecule` switch flows); executed by CI (`.github/workflows/ci.yml`) and release verification (`.github/workflows/release.yml`) (`ACLI-046`–`ACLI-047`).
- Documentation and verification matrix updated: state-management contract, guided setup, project configuration, CLI commands/automation, README, AGENTS, development docs, TASK, and this roadmap (`ACLI-047`).
- Real-build verification (Windows/JDK 21/Android SDK `E:\Android`, `--validate` = `assembleDebug testDebugUnitTest`): each option alone (`viewmodel`, `orbit`, `molecule`, `ballast`), representative combinations (`Room+Retrofit+Hilt+orbit`, `DataStore+Ktor+Koin+molecule`, `Room+Ktor+Hilt+ballast`, `DataStore+Retrofit+Koin+viewmodel`), and the reconfiguration chain `viewmodel -> orbit -> molecule -> ballast -> none` all `Build validation: PASSED` with clean `doctor`/`validate`; molecule Kotlin+XML and invalid `--state` refused with exit `2` (`ACLI-046`–`ACLI-047`).
- Platform limitation: macOS real builds for catalogue v2 state-management options were not executed in this environment (Windows-only verification, following the Phase 7 precedent); no macOS results are claimed.

**Remaining:** none for Phase 8.

**Outcome:** `acli setup` offers a curated, versioned set of Compose state-management options beyond `none|viewmodel`, with the same deterministic generation, safe reconfiguration, and non-interactive guarantees as Phase 7. Catalogue v2 is additive in schema v3, single-select `stateManagement` order `none`, `viewmodel`, `orbit` (Orbit MVI `12.0.1`), `molecule` (Molecule `2.3.0`), `ballast` (Ballast `5.1.0`); Circuit `0.40.0` rejected; MVIKotlin, Mavericks, and Decompose deferred.

**Finalized scope (2026-12-25):**

- Versioned extended state-management catalogue with candidate evaluation (license, maintenance, Compose/KMP support, baseline version compatibility), pinned versions, generated files/dependencies, shared-dependency reuse, conflicts, and explicit rejected candidates with reasons.
- Schema/loader/migration decision: additive enum in schema v3 (no schema bump and no `acli migrate` step).
- Implementation in the guided `acli setup` interactive menu and `--state` flags, including switching/removing options safely, hand-edit conflict refusal, rollback, idempotence, and JSON/non-interactive parity.
- Tests, PTY menu smoke extension, docs, and real-build verification on Windows (macOS real builds not executed in this environment).

**Exit criteria (all met):**

- Only validated state-management options are offered, with pinned versions/licenses and deterministic generation specs; existing `viewmodel` behavior remains unchanged.
- Each supported option (and representative combinations with database/networking/DI) builds and passes `--validate`; reconfiguration add/change/remove is safe and idempotent.
- Non-interactive automation remains unchanged (`--json` single document, no prompts, documented exit codes); the extended PTY menu smoke is wired into CI/release.
- Tests, docs, and TASK evidence are recorded after observed verification; macOS real builds for catalogue v2 are recorded as not executed.

---

## Phase 9 — Firebase, Supabase, and Backend Support

**Status: Complete (`ACLI-048`–`ACLI-050`, 2026-12-27) — implemented and verified.** The catalogue, scaffold shapes, zero-secret contract, and verification matrix are in [specifications/backend-options.md](specifications/backend-options.md); guided setup contract: [specifications/guided-setup.md](specifications/guided-setup.md).

**Delivered:**

- Contract (`ACLI-048`, 2026-12-25): catalogue v3 (`acli-structure-catalogue/3`) appends single-select `backend` (`none`, `firebase`, `supabase`) after `stateManagement`; schema v4 (`structure.backend` required, migration `config-v3-to-v4-backend`, `acli init` writes v4, `acli setup` requires v4); pinned Firebase Android BoM `35.3.0` (`firebase-auth` `25.0.0`, `firebase-firestore` `27.3.0`), Google Services plugin `4.6.0` with `missingGoogleServicesStrategy = WARN`; Supabase `supabase-kt` `3.8.0`, Ktor `3.5.4` engine reuse, serialization plugin `2.4.10`, desugaring `2.1.5`; zero-secret configuration and client + sample repository scaffolds. (`supabase-kt 3.9.0` deferred, `4.0.0-alpha-2` rejected, Firebase Storage deferred, Crashlytics/Analytics/Performance out of scope, other database/backend providers deferred out of Phase 9.)
- Implementation (`ACLI-049`, 2026-12-27): schema/loader/migration v4 (`ConfigSchema.VERSION_4 = 4`, supported 1–4; v3 rejects `backend`; v4 requires 5-field `structure`; chain `v1 -> v2 -> v3 -> v4`; backup `acli.yaml.v3.bak`), `StructureSetupPlanner` provider specs/build edits/scaffolds/shared Ktor reuse, `SetupService` zero-secret guidance (`app/google-services.json`, `local.properties` `supabase.url`/`supabase.anonKey`) without writing credentials, `SetupCommand` `--backend` and prompt `Backend (none, firebase, supabase)`, JSON `selections.backend`/`currentSelections.backend`; safe add/switch/remove, conflicts, byte-for-byte rollback, idempotent reruns.
- Tests and PTY smoke (`ACLI-050`): automated suite `275 tests, 39 suites, 0 failures/errors/skipped` (independently re-verified 2026-12-27); `.github/scripts/setup-menu-smoke.py` adds Firebase add, `firebase -> supabase` switch, and backend remove to `none`; CI run `52102899112` (commits `e1fa5f6` + `6c953e5`) passed `CLI automation smoke` (init expects `version: 4`), `CLI interactive setup menu smoke (PTY)`, and `Release artifact smoke (Linux)`.
- Real-build verification (`ACLI-049`/`ACLI-050`, Windows/JDK 21, Android SDK `E:\Android`, installed `acli.bat`, `--validate` = `assembleDebug testDebugUnitTest`): Firebase Compose without `app/google-services.json`, Supabase Compose without `local.properties`, Supabase Kotlin+XML, Firebase Kotlin+XML, `room + retrofit + hilt + orbit + firebase`, `datastore + ktor + koin + viewmodel + supabase` (single `ktor-client-okhttp` entry) all `Build validation: PASSED` with clean `doctor`/`validate` and no credential files; existing-project chain `networking=ktor` + `state=orbit` with `backend=firebase` -> `backend=supabase` -> `backend=none` each PASSED with clean diagnostics, shared Ktor retained once, Supabase edits removed on `none`, `acli.yaml` v4 updates, and no-op rerun; manual roundtrip restored `app/build.gradle.kts` and `gradle/libs.versions.toml` byte-equal. The Firebase WARN strategy holds with AGP `9.5.3` — no preflight fallback needed.
- Docs closeout: `docs/specifications/backend-options.md` (status, implemented details, verification matrix), `guided-setup.md`, `project-configuration.md`, `cli-commands.md`, `cli-automation.md`, `README.md`, `AGENTS.md`, `TASK.md`, `docs/roadmap.md`, `docs/architecture.md`, `docs/project.md`, `docs/requirements.md`, `docs/development/{testing,build-system,release,setup}.md`, `docs/decisions/ADR-004-configuration-parsing.md`, `docs/specifications/android-project-detection.md`.
- Platform limitation: macOS real builds for backend options were not executed in this environment (Windows-only; Phase 7/8 precedent); automated tests and the PTY smoke run on Linux CI. No macOS build results are claimed.

**Remaining:** none for Phase 9.

**Contract summary (`ACLI-048`, 2026-12-25):** catalogue v3 (`acli-structure-catalogue/3`, documentation-only) appends single-select `backend` (`none`, `firebase`, `supabase`) after `stateManagement` in schema version 4 (`structure.backend` required; migration `config-v3-to-v4-backend` adds `backend: none`; `acli init` writes v4; `acli setup` requires v4). Firebase (Firestore + Auth) uses Firebase Android BoM `35.3.0` (`firebase-auth` `25.0.0`, `firebase-firestore` `27.3.0`) and Google Services plugin `4.6.0` with `missingGoogleServicesStrategy = WARN` and user-supplied `app/google-services.json` (never generated/committed; preflight-refusal fallback gate if WARN fails with AGP `9.5.3`). Supabase pins `supabase-kt` `3.8.0` (MIT; `auth-kt`, `postgrest-kt`), Ktor `3.5.4` engine (shared with `networking=ktor` or added), Kotlin serialization plugin `2.4.10`, and core library desugaring `desugar_jdk_libs` `2.1.5` (docs `minSdk` floor 26 vs baseline 24), with URL + anon key read from gitignored `local.properties` (`supabase.url`, `supabase.anonKey`) into `BuildConfig` with empty defaults. Each provider generates two files under `data/backend/` (client/provider client + one sample repository). `supabase-kt 3.9.0` is deferred (Ktor `3.6.0`/OkHttp `5.5.0` `minCompileSdk=37`; stdlib `2.4.21` > baseline Kotlin `2.4.10`), `4.0.0-alpha-2` rejected, Firebase Storage deferred, Crashlytics/Analytics/Performance out of scope, and other database/backend providers out of Phase 9. Compatibility research (2026-12-25) is gated to mandatory `--validate` real builds in `ACLI-049`/`ACLI-050`; no Gradle builds were run for the contract.

**Outcome:** `acli setup` offers a single-select `backend` structure group (`none|firebase|supabase`) alongside `database`/`networking`/`di`/`stateManagement`, generating a client/provider client plus one sample repository/service scaffold per provider with zero-secret configuration. Local database options are unchanged; other database/backend options (for example SQLDelight, Realm, ObjectBox, or other providers) are evaluated later and are not in Phase 9.

**Decisions (user-approved 2026-12-25):**

- Scope: Firebase + Supabase first; other database/backend support (for example SQLDelight, Realm, ObjectBox, or other providers) is evaluated later and is not in Phase 9.
- Placement: new single-select `backend` structure group (`none|firebase|supabase`) alongside `database`/`networking`/`di`/`stateManagement` in guided setup; local database options unchanged.
- Config/secrets: zero-secret placeholders — ACLI never writes credentials. Firebase: user-supplied `google-services.json` with guidance/preflight validation (not generated or committed by ACLI). Supabase: project URL + anon key from gitignored `local.properties` mapped to `BuildConfig` placeholders (never in `acli.yaml`).
- Initial depth: client/provider client + one sample repository/service scaffold per provider (same single-file depth as Phase 8 state options).

**Task outcomes:**

- `ACLI-048` (complete 2026-12-25): Firebase/Supabase backend catalogue and compatibility contract — catalogue v3 (`acli-structure-catalogue/3`) with the `backend` group, pinned versions, generated files/dependencies/scaffolds, shared-dependency reuse, conflicts/removal/reconfiguration rules, schema v4 + `config-v3-to-v4-backend`, zero-secret configuration contract, real-build verification strategy/gate, and rejected candidates with reasons ([backend-options.md](specifications/backend-options.md)).
- `ACLI-049` (complete 2026-12-27): implementation across enum/loader/migration, `StructureSetupPlanner`, `SetupService`, and `SetupCommand` interactive prompt plus explicit `--backend` flag and `--json`; preflight/guidance for `google-services.json` and `local.properties`; safe add/switch/remove, conflicts, rollback, idempotence; real `--validate` build gate passed per the contract.
- `ACLI-050` (complete 2026-12-27): tests (unit/service/CLI/JSON/PTY smoke), docs (backend contract, guided setup, project configuration, CLI commands/automation, README/TASK/roadmap, development docs, ADR note), and real-build verification matrix on Windows with the macOS limitation recorded.

**Exit criteria (all met):**

- Only validated providers are offered, with pinned versions/licenses and deterministic generation specs; each supported provider generates a client/provider client plus one sample repository/service scaffold.
- `--validate` real builds pass for each supported backend option and representative combinations, per the contract's real-build verification strategy/gate.
- Zero secrets in configuration and generated projects: ACLI never writes credentials; `acli.yaml` contains no credentials; Firebase `google-services.json` stays user-supplied, and Supabase URL/anon key stay in gitignored `local.properties` mapped to `BuildConfig` placeholders.
- Reconfiguration add/switch/remove is safe and idempotent; hand-edit conflicts refuse; failed validation rolls back.
- Non-interactive JSON parity is preserved; the PTY smoke is extended as required; docs, TASK evidence, and platform limitations are recorded only after observed verification.

---

## Phase 10 — Gradle Plugin and Distribution

**Status: Implemented and verified (`ACLI-051`–`ACLI-054`, 2026-12-27).** Contract: [specifications/gradle-plugin.md](specifications/gradle-plugin.md); consumer usage, publishing runbook, and evidence: [development/gradle-plugin-release.md](../development/gradle-plugin-release.md).

**Delivered:** `acli-core`/`acli-cli`/`acli-gradle-plugin` multi-module build; `io.github.wendevlife.acli` Gradle plugin tasks (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`) with extension/properties, configuration-cache compatibility, dry-run, conflict/rollback/no-op behavior; `maven-publish` + POM metadata/sources/javadoc/signing, `com.gradle.plugin-publish` 2.2.1 (Portal) and NMCP 1.6.2 (Maven Central aggregation); local publish dry-run; secret-gated release publish job; TestKit coverage (284 tests total, 9 plugin functional tests) and consumer smoke script verified on macOS (ACLI-template and Android Studio AGP 9.3.0/Gradle 9.9.3 projects) and Linux CI (Ubuntu + Android SDK 36); docs/runbook recorded. Actual Portal/Central upload and Windows real builds remain unexecuted (no credentials / no Windows runner).

**Remaining:** none for Phase 10 (owner publish secrets required for the first real Portal/Central upload; Windows real build not executed).

**Outcome:** Existing Gradle/Android Studio projects can consume ACLI through their own Gradle wrapper via a published Gradle plugin (`./gradlew acliSetup ...`, `acliDoctorFix`, `acliValidate`, `acliMigrate`), with publishable core/CLI artifacts and a release pipeline that preserves the existing CLI, safety, non-interactive, and zero-secret contracts.

**Intended scope:**

- Contract for plugin id/coordinates/versioning, multi-module layout (`acli-core`, `acli-cli`, `acli-gradle-plugin`), task/extension/property surface, non-interactive/dry-run behavior, validation without nested `./gradlew`, configuration-cache requirements, and publishing channels/credentials ownership.
- Multi-module Gradle split preserving the existing `acli` distribution (`bin/acli`, `bin/acli.bat`, `lib/*.jar`), license/NOTICE, `-PreleaseVersion`, reproducibility, and checksums; `maven-publish` configuration for core/CLI.
- Plugin tasks mapped to the existing core services/planner/applier (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`) working on existing Android Studio Kotlin DSL/Version Catalog projects; Java/unsupported targets and conflicts fail with clear messages matching CLI semantics.
- Publishing pipeline (Gradle Plugin Portal, Maven Central/GitHub Packages as decided) via CI secrets and safe dry-run/local-repo mode, plus TestKit compatibility matrix across Gradle 9.x and AGP 9.3.0–9.5.3.
- Tests, docs (plugin usage/publishing runbook), and real-build verification on macOS, Windows, and Linux.

**Exit criteria:**

- Documented plugin surface and publishing contract are implemented; existing CLI behavior, distributions, checksums, and non-interactive/zero-secret contracts do not regress.
- An existing Android Studio-created Android project can apply the published plugin and safely reconfigure structure (`acliSetup ... --backend firebase/supabase`) through `./gradlew`, with dry-run preview, conflict refusal, rollback, idempotence, and no prompts or nested wrapper execution.
- Local/repository publishing smoke is reproducible; CI publishing is secret-gated/dry-run capable; TestKit and real-build verification pass on macOS (and Windows/Linux where feasible).
- Docs, release runbook, and TASK evidence are recorded only after observed verification.

---

## Sequencing and dependencies

```text
Phase 1 Foundation
   |
   v
Phase 2 Project Inspection ---------> Phase 4 Engineering Features
   |                                      |
   v                                      v
Phase 3 Project Creation             Phase 5 Code Generation
                                          |
                                          v
                                     Phase 6 Advanced Engineering
                                          |
                                          v
                                     Phase 7 Safe Remediation and Guided Selection
                                          |
                                          v
                                     Phase 8 Extended State Management Options
                                          |
                                          v
                                     Phase 9 Firebase, Supabase, and Backend Support (complete)
                                          |
                                          v
                                     Phase 10 Gradle Plugin and Distribution (complete)
```

- **Inspection precedes safe modification.** Dependency management, validation, generation, and migration depend on understanding the target project first.
- **Creation validates the generation pipeline early.** Project templates exercise the same planning, safe-write, and validation boundary used by later feature generation.
- **Engineering features precede code generation.** Generated code often needs dependency and compatibility handling; those capabilities are established first.
- **Migrations come last.** They depend on stable inspection, validation, and generation behavior.

## What this roadmap does not cover

- Dates, release versions, and staffing — to be decided per phase.
- Detailed command syntax, schemas, and compatibility matrices — maintained in [docs/specifications](specifications/cli-commands.md) and [docs/requirements.md](requirements.md).
- Individual tasks and their status — tracked in [TASK.md](../TASK.md).

## Related documents

- [docs/project.md](project.md) — product overview and scope
- [docs/requirements.md](requirements.md) — functional and non-functional requirements
- [TASK.md](../TASK.md) — operational task tracker
- [docs/architecture.md](architecture.md) — proposed architecture
