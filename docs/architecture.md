# Proposed Software Architecture

> **Status: Proposed.** This document describes a target architecture for ACLI. It is **not the current repository layout**, and none of the components below are implemented. Do not create Gradle modules or packages solely to match this document. The decision record is [ADR-002](decisions/ADR-002-project-architecture.md).

## Design goals

- Keep the CLI layer thin and replaceable; keep project engineering logic testable without terminal I/O.
- Separate the **ACLI runtime** from the **Android projects ACLI manages**. The Android Gradle Plugin belongs only to managed projects, never to ACLI.
- Make every filesystem modification go through a single safe-write and validation boundary.
- Allow engines and Android integrations to grow independently without circular dependencies.
- Adopt structure progressively: create a module when real code needs it, not before.

## Current implementation status

| Aspect | Status |
| --- | --- |
| Build structure | Multi-module Gradle build (`ACLI-052`): root `acli` application/distribution aggregator plus `acli-core`, `acli-cli`, `acli-gradle-plugin` modules |
| Source code | CLI entry in `acli-cli/src/main/kotlin/wendev/acli/Main.kt` (root `AcliCommand`), `AcliVersion.kt`; core packages under `acli-core/src/main/kotlin/wendev/acli/` (`core/...`, `engines/...`); plugin tasks/extension under `acli-gradle-plugin/src/main/kotlin/wendev/acli/gradle/` (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`). `wendev.acli` packages: `core/domain` (`InspectionFacts.kt`, `ProjectCreation.kt`, `AcliConfiguration.kt`, `ValidationFinding.kt`, `DependencyReport.kt`, `DependencyChanges.kt`, `GenerationChanges.kt`, `ConfigMigration.kt`, `Remediation.kt`), `core/common` (`ProjectFileWriter.kt`, `ProjectFileEditor.kt`, `GenerationPlanApplier.kt`, `BuildValidator.kt`, `ProjectPaths.kt`), `core/configuration` (`AcliConfigLoader.kt`, `ConfigConsistencyChecker.kt`), `engines/project` (`ProjectInspector.kt`, `MultiModuleDiagnostics.kt`, `GradleFileParser.kt`), `engines/generator` (`ProjectGenerator.kt`, `WrapperBuildValidator.kt`, `GenerationPlanBuilder.kt`, `IntegrationPlanner.kt`, `IntegrationSources.kt`, `StructureSetupPlanner.kt`), `engines/migration` (`ConfigMigrationEngine.kt`), `engines/compatibility` (`CompatibilityRules.kt`, `CompatibilityValidator.kt`), `engines/dependency` (`DependencyReportBuilder.kt`, `DependencyEditPlanner.kt`), `engines/remediation` (`RemediationPlanner.kt`), `core/application` (`InspectProjectService.kt`, `CreateProjectService.kt`, `InitProjectService.kt`, `ValidateProjectService.kt`, `DependenciesReportService.kt`, `DependencyEditService.kt`, `DoctorService.kt`, `GenerateFeatureService.kt`, `MigrateProjectService.kt`, `ProjectValidation.kt`, `RemediationService.kt`, `SetupService.kt`), `cli` (`InspectCommand.kt`, `CreateCommand.kt`, `InitCommand.kt`, `ValidateCommand.kt`, `DepsCommand.kt`, `DepsEditCommands.kt`, `DoctorCommand.kt`, `GenerateCommand.kt`, `MigrateCommand.kt`, `SetupCommand.kt`, `JsonOutput.kt`, `AutomationJson.kt`, `TerminalUi.kt`) |
| CLI runtime | Kotlin/JVM application configured with Gradle `application` plugin, Clikt `5.2.1`, and Mordant `3.1.1`; root command, `--help`, `-h`, `--version`, `inspect [path]`, `validate [path]`, `deps [path]` (plus `deps add/remove/update` and `deps catalog add/update/remove`), `doctor [path]` (including `--fix`), `create ... [--dry-run] [--validate]`, `init [path]`, `migrate [path] [--dry-run] [--list]`, `setup [path]` (guided selection/reconfiguration), `generate screen <Name>`, and `generate integration <name>` are available; every command supports `--json` (deterministic schema-version-1 output) and normalized automation exit codes; other feature subcommands are not yet implemented |
| Project inspection engine | **Implemented**: read-only static inspection of Android project presence, modules, wrapper version, AGP/Kotlin versions (including catalog aliases), Version Catalog entries, languages, Compose/XML signals, manifest, IDs, SDK levels, declared dependencies, and basic diagnostics (`ACLI-015`–`ACLI-018`); multi-module cross-module consistency diagnostics (`Duplicate`/missing namespaces, SDK/JDK/plugin mismatches) via `MultiModuleDiagnostics` (`ACLI-035`) |
| Multi-module diagnostics | **Implemented (`ACLI-035`)**: `MultiModuleDiagnostics` cross-module checks merged into inspection diagnostics (duplicate/missing namespaces, compileSdk/targetSdk/minSdk/JDK differences, shared non-AGP/Kotlin plugin version mismatches); `DependencyReportBuilder` adds `conflicting-module-dependency-version`; deterministic ordering, partial-fixture safety, source-scan short-circuit; catalogue/performance in [multi-module-diagnostics.md](specifications/multi-module-diagnostics.md) |
| Project creation engine | **Implemented**: deterministic templates for Kotlin+Compose, Kotlin+XML, and Java+XML with Gradle Kotlin DSL, Version Catalog, wrapper, resources/source/unit test, safe-write conflict checks, dry-run (`ACLI-019`–`ACLI-021`); optional `--validate` via the generated project's wrapper with honest reporting (`ACLI-023`); `acli init` generates `acli.yaml` from inspection facts with overrides/conflict safety (`ACLI-022`) |
| Configuration (`acli.yaml`) | **Implemented**: `AcliConfigLoader` strict dependency-free subset parser + schema versions 1–4 validation with field-path errors (v2 requires `project.namespace`; v3 requires the 4-field `structure` block and rejects `backend`; v4 requires the 5-field `structure` block including `backend`; `structure.stateManagement` accepts `none|viewmodel|orbit|molecule|ballast`; `structure.backend` accepts `none|firebase|supabase`), `ConfigConsistencyChecker` read-only mismatch comparison (`ACLI-024`, `ACLI-043`, `ACLI-046`, `ACLI-049`, [ADR-004](decisions/ADR-004-configuration-parsing.md)); used read-only by `acli validate`/`acli doctor`; `acli init` writes schema v4; `acli setup` persists structure selections |
| Compatibility validation engine | **Implemented**: versioned declarative rule set (`acli-compatibility-rules/1`) evaluated by `CompatibilityValidator` for AGP/Gradle/JDK/Kotlin/SDK levels, with informational unknown/uncovered findings and config findings (`ACLI-025`, [compatibility-rules.md](specifications/compatibility-rules.md)) |
| Dependency management engine | **Implemented**: read-only dependency/Version Catalog report (`ACLI-026`, `DependencyReportBuilder`) and safe planned edits for literal dependencies and catalog entries (`ACLI-027`, `DependencyEditPlanner` + `ProjectFileEditor` atomic edits, conflict checks, rollback, optional wrapper validation) |
| Consolidated diagnostics (`doctor`) | **Implemented**: `DoctorService` merges inspection diagnostics, `acli.yaml` config findings, compatibility rules, and dependency findings into prioritized read-only diagnostics (`ACLI-028`) |
| Generation change-plan boundary | **Implemented**: `GenerationPlanBuilder` (anchor-based create/update/delete operations with conflict refusal, sequential multi-edit composition per file) and `GenerationPlanApplier` (preflight checks, atomic writes, rollback/restore) (`ACLI-030`); `GenerateFeatureService` + `GenerateCommand` implement `acli generate screen` for Compose/XML screens (`ACLI-031`) and `acli generate integration` for Room/DataStore/Retrofit/Ktor/Hilt/Koin via `IntegrationPlanner` + `IntegrationSources` (`ACLI-032`); the catalogue and real-build validation matrix are documented in [generation-matrix.md](specifications/generation-matrix.md) (`ACLI-033`) |
| Guided setup / structure planning | **Implemented (`ACLI-042`–`ACLI-050`)**: `StructureSetupPlanner` computes deterministic catalogue v1/v2/v3 structure plans (database, networking, DI, state management `none|viewmodel|orbit|molecule|ballast`, backend `none|firebase|supabase`; pinned catalog aliases/dependencies including BOM-managed Firebase/Supabase entries and shared `ktor-client-okhttp` reuse, `AppViewModel`, `AppOrbitViewModel`, `AppPresenter`, `AppBallastViewModel`, `FirebaseProvider`/`FirebaseSampleRepository`, `SupabaseProvider`/`SupabaseSampleRepository` scaffolds, removal safety and conflict checks); `SetupService` + `SetupCommand` implement guided create/reconfigure with schema-v4 persistence, TTY prompts or explicit flags, `--json` (including `backend`), zero-secret backend guidance, molecule Kotlin+Compose-only restriction, validation rollback, and idempotent no-op reruns; contracts/verification in [guided-setup.md](specifications/guided-setup.md), [state-management-options.md](specifications/state-management-options.md), and [backend-options.md](specifications/backend-options.md) |
| Release engineering | **Implemented (`ACLI-037`)**: Apache-2.0 `LICENSE`/`NOTICE` packaged in distributions; SemVer release version via `-PreleaseVersion` with immutable `v*` tags; reproducible `zip`/`tar` archives and `SHA256SUMS` via `releaseArtifacts`; tag-driven `.github/workflows/release.yml` with least-privilege publishing; Linux CI release smoke; rollback/security guidance in [release.md](development/release.md) and [ADR-005](decisions/ADR-005-release-licensing.md) |
| CLI automation contract | **Implemented (`ACLI-036`)**: non-interactive commands; opt-in `--json` on every command/subcommand producing one compact deterministic JSON document (schema version 1) on stdout with errors on stderr; `JsonOutput`/`AutomationJson` dependency-free encoders; `Main` CLI boundary normalizes usage errors to exit `2`, blocking findings to `3`, and unexpected exceptions to `4`; CI automation smoke; contract in [cli-automation.md](specifications/cli-automation.md) |
| Migration engine (`engines/migration`) | **Implemented (`ACLI-034`, `ACLI-043`, `ACLI-049`)**: `ConfigMigrationStep`/`ConfigMigrationValidator` contracts, contiguous versioned `MigrationCatalog` with built-in `config-v1-to-v2-namespace`, `config-v2-to-v3-structure`, and `config-v3-to-v4-backend` (`v1 -> v2 -> v3 -> v4`), and `ConfigMigrationEngine` planning/validating versioned `acli.yaml` migrations; `MigrateProjectService` + `MigrateCommand` apply them through the change-plan boundary with `acli.yaml.v<from>.bak` backup, post-apply validation, and rollback; newer/unknown versions refused; current files idempotent |
| Engines, core, integrations, templates | Inspection/creation/generator/migration packages live in `acli-core`; templates resources are packaged in `acli-core`. Additional integrations/modules remain unimplemented; the Gradle split is `acli-core` / `acli-cli` / `acli-gradle-plugin` |
| Tests | 284 tests: `AcliHelpTest` (4), `ProjectInspectorTest` (12), `InspectCommandTest` (2), `ProjectGeneratorTest` (4), `CreateProjectServiceTest` (10), `CreateCommandTest` (9), `InitProjectServiceTest` (6), `InitCommandTest` (5), `WrapperBuildValidatorTest` (13), `AcliConfigLoaderTest` (14), `ConfigConsistencyCheckerTest` (3), `CompatibilityValidatorTest` (8), `ValidateProjectServiceTest` (4), `ValidateCommandTest` (5), `DependencyReportBuilderTest` (8), `DependenciesReportServiceTest` (2), `DepsCommandTest` (4), `ProjectFileEditorTest` (5), `ProjectFileWriterTest` (3), `DependencyEditServiceTest` (9), `DepsEditCommandTest` (6), `DoctorServiceTest` (5), `DoctorCommandTest` (12), `RemediationServiceTest` (5), `GenerationPlanBuilderTest` (5), `GenerationPlanApplierTest` (7), `IntegrationPlannerTest` (2), `ConfigMigrationEngineTest` (8), `MultiModuleDiagnosticsTest` (5), `AutomationContractTest` (9), `SetupServiceTest` (21), `SetupCommandTest` (13), `GenerateFeatureServiceTest` (9), `GenerateCommandTest` (6), `GenerateIntegrationServiceTest` (11), `GenerateIntegrationCommandTest` (5), `GenerationMatrixTest` (4), `MigrateProjectServiceTest` (7), `MigrateCommandTest` (5), `AcliGradlePluginFunctionalTest` (9) |
| Architecture modules in the tree below | Proposed architecture areas below (apps/core/engines/integrations) are not separate Gradle modules; the implemented split is `acli-core` / `acli-cli` / `acli-gradle-plugin` |

## Proposed target structure

```text
apps/
  acli-cli/
core/
  domain/
  application/
  configuration/
  common/
engines/
  project/
  generator/
  dependency/
  compatibility/
  migration/
  template/
integrations/
  compose/
  xml/
  room/
  datastore/
  retrofit/
  ktor/
  hilt/
  koin/
templates/
tests/
docs/
examples/
```

These paths are a target organization for source, assets, and documentation. `docs/` exists today; `apps/`, `core/`, `engines/`, `integrations/`, `templates/`, `tests/`, and `examples/` do not. Nothing in this tree is a Gradle module today.

## Areas and responsibilities

### CLI application (`apps/acli-cli`)

The user-facing Kotlin/JVM application and the composition root.

- Defines commands and options (proposed with Clikt, ADR-001) and maps parsed input to application-service requests.
- Renders human-readable output and errors (proposed with Mordant, ADR-001) and maps structured failures to exit codes.
- Wires concrete engines, configuration, and integrations together at startup via constructor injection.
- Contains no project-inspection, generation, or dependency-resolution logic and performs no direct project file writes.

### Core domain (`core/domain`)

The shared vocabulary of ACLI as pure Kotlin.

- Models project descriptors and facts, toolchain versions, compatibility findings, diagnostics, change plans (intended file creates/updates/deletes), and structured errors.
- Has no filesystem, process, terminal, or framework dependencies.
- Defines the contracts (ports) that engines and integrations implement where they express domain concepts.

### Application services (`core/application`)

Use-case orchestration between the CLI and the engines.

- One service per planned command or capability area: project creation, initialization, inspection, validation, dependency management, generation, diagnostics, and (later) migration.
- Loads and validates configuration, invokes engines in the right order, enforces safety policy (read-only vs. mutating, preview/confirmation), and assembles structured results for the CLI.
- Decides *what* should happen; engines decide *how* and perform the work.

### Configuration (`core/configuration`)

Project configuration for ACLI itself.

- Defines, loads, validates, and versions the proposed `acli.yaml` project configuration (see [project-configuration.md](specifications/project-configuration.md)).
- Applies defaults, validates field values, and produces explicit errors for invalid or unsupported configuration.
- Never stores secrets and never replaces a managed project's own Gradle build configuration.

### Common (`core/common`)

Small shared building blocks used by the other areas.

- Safe filesystem abstractions (path normalization, containment checks, atomic writes, backups/staging), process-execution wrappers with argument lists and timeouts, text/encoding helpers, and result/error utilities.
- Contains no command-specific or Android-specific policy.

### Project inspection engine (`engines/project`)

Read-only understanding of a target project.

- Detects whether a directory is a native Android project and gathers facts: Gradle settings and build scripts, Gradle wrapper version, modules, plugins (including AGP and Kotlin), Version Catalogs, manifests, source languages, UI toolkit signals (Compose vs. XML), declared dependencies, and explicit SDK/JDK settings.
- Reports what was found, where it came from, and what could not be determined. It does not execute target project code or modify files.
- Produces the project model consumed by compatibility validation, dependency management, generation, diagnostics, and migration.

### Code generation engine (`engines/generator`)

Deterministic creation of files for managed projects.

- Turns generation requests into a concrete set of planned files using KotlinPoet for structured Kotlin source where appropriate and Mustache for template-driven text, configuration, and resources (see [ADR-003](decisions/ADR-003-code-generation.md)).
- Never writes directly: it produces a change plan that passes through the safe-write and validation boundary.
- Generates deterministic output (stable ordering, formatting, and line endings) and never silently overwrites existing files.

### Dependency management (`engines/dependency`)

Dependency and Gradle Version Catalog engineering.

- Reads and proposes changes to dependency declarations and `libs.versions.toml` entries in managed projects.
- Produces plans for adding, removing, or updating dependencies and checks proposed versions against compatibility rules before changes are applied.
- Leaves Gradle resolution and building to the managed project's own Gradle wrapper.

### Compatibility validation (`engines/compatibility`)

Rule-based validation of toolchain and platform versions.

- Evaluates Kotlin, JDK, Gradle, AGP, and Android SDK combinations found in a project against explicit, versioned compatibility rules.
- Returns findings with severity, evidence (which file/value), and suggested remediation.
- Diagnoses; it never blindly rewrites versions. Fixes happen only through explicit user-chosen commands that produce reviewed change plans.

### Migration engine (`engines/migration`)

Controlled evolution of existing projects (later phase).

- Defines versioned, stepwise migrations that detect applicability, plan changes, apply them through the safe-write boundary, and validate the result.
- Each migration is idempotent where feasible, previewable, and reportable; failures must leave clear recovery information.

### Android integrations (`integrations/*`)

Feature-specific knowledge for common Android libraries and UI toolkits.

- `compose` and `xml` describe UI feature templates and wiring for Jetpack Compose and XML Views.
- `room`, `datastore`, `retrofit`, `ktor`, `hilt`, and `koin` contribute library-specific generation assets, dependency requirements, and wiring rules.
- Integrations feed the generator and dependency engines; they do not run inside managed Android apps, and they never add the Android Gradle Plugin to the ACLI runtime.

### Template management (`engines/template` and `templates/`)

Versioned generation inputs.

- Locates, loads, and validates templates (bundled under `templates/` and contributed by integrations), including metadata such as target language/UI toolkit, parameters, and expected outputs.
- Provides rendering and template validation services used by the generator engine.
- Templates are data and assets, not executable code from the target project.

## Component interactions

```text
                 +---------------------------+
                 |      apps/acli-cli        |
                 |  commands, terminal I/O,  |
                 |  exit codes, wiring       |
                 +-------------+-------------+
                               | requests / results
                               v
                 +---------------------------+
                 |    core/application       |
                 |  use-case orchestration,  |
                 |  safety policy            |
                 +------+------+------+------+
                        |      |      |
            +-----------+      |      +-----------------------+
            v                  v                              v
 +----------------------+   +------------------+    +--------------------+
 | core/configuration   |   | engines/*        |<-->| integrations/*     |
 | acli.yaml            |   | project          |    | compose, xml,      |
 +----------------------+   | generator        |    | room, datastore,   |
                            | dependency       |    | retrofit, ktor,    |
                            | compatibility    |    | hilt, koin         |
                            | migration        |    +--------------------+
                            | template         |
                            +--------+---------+
                                     |
                                     v
                       +---------------------------+
                       | Safe-write and validation |
                       | boundary (common + service)|
                       +-------------+-------------+
                                     |
                                     v
                       +---------------------------+
                       | Managed Android project   |
                       | (filesystem, own wrapper) |
                       +---------------------------+
```

`core/domain` and `core/common` support every area and are omitted from the diagram for readability.

## Initial CLI Command Architecture

The initial ACLI command set will use thin CLI handlers, application services for orchestration, and reusable engineering engines or supporting components.

| CLI Command | Application Service | Supporting Engines / Components |
|---|---|---|
| `create` | `CreateProjectService` | Project Generation, Template |
| `init` | `InitializeProjectService` | Project Inspection, Configuration |
| `inspect` | `InspectProjectService` | Project Inspection |
| `validate` | `ValidateProjectService` | Project Inspection, Compatibility |
| `deps` | `ManageDependenciesService` | Dependency Management, Compatibility |
| `generate` | `GenerateCodeService` | Code Generation, Template, Project Inspection |
| `doctor` | `DiagnoseEnvironmentService` | Environment Detection, Compatibility |

These names describe proposed responsibilities and service boundaries. They do not require separate Gradle modules or immediate implementation of every component.

### Command Responsibilities

- **create:** Creates a new Android project from a selected template and configuration.
- **init:** Initializes ACLI configuration and project metadata in an existing Android project.
- **inspect:** Examines project structure, configuration, and supported Android technologies without modifying files.
- **validate:** Checks project configuration, dependencies, and compatibility against supported requirements.
- **deps:** Inspects and manages project dependencies and version declarations.
- **generate:** Generates code or project resources based on explicit user input and supported templates.
- **doctor:** Diagnoses the local development environment and reports missing, misconfigured, or incompatible prerequisites.

### Layering Rules

1. CLI command handlers parse arguments, invoke application services, and render results. They must not contain project engineering logic.
2. Application services coordinate use cases, enforce safety policies, and manage interactions between engines and supporting components.
3. Engineering engines perform reusable inspection, generation, dependency, compatibility, and environment-related operations. They must not depend on CLI classes.
4. Configuration and shared infrastructure remain separate supporting components rather than automatically becoming independent engines.
5. All project modifications must pass through the safe-write and validation boundary.

### Composition Root and Dependency Injection

The CLI entry point is the composition root. It constructs the required services and their dependencies using constructor injection rather than global service locators or static registries.

Conceptually:

`Main.kt` → CLI application factory → engines → application services → command handlers

Application services should receive interfaces or contracts where practical, allowing implementations to be replaced and tested independently. CLI handlers should receive application services rather than constructing engines or accessing the filesystem directly.

Manual constructor injection is sufficient for the initial implementation. A dependency injection framework is not required.

### Progressive Implementation

The command architecture is a design boundary, not a requirement to implement every command immediately. ACLI will introduce services and engines as their capabilities become necessary.

The initial repository remains a single Gradle module. Package organization may reflect these boundaries, but additional Gradle modules must only be introduced when actual implementation needs justify them.
## Core flows

### Command execution (read-only example: inspect)

1. The CLI command parses arguments and asks an application service to inspect a project path.
2. The service loads ACLI configuration if present and asks the project inspection engine for project facts.
3. The engine reads project files only and returns a structured project model.
4. The service may pass the model to compatibility or diagnostics logic for derived findings.
5. The CLI renders the result to the terminal; no files are written.

### Mutating flow (create, init, generate, deps, migrations)

1. **Command → application service.** The CLI parses and validates user input, then calls the service. The service loads configuration and project facts.
2. **Planning.** Engines produce a **change plan**: every file to create or modify, with content or diff, rationale, and conflict status. No writes happen during planning.
3. **Safe-write boundary.** The service applies policy (preview by default where appropriate, confirmation for destructive operations, conflict refusal), stages or backs up affected files, and writes atomically where possible.
4. **Validation boundary.** Where feasible, the modified project is validated: compatibility checks first, then the target project's own build/tests through its Gradle wrapper when the command and environment allow. Generated Android projects must be validated with actual builds/tests where feasible, never assumed to work.
5. **Result or rollback.** On success, the CLI reports the changes and verification performed. On failure, the service reports what failed and restores or clearly explains recovery from the staged backup.

### Project creation flow (proposed)

1. Application service resolves generation parameters from CLI input, `acli.yaml` defaults, and user choices.
2. Template engine selects project templates (Kotlin or Java; Compose or XML) and integration inputs.
3. Generator produces a complete change plan for the new project directory, refusing to write into a non-empty conflicting target.
4. Safe-write boundary writes the project; validation attempts a build/test using the generated project's own Gradle Wrapper where feasible; the result is reported honestly, including any checks that could not run.

### Code generation flow (proposed)

1. Service detects the target project (inspection) and loads its ACLI configuration.
2. The relevant integration(s) and generator resolve templates for the requested feature and the project's language/UI toolkit.
3. Generation produces new files and targeted edits to existing files as a change plan.
4. Safe-write boundary applies non-conflicting changes (or stops on conflict), followed by validation.

## Safe-write and validation boundary

Every modification to a managed project passes through this boundary, owned by the application service with support from `core/common`:

- **Plan first.** Changes are represented as data before any filesystem write.
- **Never silently overwrite.** Existing files that would be replaced or edited are detected; conflicts stop the operation or require explicit user action. Unrelated user changes are preserved.
- **Preview and confirmation.** Mutating commands support previewing planned changes; destructive steps require explicit intent.
- **Staging and rollback.** Writes are staged/backed up so a failed validation can be rolled back or recovered.
- **Validation before success.** A mutating command reports success only after its defined validation steps; skipped or impossible validation is stated plainly.
- **Encoding and line endings.** Files are written as UTF-8 with line endings appropriate to the existing file or platform conventions for new files.

## Dependency direction and modularity

- **Inward dependencies.** `apps/acli-cli` depends on `core/*` and engine/integration contracts. Application services depend on `core/domain`, `core/configuration`, `core/common`, and abstractions for engines. Engines depend on `core/domain`, `core/common`, and their own template/integration inputs.
- **Engines never depend on the CLI.** They return structured results and errors; the CLI translates those into terminal output and exit codes.
- **No cycles.** `core/domain` depends on nothing project-specific; `core/common` has no domain policy; integrations do not depend on each other's internals; engines communicate through domain types and service orchestration.
- **Composition root.** Only `apps/acli-cli` knows concrete implementations and wires them together.
- **Progressive adoption.** The tree maps to intended Gradle modules, but modules are introduced when they contain real code and have a clear dependency need. A small Phase 1–2 codebase may keep several areas as packages inside a module before splitting. See [ADR-002](decisions/ADR-002-project-architecture.md).

## Runtime boundary with Android projects

- ACLI runs on the JVM; it is not an Android app and never applies AGP to itself.
- Managed Android projects own their AGP, Kotlin, SDK, and dependency configuration. ACLI reads those files for inspection and validation and proposes changes through change plans.
- Any execution of a managed project's Gradle Wrapper is an explicit, opt-in action configured by the command, with its working directory and arguments controlled by ACLI. Target project code is not executed during inspection.

## Testing seams (planned)

- Pure domain logic and template rendering are unit-tested without a terminal or real project.
- Engines are tested against temporary project fixtures (Gradle files, manifests, Version Catalogs).
- Application services are tested with fake engines and a real or in-memory filesystem boundary.
- CLI behavior is tested through the command layer for arguments, output streams, and exit codes.
- Generated Android projects are validated with real builds/tests where feasible. See [testing.md](development/testing.md).

## Open questions

- Exact Gradle module split and timing (progressive; decided per task).
- Whether `tests/` at the repository root holds only cross-module end-to-end suites and fixtures, or also shared test utilities.
- Error taxonomy and exit-code mapping (ACLI-012).
- Compatibility rule source, format, and update cadence.

## Related documents

- [ADR-002 — Project Architecture](decisions/ADR-002-project-architecture.md)
- [ADR-001 — CLI Technology](decisions/ADR-001-cli-technology.md)
- [ADR-003 — Code Generation](decisions/ADR-003-code-generation.md)
- [docs/development/build-system.md](development/build-system.md)
- [docs/specifications/cli-commands.md](specifications/cli-commands.md)
- [docs/specifications/android-support.md](specifications/android-support.md)
