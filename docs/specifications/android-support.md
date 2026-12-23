# Android Technology Support

> **Status: Partial — Phases 1–5 are implemented; Phase 6 is in progress (configuration migrations, multi-module diagnostics, and the CI/automation contract implemented; release engineering remains).** ACLI's automation contract (`--json`, exit codes, non-interactive behavior) is documented in [cli-automation.md](cli-automation.md). ACLI can inspect native Android projects read-only (`acli inspect`), create new projects for Kotlin+Compose, Kotlin+XML, and Java+XML (`acli create`), write `acli.yaml` for existing Android projects (`acli init`), migrate `acli.yaml` through versioned schema migrations (`acli migrate`, [project-configuration.md](project-configuration.md)), validate declared toolchain compatibility against versioned rules (`acli validate`, [compatibility-rules.md](compatibility-rules.md)), diagnose projects (`acli doctor`), report and edit dependencies and Version Catalog entries (`acli deps`), and generate screens (`acli generate screen`) and integrations (`acli generate integration`: Room, DataStore, Retrofit, Ktor, Hilt, Koin for Kotlin projects) through the change-plan boundary. The generated-project catalogue and real-build validation record are in [generation-matrix.md](generation-matrix.md).

## Fundamental boundary: ACLI is not an Android app

- ACLI is a **Kotlin/JVM CLI application**. The **Android Gradle Plugin (AGP) is never applied to the ACLI CLI runtime or build**, and the Android SDK is not required to build ACLI itself.
- AGP belongs **only** to the Android projects that ACLI creates, inspects, or manages. ACLI reads and reasons about those projects' build files; it does not adopt their build system.
- Any invocation of a managed project's Gradle Wrapper is an explicit operation controlled by ACLI, not a dependency of the ACLI runtime.

## Managed project profile

ACLI targets **native Android projects** built with Gradle. The implemented profile for Phases 1–5 is single-module Gradle Kotlin DSL projects with a Version Catalog; the intended profile is:

- **Languages:** Kotlin and/or Java sources.
- **UI toolkits:** Jetpack Compose and/or XML Views.
- **Build scripts:** Gradle Kotlin DSL (`.gradle.kts`) with the project's own Gradle Wrapper.
- **Dependency declarations:** Gradle Version Catalogs (`gradle/libs.versions.toml`) are a first-class target; other declaration forms are handled on a best-effort basis to be defined.
- **Structure:** single-module projects first; multi-module projects inspected from Phase 2 and managed further in later phases.
- **Toolchain validation:** AGP, Kotlin, Gradle, JDK, and Android SDK version compatibility.
- **Engineering surfaces:** modules, dependencies, tests, and project/feature templates.

Implemented behavior covers the single-module Gradle Kotlin DSL profile described above plus read-only multi-module inspection/diagnostics/validation/dependency reporting; `acli.yaml` schema migrations are implemented (`acli migrate`), while Groovy DSL and multi-module generation/maintenance remain proposed for later phases. Compatibility rules are explicit, versioned data introduced in [compatibility-rules.md](compatibility-rules.md).

## Support matrix

