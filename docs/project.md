# Project Overview

> **Status:** Product direction is established. **Phases 1–9 are implemented** (`ACLI-001`–`ACLI-050`), including inspection, creation, engineering features, code generation, advanced engineering, safe remediation/guided selection, extended state-management options, and Firebase/Supabase backend support. See [README.md](../README.md) for verified facts and [docs/requirements.md](requirements.md) for requirement status.

## Overview

| Field | Value |
| --- | --- |
| Name | ACLI |
| Full name | Android Command Line Interface |
| Positioning | Android Project Engineering CLI |
| Tagline | Create. Configure. Engineer. Maintain. |
| Type | Command-line tool (license not yet chosen) |
| Runtime | Kotlin/JVM application (not an Android application) |
| Initial focus | Native Android projects using Gradle Kotlin DSL |

ACLI is a command-line tool for **engineering** native Android projects. It is not just a project generator: it is intended to create projects, initialize itself inside existing projects, inspect project structure and build configuration, diagnose problems, validate toolchain compatibility, manage dependencies and Version Catalogs, generate features and source code, and maintain projects over time.

## Problem statement

Native Android project work is fragmented across several tools and formats:

- New projects are created from IDE wizards or web-based generators that produce a starting point but are difficult to script or reproduce in a team workflow.
- Existing projects are inspected by reading many Gradle files, Version Catalogs, manifests, and wrapper properties by hand.
- Toolchain compatibility (Kotlin, JDK, Gradle, AGP, Android SDK) is a frequent source of build failures that is usually discovered only when the build runs.
- Adding dependencies, updating Version Catalogs, and adding features often involves repetitive edits across build scripts, source sets, and resource directories.
- Automation scripts are brittle, project-specific, and rarely validate their changes before or after writing files.

ACLI aims to make these engineering tasks explicit, repeatable, and safe from the command line.

## Vision and mission

**Vision.** A comprehensive Android project engineering tool that supports the Android project lifecycle — creation, inspection, configuration, validation, generation, and maintenance — from one consistent CLI.

**Mission.**

- Give developers a scriptable, cross-platform CLI for native Android project engineering.
- Understand an existing project before changing it.
- Provide sound, maintained starting points for Kotlin and Java projects with Jetpack Compose or XML Views.
- Surface configuration and compatibility problems with clear diagnostics and actionable remediation.
- Generate code that follows project conventions and is validated with real builds and tests.
- Apply modifications safely: preview, protect user files, and verify results.

## Goals and non-goals

### Goals

- Provide an intuitive, discoverable command surface with consistent help, version, output, and error behavior.
- Detect and inspect native Android projects, including modules, languages, UI toolkits, build configuration, and dependencies.
- Create new Android projects and initialize ACLI in existing ones.
- Validate Kotlin, JDK, Gradle, AGP, and Android SDK compatibility.
- Manage dependencies and Gradle Version Catalogs.
- Generate features and source code for Kotlin and Java, with Jetpack Compose and XML Views.
- Diagnose project and build configuration problems.
- Support maintenance tasks on existing projects with safe, validated modifications.
- Remain a well-tested, maintainable, extensible Kotlin/JVM codebase.

### Non-goals

- ACLI is **not** an Android application and does not use the Android Gradle Plugin at runtime.
- ACLI is **not** an IDE replacement or a full build system; Gradle remains responsible for building Android projects.
- ACLI does not aim to bootstrap the Android SDK, manage Android Studio installations, or replace Gradle's dependency resolution.
- ACLI does not target non-Android JVM, cross-platform, or hybrid app frameworks as managed project types in the current scope.
- ACLI is not a hosting service: analysis is local-first, and project contents are not uploaded.
- ACLI does not make destructive changes without explicit user intent.

## Target users

| User group | Needs ACLI can serve |
| --- | --- |
| Android application developers | Create consistent projects, add features, inspect configuration, and avoid repetitive file edits |
| Teams and tech leads | Standardize project structure, toolchain choices, and dependency setup across repositories |
| Build and tooling engineers | Diagnose Gradle/AGP/Kotlin/JDK compatibility problems and maintain Version Catalogs |
| DevOps and CI maintainers | Run project engineering checks and maintenance tasks from scripts and pipelines |
| Open-source maintainers and learners | Understand an Android project's structure and apply recommended project conventions |
| Tool authors and contributors | Extend ACLI with templates, engines, and Android integrations |

## Core capabilities

