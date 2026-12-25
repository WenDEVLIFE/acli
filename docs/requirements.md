# Requirements

> **Status: Proposed.** No functional requirement is implemented yet. Every requirement in this document is a draft for review and is marked **Proposed**. Detailed behavior is specified in [docs/specifications](specifications/cli-commands.md); this file states *what* ACLI must do, concisely and testably.

## Status summary

| Category | Count | Implemented | Proposed |
| --- | --- | --- | --- |
| Functional requirements (`FR-*`) | 13 | 0 | 13 |
| Non-functional requirements (`NFR-*`) | 7 | 0 | 7 |

Some non-functional requirements have foundations in the repository (the Gradle Wrapper is pinned, the JVM toolchain is set, the Version Catalog is adopted, and 256 tests execute, including project inspection, multi-module diagnostics, creation, initialization, configuration parsing/migrations, compatibility validation, dependency reporting/editing, diagnostics, generation planning/feature/integration generation, generation matrix, automation contract/JSON, validation reporting, guided setup, and extended state-management tests), but most feature requirements are not implemented or verified yet.

## Functional requirements

| ID | Requirement | Status | Phase | Details |
| --- | --- | --- | --- | --- |
| FR-001 | **CLI usability.** ACLI shall expose an `acli` executable whose `--help` output lists available commands and whose command-level help describes purpose, arguments, and options. Invalid invocations shall produce a usage error on stderr and a non-zero usage exit code. | Proposed | 1 | [cli-commands.md](specifications/cli-commands.md) |
| FR-002 | **Version reporting.** `acli --version` shall print the ACLI version and exit successfully; the version shall come from a single source of truth. | Proposed | 1 | [cli-commands.md](specifications/cli-commands.md) |
| FR-003 | **Project creation.** ACLI shall create a new native Android project for Kotlin or Java and Jetpack Compose or XML Views from maintained templates, refusing to write into a non-empty conflicting target directory and producing deterministic output. | Proposed | 3 | [cli-commands.md](specifications/cli-commands.md), [android-support.md](specifications/android-support.md) |
| FR-004 | **Existing project initialization.** ACLI shall initialize its project configuration in an existing native Android project without modifying unrelated user files, and shall reject unsupported or invalid targets with an actionable message. | Proposed | 3 | [project-configuration.md](specifications/project-configuration.md) |
| FR-005 | **Project detection and inspection.** ACLI shall detect native Android projects and report, read-only, their modules, source language(s), UI toolkit signals, Gradle/AGP/Kotlin/JDK/SDK versions where declared, dependencies, and Version Catalog presence. Output shall distinguish detected facts from unknown or inferred values. | Proposed | 2 | Read-only inspection implemented (`ACLI-015`–`ACLI-018`); multi-module cross-module diagnostics added (`ACLI-035`, [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md)). See [android-support.md](specifications/android-support.md) |
| FR-006 | **Project diagnostics.** ACLI shall diagnose project and build configuration problems and report each finding with severity, evidence (file and value), and suggested remediation. Diagnostics shall be read-only unless the user invokes an explicit modifying command. | Proposed | 2, 4 | Inspection diagnostics implemented (`ACLI-015`–`ACLI-018`) and consolidated in `acli doctor` (`ACLI-028`); multi-module cross-module diagnostics implemented (`ACLI-035`, [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md)). See [cli-commands.md](specifications/cli-commands.md) |
| FR-007 | **Compatibility validation.** ACLI shall validate the project's declared Kotlin, JDK, Gradle, AGP, and Android SDK versions against explicit, versioned compatibility rules, reporting violations and suggested ranges without silently changing versions. | Proposed | 4 | [android-support.md](specifications/android-support.md) |
| FR-008 | **Dependency management.** ACLI shall inspect, add, remove, and update dependencies in managed projects, including Gradle Version Catalog (`libs.versions.toml`) entries, preserving unrelated declarations and refusing conflicting or duplicate entries. | Proposed | 4 | [cli-commands.md](specifications/cli-commands.md) |
| FR-009 | **Configuration management.** ACLI shall load and validate the proposed `acli.yaml` project configuration, apply documented defaults, report validation errors with field locations, and reject unsupported schema versions without modifying the file. It shall never store secrets. | Proposed | 3 | Schema v1/v2 loader/validator and read-only consistency checker implemented (`ACLI-024`); `acli migrate` upgrades v1 files to schema v2 with preview, backup, validation, and rollback (`ACLI-034`). See [project-configuration.md](specifications/project-configuration.md) |
| FR-010 | **Feature and source generation.** ACLI shall generate Android features and source code for Kotlin and Java projects with Jetpack Compose or XML Views, conforming to project conventions, deterministic in output, and conflict-checked before writing. | Proposed | 3, 5 | [cli-commands.md](specifications/cli-commands.md), [ADR-003](decisions/ADR-003-code-generation.md) |
| FR-011 | **Safe project modification.** Every modifying command shall compute a change plan before writing, refuse to silently overwrite conflicting files, support previewing planned changes, report what was applied, and provide a recovery path (backup or rollback) when validation fails. | Proposed | 2–6 | Change-plan/preview/atomic-apply/restore boundary implemented (`ACLI-030`) and used by generation, dependency edits, and `acli migrate` (backup + rollback on failed validation, `ACLI-034`). See [cli-commands.md](specifications/cli-commands.md), [architecture.md](architecture.md) |
| FR-012 | **Error reporting and exit codes.** ACLI shall report failures concisely on stderr with an actionable message, redact sensitive values, avoid stack traces by default, and return documented non-zero exit codes that distinguish usage errors from failed operations. | Proposed | 1 | Exit-code/stream boundary implemented and normalized (`ACLI-036`): usage `2`, operational `1`, blocking findings `3`, unexpected failures `4`; errors on stderr, JSON results on stdout; see [cli-automation.md](specifications/cli-automation.md) and [cli-commands.md](specifications/cli-commands.md). |
| FR-013 | **Existing project maintenance.** ACLI shall apply engineering changes (configuration, dependencies, generated features, and future migrations) to existing native Android projects through the safe-modification workflow, without requiring project recreation. | Proposed | 4–6 | Dependency edits (`ACLI-027`), generated screens/integrations (`ACLI-031`/`ACLI-032`), and configuration migrations (`ACLI-034`) are implemented through the safe modification boundary; broader project migrations remain planned. See [cli-commands.md](specifications/cli-commands.md), [roadmap.md](roadmap.md) |