| Capability | Proposed support | Roadmap phase | Status |
| --- | --- | --- | --- |
| Android project detection & inspection | Detect Gradle-based native Android projects; report modules, languages, UI signals, declared versions, and dependencies; read-only | Phase 2 | **Implemented** (`ACLI-015`–`ACLI-018`) |
| Project diagnostics (`doctor`) | Identify missing/inconsistent build configuration with evidence and suggested remediation; read-only | Phase 2 / Phase 4 | **Implemented** (`ACLI-028`) |
| Kotlin projects | Create, inspect, validate, and generate for Kotlin Android projects | Phase 2–5 | **Implemented** (creation, inspection, validation, dependencies, screens, and integrations) |
| Java projects | Create, inspect, validate, and generate for Java Android projects | Phase 2–5 | **Partially implemented** (creation, inspection, validation, XML screens; Java+Compose and Java integrations rejected) |
| Jetpack Compose | Detect Compose usage; generate Compose UI and features | Phase 2 detection, Phase 3 creation, Phase 5 generation | **Partially implemented** (detection, Kotlin+Compose creation, Kotlin Compose screens; Koin adds a Compose dependency) |
| XML Views | Detect XML View usage; generate XML layouts/resources and feature wiring | Phase 2 detection, Phase 3 creation, Phase 5 generation | **Implemented** (detection, Kotlin/Java XML creation, XML layout + Activity generation) |
| Gradle Kotlin DSL | Read and (via reviewed change plans) edit `.gradle.kts` project files | Phase 2–4 | **Implemented** (read, reviewed dependency edits, generated app-module edits) |
| Gradle Wrapper | Detect the project's wrapper version; use the project's own wrapper for optional build validation | Phase 2 detection, Phase 3 validation | **Implemented** (detection, wrapper generation, optional validation) |
| Gradle Version Catalogs | Detect and read `gradle/libs.versions.toml`; add, update, and remove entries safely | Phase 2 detection, Phase 4 management | **Implemented** (detection, report, inline add/update/remove, generated integration entries) |
| AGP compatibility validation | Validate declared AGP version against Kotlin, Gradle, JDK, and SDK settings | Phase 2 detection, Phase 4 validation | **Implemented** (`ACLI-025`) |
| Kotlin / Gradle / JDK / SDK validation | Validate declared toolchain and SDK versions against explicit rules; report findings, never blindly rewrite | Phase 4 | **Implemented** (`ACLI-025`) |
| Single-module projects | Full planned lifecycle support | Phase 2–5 | **Implemented** for the supported catalogue |
| Multi-module projects | Inspection and diagnostics first; dependency and generation support refined later | Phase 2+ | **Partially implemented** (inspection, per-module and cross-module diagnostics, per-module validation, dependency report with cross-module version conflicts, [multi-module-diagnostics.md](multi-module-diagnostics.md); generation targets the primary module and is not matrix-validated) |
| Dependencies | Inspect, add, remove, and update dependencies through reviewed change plans | Phase 4 | **Implemented** (report + literal and inline catalog edits; `ACLI-026`/`ACLI-027`) |
| Tests | Generate tests with features where supported; validate generated/modified projects with real builds/tests where feasible | Phase 3 / Phase 5 | **Partially implemented** (wrapper build/test validation implemented; test generation with features not implemented) |
| Project templates | New project generation for Kotlin/Java × Compose/XML on Gradle Kotlin DSL with Version Catalogs | Phase 3 | **Implemented** (`ACLI-019`–`ACLI-023`) |
| Feature templates & generation | Architecture/feature templates for supported language and UI combinations | Phase 5 | **Partially implemented** (`acli generate screen`: Kotlin Compose, Kotlin/Java XML; `ACLI-031`) |
| Android library integrations | `compose`, `xml`, `room`, `datastore`, `retrofit`, `ktor`, `hilt`, `koin` knowledge and templates (see [architecture.md](../architecture.md)) | Phase 5+ | **Partially implemented** (`acli generate integration`: room, datastore, retrofit, ktor, hilt, koin for Kotlin projects; `compose`/`xml` via `acli generate screen`; see [generation-matrix.md](generation-matrix.md)) |
| Migrations | Versioned, previewable, validated project migrations | Phase 6 | **Partially implemented** (`ACLI-034`: `acli migrate` for `acli.yaml` schema migrations v1 -> v2 with preview, backup, validation, rollback; project build/dependency migrations not implemented) |

### Not targeted initially (proposed)

- Groovy DSL (`build.gradle`, `settings.gradle`) as a primary managed format; handling may be limited to detection or read-only reporting until decided.
- Non-Android JVM projects and non-Gradle Android build systems.
- Cross-platform/hybrid app frameworks (for example Flutter or React Native).
- Native C++/NDK engineering, IDE replacement, Android SDK installation, and device/emulator management.

## Detection and project facts (Phase 2 groundwork)

Planned detection is **read-only** and based on inspecting well-known project files; it does not execute target project code.

| Fact | Typical sources (illustrative) |
| --- | --- |
| Android project identity | `settings.gradle.kts` plus AGP plugin IDs such as `com.android.application` / `com.android.library` in build scripts or Version Catalogs; `AndroidManifest.xml` |
| Modules | `include(...)` entries in settings scripts; module directories containing build scripts |
| Gradle version | `gradle/wrapper/gradle-wrapper.properties`; wrapper presence |
| AGP / Kotlin / other plugin versions | Plugins blocks, Version Catalog plugin aliases, root build configuration |
| Version Catalogs | `gradle/libs.versions.toml` and catalog references in build scripts |
| Language(s) | `src/main/kotlin`, `src/main/java`, plugin declarations, source-set configuration |
| UI toolkit signals | Compose build features/dependencies/compiler plugin configuration; `res/layout` XML resources and View bindings |
| JDK / Java level | Toolchain, `compileOptions`, `kotlinOptions`/compiler options, `gradle.properties` |
| Android SDK levels | `compileSdk`, `minSdk`, `targetSdk` declarations in module build scripts |
| Declared dependencies | Version Catalog entries and dependency blocks in module build scripts |
| Tests | `src/test`, `src/androidTest`, test dependencies and runner configuration |