Phases 1–9 capabilities are **Implemented**: `acli inspect`, `acli validate`, `acli deps` (report and safe edits), `acli doctor` (including `--fix` safe remediation), `acli create`, `acli init`, `acli migrate`, `acli setup` (guided structure selection/reconfiguration, including catalogue v2 state management `orbit`, `molecule`, and `ballast` and catalogue v3 backend `none|firebase|supabase` with zero-secret configuration; `molecule` Kotlin+Compose only), `acli generate screen`, and `acli generate integration`, with the generation catalogue and validation matrix in [docs/specifications/generation-matrix.md](specifications/generation-matrix.md), remediation contract in [docs/specifications/safe-remediation.md](specifications/safe-remediation.md), setup contract/verification in [docs/specifications/guided-setup.md](specifications/guided-setup.md), extended state-management contract/verification in [docs/specifications/state-management-options.md](specifications/state-management-options.md), and backend contract/verification in [docs/specifications/backend-options.md](specifications/backend-options.md). Phase 6 is **complete**: `acli migrate` and `acli.yaml` schema version 4/migrations (`ACLI-034`, `ACLI-043`, `ACLI-049`, [project-configuration.md](specifications/project-configuration.md)), read-only multi-module diagnostics (`ACLI-035`, [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md)), the non-interactive/JSON automation contract (`ACLI-036`, [cli-automation.md](specifications/cli-automation.md)), and Apache-2.0 release engineering with reproducible artifacts, checksums, and tag-driven publishing (`ACLI-037`, [release.md](development/release.md), [ADR-005](decisions/ADR-005-release-licensing.md)) are implemented. Phase 7 (`ACLI-038`–`ACLI-044`), Phase 8 (`ACLI-045`–`ACLI-047`), and Phase 9 (`ACLI-048`–`ACLI-050`) are complete; **v1.1.0** is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.1.0 (first release v1.0.0, 2026-12-23 UTC). Detailed requirements are tracked in [docs/requirements.md](requirements.md), and command behavior is specified in [docs/specifications/cli-commands.md](specifications/cli-commands.md).

| Capability | Description | Phase (see [roadmap](roadmap.md)) |
| --- | --- | --- |
| Create Android projects | Generate a new native Android project from maintained templates | Phase 3 |
| Initialize existing projects | Add ACLI configuration to an existing Android project without disturbing user files | Phase 3 |
| Inspect projects | Report structure, modules, language, UI toolkit, build setup, and dependencies | Phase 2 |
| Diagnose projects | Identify configuration problems and suggest remediation (`doctor`) | Phase 2 / Phase 4 |
| Validate compatibility | Check Kotlin, JDK, Gradle, AGP, and SDK compatibility | Phase 4 |
| Manage dependencies | Inspect, add, remove, and update dependencies and Version Catalog entries | Phase 4 |
| Generate features and code | Produce Kotlin/Java source, Compose/XML UI, and supporting files | Phase 5 |
| Maintain existing projects | Apply safe, validated improvements to existing projects | Phase 4–6 |
| Migrate projects | Support controlled migration of project configuration | Phase 6 |

## Supported technologies

Status labels: **Implemented** (present and verified), **Planned** (future direction), **Proposed** (draft design, not built).

### ACLI itself

| Technology | Role in ACLI | Status |
| --- | --- | --- |
| Kotlin/JVM | Implementation language and runtime (Kotlin JVM plugin `2.4.10`, JVM toolchain 21) | **Implemented** |
| Gradle Kotlin DSL + Gradle Wrapper `9.3.0` | Build and wrapper | **Implemented** |
| Kotlin Test (`kotlin-test`) + JUnit Platform | Test framework (284 tests across CLI, automation contract/JSON, inspection, multi-module diagnostics, generation, integrations, generation matrix, initialization, configuration/migrations, compatibility, dependency reporting/editing, diagnostics, generation planning, validation reporting, guided setup including extended state management and Firebase/Supabase backend options) | **Implemented** |
| Apache License 2.0 + release engineering | License (`LICENSE`/`NOTICE`), reproducible distribution archives, checksums, tag-driven release workflow ([ADR-005](decisions/ADR-005-release-licensing.md), [release.md](development/release.md)) | **Implemented** |
| Clikt | Command-line parsing and subcommands ([ADR-001](decisions/ADR-001-cli-technology.md), Accepted) | **Implemented** |
| Mordant | Terminal output and styling ([ADR-001](decisions/ADR-001-cli-technology.md), Accepted) | **Implemented** |
| KotlinPoet `2.5.0` | Structured Kotlin source generation ([ADR-003](decisions/ADR-003-code-generation.md), Accepted) | **Planned** — approved, not yet added |
| Mustache compiler `0.9.14` | Template-driven generation ([ADR-003](decisions/ADR-003-code-generation.md), Accepted) | **Planned** — approved, not yet added |
| JUnit 5 / Kotlin Test | Automated test suites | **Implemented** |