## Non-functional requirements

| ID | Requirement | Status | Notes |
| --- | --- | --- | --- |
| NFR-001 | **Testability.** Engines and application services shall be testable without a terminal or network access using temporary project fixtures, and every new behavior shall be covered by deterministic automated tests run through the Gradle Wrapper. | Proposed | 256 tests execute: CLI help/version, inspection fixtures, multi-module diagnostics (clean/inconsistent/partial fixtures, cross-module namespace/SDK/JDK/plugin/dependency rules, module-scoped validation, large 40-module performance/determinism/read-only checks), generator/creation/init, wrapper validator prerequisites, `acli.yaml` loader/consistency (schema v1/v2/v3, including extended `stateManagement` ids), compatibility rules/validate, dependency report/edit service/CLI, file editor apply/conflict/rollback, safe-edit CLI coverage, consolidated doctor service/CLI, generation plan builder/applier coverage, generate feature service/CLI coverage, integration planner/service/CLI coverage (Room, DataStore, Retrofit, Ktor, Hilt, Koin, conflicts, dependency planning), cross-product generation matrix coverage, configuration migration engine/service/CLI coverage (single/multi-step, versions, conflicts, rollback, idempotency), guided setup/reconfiguration coverage (interactive input seam, catalogue v1/v2 structure options, schema-v3 persistence, conflicts, rollback, idempotence, molecule Kotlin+Compose restriction), and automation contract coverage (JSON determinism/validity, stdout/stderr separation, exit codes, non-interactive behavior). See [testing.md](development/testing.md). |
| NFR-002 | **Maintainability.** CLI, application services, engines, and integrations shall follow the boundaries in [architecture.md](architecture.md); command handlers shall contain no engineering logic, failures shall be explicit, and decisions shall be recorded in docs/ADRs. | Proposed | CLI/application/engine/domain boundaries implemented (`core/domain`, `core/common`, `core/configuration`, `core/application`, `engines/*`, `cli`); decisions recorded in ADR-001–ADR-005. |
| NFR-003 | **Extensibility.** A new command, engine capability, template set, or Android integration shall be addable through defined contracts without modifying unrelated areas or duplicating existing logic. | Proposed | Contracts and integration layout are proposed in [architecture.md](architecture.md). |
| NFR-004 | **Cross-platform CLI behavior.** ACLI shall run on Windows, macOS, and Linux on a supported JVM, handle native path and line-ending conventions, avoid shell-specific assumptions, and produce readable output in both ANSI terminals and non-interactive/CI streams. | Proposed | CLI verified on Windows and built/tested/smoke-tested on Linux CI (`ACLI-036`); `--json` output is plain deterministic UTF-8 with normalized `/` target paths and no ANSI styling; human output remains plain text. CI smoke uses no TTY/Android SDK. |
| NFR-005 | **Security and privacy.** ACLI shall keep project analysis local, never persist or log secrets, validate paths and external input against traversal and injection, and avoid network access unless a documented feature explicitly requires it. | Proposed | See [AGENTS.md](../AGENTS.md) and [project-configuration.md](specifications/project-configuration.md); release security guidance (tag-only builds, least-privilege workflow, no secrets in artifacts, checksum verification) in [release.md](development/release.md) and [ADR-005](decisions/ADR-005-release-licensing.md) (`ACLI-037`). |
| NFR-006 | **Reproducibility and determinism.** Builds shall use the pinned Gradle Wrapper and configured JVM toolchain; generation and inspection output shall be deterministic (stable ordering and formatting) for identical inputs. | Proposed | Pinned wrapper `9.3.0`, JVM toolchain 21, and `kotlin.code.style=official`; deterministic generation/inspection covered by the generation matrix and multi-module tests; release archives are reproducible (`preserveFileTimestamps=false`, `reproducibleFileOrder=true`) with `SHA256SUMS` and verified identical across two clean `1.0.0` builds (`ACLI-037`, [release.md](development/release.md)). |
| NFR-007 | **Bounded responsiveness.** External processes (such as a managed project's Gradle build) shall run with timeouts and clear progress/failure reporting; read-only inspection of a typical single-module project shall not require network access. | Proposed | Wrapper validation runs with a 600s timeout and honest reporting (`ACLI-023`); multi-module inspection performance budget recorded (40 modules / 400 source files, 15s test budget, ~52 ms measured; `ACLI-035`, [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md)). |

## Traceability to roadmap phases

The phases are defined in [docs/roadmap.md](roadmap.md).

| Roadmap phase | Primary requirements |
| --- | --- |
| Phase 1 — Foundation | FR-001, FR-002, FR-012; foundations for NFR-001, NFR-002, NFR-003, NFR-006 |
| Phase 2 — Project Inspection | FR-005, FR-006, FR-011 (read-only and planning groundwork), NFR-007 |
| Phase 3 — Project Creation | FR-003, FR-004, FR-009, FR-010 (project templates), FR-011 |
| Phase 4 — Engineering Features | FR-006, FR-007, FR-008, FR-011, FR-013 |
| Phase 5 — Code Generation | FR-010, FR-011, FR-013 |
| Phase 6 — Advanced Engineering | FR-011, FR-013, NFR-004 (CI usage), NFR-005, NFR-006 |

## Change process

- Requirements are **Proposed** until accepted and implemented; only mark one **Implemented** when code and tests demonstrate it and evidence is recorded in [TASK.md](../TASK.md).
- New or changed requirements need a corresponding update to the relevant specification and, where design is affected, an ADR in [docs/decisions](decisions/ADR-001-cli-technology.md).
- IDs are stable; do not reuse or renumber retired requirements.

## Related documents

- [docs/specifications/cli-commands.md](specifications/cli-commands.md)
- [docs/specifications/project-configuration.md](specifications/project-configuration.md)
- [docs/specifications/android-support.md](specifications/android-support.md)
- [docs/roadmap.md](roadmap.md)
- [docs/project.md](project.md)