The concrete catalogue of signals, confidence levels, and edge cases is documented in [android-project-detection.md](android-project-detection.md) (`ACLI-013`).

## Compatibility validation approach (proposed)

Compatibility validation is **diagnosis first**:

1. **Collect declared versions** from the managed project's files (wrapper properties, Gradle/AGP/Kotlin plugin declarations, Version Catalog, toolchain/Java settings, SDK levels, and relevant Gradle properties). Record where each value came from.
2. **Detect gaps and conflicts** — missing declarations, values that disagree between modules or sources, or versions that cannot be determined. Report them as findings rather than guessing.
3. **Evaluate explicit rules.** Compare the collected versions against versioned compatibility rules maintained by ACLI (format and source to be decided). Rules are data, not scattered hardcoded checks; no specific compatibility claims are made in this draft.
4. **Report findings** with severity (for example blocking vs. advisory), evidence (file and value), a concise explanation, and suggested remediation or compatible ranges where known.
5. **Never blindly modify.** Validation is read-only. Applying a suggested fix is always a separate, explicit, user-initiated change that follows the safe-modification workflow and is re-validated afterward.

Runtime probes (for example actually running a Gradle build) are optional validation steps layered on top of static analysis, subject to the safety rules below and feasibility in the user's environment.

## Boundaries and safety

- **No AGP on ACLI.** The CLI runtime and its build must never depend on or apply AGP; Android concepts live in engines, templates, and integrations that produce/read text and data.
- **Read-only by default.** Detection, inspection, validation, and diagnostics never modify project files and do not execute project code.
- **Explicit, bounded execution.** If ACLI invokes a managed project's Gradle Wrapper for validation, it does so only as an explicit part of a command's validation step, using the project's wrapper, controlled working directory and arguments, timeouts, and clear reporting. Target projects are treated as untrusted input.
- **No silent modifications.** All writes use the change-plan/preview/conflict-check/validation boundary; targeted edits preserve unrelated user code; failed validation provides recovery information.
- **Honest validation reporting.** Generated or modified Android projects are validated with actual builds/tests where feasible. If the environment lacks an Android SDK, network, or required JDK, ACLI reports that validation was not performed instead of claiming success.
- **Secrets and local state.** ACLI does not copy, print, or commit secrets, keystores, `local.properties` contents, or machine-specific SDK paths; generated projects use standard local configuration for those values.
- **Cross-platform.** Windows, macOS, and Linux paths and line endings are handled natively; generated projects use their own platform-appropriate Gradle Wrapper (`gradlew` / `gradlew.bat`).

## Relationship to the roadmap

| Phase | Android support delivered |
| --- | --- |
| Phase 1 — Foundation | None (CLI scaffold and conventions only) |
| Phase 2 — Project Inspection | Android detection, Gradle/language/UI inspection, basic diagnostics |
| Phase 3 — Project Creation | Project generation and `acli init` for Kotlin/Java × Compose/XML, with build validation where feasible |
| Phase 4 — Engineering Features | Dependency/Version Catalog management, compatibility validation, project health diagnostics |
| Phase 5 — Code Generation | Feature/source generation with integration templates and validation |
| Phase 6 — Advanced Engineering | Migrations, advanced diagnostics, CI-friendly operation, distribution |

Phases 1–5 are implemented; Phase 6 is **In progress** (migration engine and multi-module diagnostics delivered); see [docs/roadmap.md](../roadmap.md).

## Related documents

- [docs/roadmap.md](../roadmap.md)
- [docs/architecture.md](../architecture.md)
- [docs/specifications/cli-commands.md](cli-commands.md)
- [docs/specifications/generation-matrix.md](generation-matrix.md)
- [docs/specifications/multi-module-diagnostics.md](multi-module-diagnostics.md)
- [docs/specifications/cli-automation.md](cli-automation.md)
- [docs/specifications/compatibility-rules.md](compatibility-rules.md)
- [docs/specifications/project-configuration.md](project-configuration.md)
- [docs/requirements.md](../requirements.md)
- [docs/decisions/ADR-002-project-architecture.md](../decisions/ADR-002-project-architecture.md)