### Managed Android projects (future)

| Technology | Support intent | Status |
| --- | --- | --- |
| Kotlin | Android source language | **Planned** |
| Java | Android source language | **Planned** |
| Jetpack Compose | UI toolkit | **Planned** |
| XML Views | UI toolkit | **Planned** |
| Gradle Kotlin DSL | Managed project build scripts | **Planned** |
| Gradle Version Catalogs | Dependency and plugin declarations | **Planned** |
| Android Gradle Plugin (AGP) | Present only in managed Android projects; inspected and validated by ACLI, never applied to ACLI itself | **Planned** |
| Android SDK | Detected and validated where relevant | **Planned** |

See [docs/specifications/android-support.md](specifications/android-support.md) for the proposed support matrix and boundaries.

## Product principles

1. **Inspect before changing.** Read and understand the target project first; never guess at its structure.
2. **Safe by default.** Preview changes, detect conflicts, never silently overwrite user files, and validate results.
3. **Explicit over implicit.** Clear commands, clear errors, clear exit codes; no hidden side effects.
4. **Local-first and secret-free.** Project analysis stays local; configuration and logs never contain secrets.
5. **Real validation.** Generated code and modified projects are verified with actual builds and tests where feasible.
6. **Kotlin/JVM foundation.** One well-tested, cross-platform runtime; no Android Gradle Plugin in the CLI.
7. **Progressive architecture.** Grow modules and abstractions only as real functionality requires them.
8. **Maintainable templates.** Generated projects and code come from versioned, testable templates rather than ad hoc strings.
9. **Honest status.** Documentation and reports distinguish what is implemented from what is planned or proposed.

## Long-term direction

ACLI is intended to grow across the Android project lifecycle:

- **Understand** a project: detection, inspection, and diagnostics across single- and multi-module native Android projects.
- **Create and initialize** projects with modern defaults, for Kotlin or Java and Compose or XML.
- **Engineer** the project: dependency and Version Catalog management, compatibility validation, and code generation for common Android building blocks (UI, persistence, networking, dependency injection).
- **Maintain and evolve** the project: health diagnostics, safe modifications, and migration support, with CI-friendly command behavior.

The staged path is described in [docs/roadmap.md](roadmap.md). The planned internal structure is described in [docs/architecture.md](architecture.md) and is a proposal only.

## Initial scope vs. future capabilities

| Horizon | Scope | Status |
| --- | --- | --- |
| Current baseline | Kotlin/JVM Gradle scaffold, Gradle Wrapper, JVM toolchain 21, test task configuration, default template `Main.kt`, documentation baseline | **Implemented** |
| Near-term (Phase 1) | CLI runtime bootstrap, working `--help` and `--version`, first automated tests, initial CI | **Implemented** |
| Phase 2 | Read-only Android project detection, Gradle inspection, Kotlin/Java detection, basic diagnostics | **Implemented** |
| Phase 3 | Android project creation and ACLI initialization for Compose/XML and Kotlin/Java, with build validation | **Implemented** |
| Phase 4 | Dependency and Version Catalog management, compatibility validation, project health diagnostics | **Implemented** |
| Phase 5 | Feature and source code generation, architecture templates, safe source modification, validation matrix | **Implemented** |
| Phase 6 | Configuration migrations (`ACLI-034`), read-only multi-module diagnostics (`ACLI-035`), CI/automation contract (`ACLI-036`), and Apache-2.0 release engineering (`ACLI-037`) | **Implemented** |
| Phase 7 | Safe remediation (`doctor --fix`, `ACLI-038`–`ACLI-041`) and guided setup/reconfiguration (`ACLI-042`–`ACLI-044`) | **Implemented** |
| Phase 8 | Extended state-management catalogue v2 (`orbit`, `molecule`, `ballast`) in `acli setup` (`ACLI-045`–`ACLI-047`) | **Implemented** |
| Phase 9 | Firebase/Supabase backend catalogue v3 (`none`, `firebase`, `supabase`), schema v4 + migrations, zero-secret configuration, scaffolding and verification (`ACLI-048`–`ACLI-050`) | **Implemented** |

## Related documents

- [README.md](../README.md) — verified current status and build commands
- [docs/architecture.md](architecture.md) — proposed architecture (not current code layout)
- [docs/roadmap.md](roadmap.md) — strategic phases
- [docs/requirements.md](requirements.md) — proposed requirements
- [docs/development/release.md](development/release.md) — release engineering, reproducibility, rollback, security
- [LICENSE](../LICENSE) / [NOTICE](../NOTICE) — Apache License 2.0
- [TASK.md](../TASK.md) — operational task tracker
