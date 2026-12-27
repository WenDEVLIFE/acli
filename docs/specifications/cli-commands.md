# CLI Commands Specification

> **Status: Mixed — root CLI, read-only `inspect`, `validate`, `deps` (report + safe edits), `doctor`, `create`, `init`, `migrate`, `setup`, `generate screen`, and `generate integration` implemented; other commands Proposed.** The CLI runtime is bootstrapped (`ACLI-003`): Clikt `5.2.1`, Mordant `3.1.1`, the Gradle `application` plugin, and a root `acli` command (`AcliCommand`) are **Implemented**. `acli --help`, `acli -h`, and `acli --version` work and are covered by automated tests (`ACLI-004`, `ACLI-005`). **`acli inspect [path]`** is implemented (`ACLI-015`–`ACLI-018`): it reports detected/unknown project facts, declared dependencies, and basic diagnostics read-only from static inspection. **`acli validate [path]`** is implemented (`ACLI-025`) with the versioned compatibility rule catalogue. **`acli deps [path]`** is implemented read-only (`ACLI-026`) with safe `add`/`remove`/`update` and `catalog add`/`update`/`remove` edits (`ACLI-027`). **`acli doctor [path]`** is implemented (`ACLI-028`) consolidating inspection/config/compatibility/dependency diagnostics, with opt-in safe `--fix` remediation (`ACLI-039`). **`acli create`** is implemented (`ACLI-019`–`ACLI-021`, `ACLI-023`) for Kotlin+Compose, Kotlin+XML, and Java+XML projects with conflict-safe writes, `--dry-run`, and optional `--validate`. **`acli init`** is implemented (`ACLI-022`): it writes `acli.yaml` (schema version 4) from detected facts with overrides and refuses overwrites unless `--force`. **`acli migrate`** is implemented (`ACLI-034`, `ACLI-043`, `ACLI-049`): it lists, previews, and applies versioned `acli.yaml` migrations (`v1 -> v2 -> v3 -> v4`) with backup, validation, and rollback. **`acli setup [path]`** is implemented (`ACLI-042`–`ACLI-050`): guided structure selection/reconfiguration (`database`, `networking`, `di`, `stateManagement` including catalogue v2 `orbit`, `molecule`, and `ballast`; catalogue v3 `backend` `none|firebase|supabase`) for new or existing Kotlin Android projects, persisting schema-v4 selections. **`acli generate screen`** is implemented (`ACLI-031`) for Compose/XML screens, and **`acli generate integration`** is implemented (`ACLI-032`) for Room, DataStore, Retrofit, Ktor, Hilt, and Koin. All other feature commands, options, and examples below are **Planned/Proposed** and not runnable.

## Scope

This document defines the initial, high-level behavior of the `acli` command-line interface: global behavior, the planned command surface, safety and error expectations, and cross-platform notes. Exact flag names, option syntax, and output formats are deliberately left open until the corresponding implementation tasks refine them.

Related decisions and tasks:

- CLI technology: [ADR-001](../decisions/ADR-001-cli-technology.md) (Accepted and implemented).
- Command architecture: `ACLI-007` in [TASK.md](../../TASK.md) (documented; [architecture.md](../architecture.md)).
- Error and exit-code conventions: `ACLI-012` (documented below).
- Logging/output conventions: `ACLI-009` (documented in [coding-standards.md](../development/coding-standards.md)).
- Configuration format: [project-configuration.md](project-configuration.md) (Proposed).

## Global behavior

### Executable

The CLI executable is named **`acli`** (proposed; packaging and installation are planned for a later phase).

### Global options (proposed)

| Option | Behavior | Status |
| --- | --- | --- |
| `--help` (and `-h`) | Print global usage, description, and available commands, then exit `0`. Also available on each command to print command help. | **Implemented** (`ACLI-004`) |
| `--version` | Print the ACLI version from a single source of truth, then exit `0`. | **Implemented** (`ACLI-005`) |
| *(no arguments)* | Currently prints a short placeholder banner and a hint to run `acli --help`, then exits `0`. Whether it should print full help instead is still open. | **Implemented** (placeholder) |

Running `acli` directly requires the Gradle-wrapper tasks (`gradlew.bat run`) or the generated distribution (`gradlew.bat installDist`); no installed `acli` executable exists yet.

### Output streams and formatting (agreed, `ACLI-009`)

- **stdout** carries primary command results (reports, tables, generated summaries, help/version output).
- **stderr** carries errors, warnings, and progress/diagnostic messages, so stdout remains script-friendly.
- Styling uses Mordant with graceful degradation when output is not an interactive terminal or when plain output is requested. Piped, captured, or CI output contains no ANSI styling or interactive prompts.
- Verbosity is explicit: default output is concise; `--verbose` adds diagnostic detail on stderr; `--quiet` suppresses non-essential output while keeping errors on stderr. No command parses these flags yet.
- Machine-readable output formats are not specified yet; if added later, they must be explicit and free of decorative styling.
- **Secrets must never be printed**; sensitive values are redacted in output and errors.

### Exit codes (agreed, `ACLI-012`)

These codes are the contract for all commands. The CLI boundary now normalizes Clikt parse/usage errors to `2`, maps command/domain failures to `1`/`2`, and reports unexpected exceptions as exit `4` with a concise stderr message (no stack trace by default). See [cli-automation.md](cli-automation.md) for the machine-readable contract.

| Code | Category | Meaning |
| --- | --- | --- |
| `0` | Success | The requested operation completed and any required validation succeeded. For read-only checks (`validate`, `doctor`), no blocking findings were reported. |
| `1` | Operational failure | A command could not complete for an expected reason: target not found, unsupported project, refused conflict, failed write, external tool failure, or another domain/engine error. |
| `2` | Usage error | Invalid CLI invocation: unknown command or option, missing argument, invalid argument value. |
| `3` | Validation/check failure | A read-only check (`validate`, `doctor`) completed and reported at least one blocking finding. |
| `4` | Unexpected internal error | An unhandled defect or unexpected exception. |

Mapping rules from domain/engine errors to output and exit code:

| Failure category | Stream | Exit code |
| --- | --- | --- |
| Invalid CLI input / usage | stderr (concise usage message) | `2` |
| Missing target / unsupported project / conflict detected / safe-write refusal | stderr (actionable error message) | `1` |
| Validation or diagnostic findings with blocking severity | stdout (the findings report) plus a short stderr summary | `3` |
| Non-blocking findings or advisories only | stdout (the findings report) | `0` |
| External tool failure (for example a target project's wrapper failing) | stderr (message including the failing step; no stack trace by default) | `1` |
| Unhandled exception / internal defect | stderr (short message; stack trace only via an explicit diagnostic mechanism) | `4` |

- Exit codes are reserved: do not reuse them for different meanings. New categories need a documented update to this table.
- Errors preserve causes internally; user-facing messages stay concise and never dump secrets or environment values.
- Signal/termination exits from the JVM (for example `130` on interrupt) are outside this contract.
- **Non-interactive:** commands never prompt or read stdin; choices are explicit options/flags; refusals exit non-zero with a stderr message.
- **Machine-readable output (`--json`, `ACLI-036`):** every command/subcommand supports `--json` for a single compact, deterministic JSON document on stdout (schema version `1`); human output remains unchanged when the flag is absent. Error/stream separation follows the table above. See [cli-automation.md](cli-automation.md) for per-command fields and examples.

## Planned command surface

| Command | Purpose | Reads project | Modifies project | Roadmap phase |
| --- | --- | --- | --- | --- |
| `acli create` | Create a new native Android project from templates | — | Creates a new project directory | Phase 3 |
| `acli init` | Initialize ACLI project configuration (`acli.yaml`) in an existing Android project | Yes | Adds configuration only | Phase 3 |
| `acli inspect` | Inspect project structure, modules, languages, UI toolkit, build setup, and dependencies | Yes | **No** (read-only) | Phase 2 |
| `acli validate` | Validate Kotlin, JDK, Gradle, AGP, and Android SDK compatibility | Yes | **No** (read-only) | Phase 4 |
| `acli deps` | Manage dependencies and Gradle Version Catalog entries | Yes | Yes, through a reviewed change plan | Phase 4 |
| `acli generate` | Generate Android features and source code | Yes | Yes, through a reviewed change plan | Phase 5 |
| `acli doctor` | Diagnose project and build configuration problems | Yes | **No** (read-only) | Phase 2 / Phase 4 |
| `acli migrate` | Apply versioned, previewable `acli.yaml` schema migrations | Yes (configuration only) | Yes, through the change plan with backup/rollback | Phase 6 |

Only `acli`, `acli --help`, `acli --version`, `acli inspect [path]`, `acli validate [path]`, `acli deps [path]` (and `deps add/remove/update`, `deps catalog add/update/remove`), `acli doctor [path]`, `acli create ...`, `acli init [path]`, `acli migrate [path]`, `acli setup [path]`, `acli generate screen <Name>`, and `acli generate integration <name>` exist in code today. All other feature commands are **Planned/Proposed**; none is registered in code.

### `acli create`

- **Status:** **Implemented (`ACLI-019`–`ACLI-021`, `ACLI-023`)** — generates deterministic Android projects; optional `--validate` runs build/test validation through the generated project's own wrapper.
- **Syntax:** `acli create <directory> --name <name> --package <package> [--application-id <id>] --language <kotlin|java> --ui <compose|xml> [--dry-run] [--validate]`
- **Supported combinations:** Kotlin + Compose, Kotlin + XML Views, Java + XML Views. Java + Compose is rejected with exit code `2` and a message pointing to the supported alternatives.
- **Generated content:** Gradle Kotlin DSL build scripts, Gradle Version Catalog (`gradle/libs.versions.toml`), Gradle wrapper (jar, scripts, properties; Gradle `9.6.0`), `.gitignore`, `README`-free source layout with manifest/resources, `MainActivity`, unit test, and ProGuard rules file. Template versions: AGP `9.5.3`, Kotlin `2.4.10` (lowered from `2.5.0` so generated projects stay compatible with Hilt `2.61`; Compose compiler plugin for Compose, aligned KGP for Kotlin XML), compileSdk/targetSdk `36`, minSdk `24`.
- **Safety:** refuses to write into a non-empty target directory (exit `1`) and changes nothing; all conflicts checked before writing; files written through temp files and moved into place with default creation permissions (existing POSIX permissions are preserved on replacement); paths escaping the target directory through `..` or symlinks are rejected; `--dry-run` prints the planned file list without creating the target.
- **Post-create validation (`--validate`):** opt-in; the default command does not run Gradle. When requested (and not `--dry-run`), ACLI runs the generated project's own Gradle wrapper (`gradlew.bat` via `cmd /c` on Windows, `gradlew` elsewhere) with `assembleDebug testDebugUnitTest --console=plain`, in the generated project directory, with a 600-second timeout. Output reports `Build validation: PASSED`, `FAILED`, or `NOT RUN` with the exact command, exit code, and/or reason. Missing wrapper, missing Android SDK (`ANDROID_HOME`/`ANDROID_SDK_ROOT`/`local.properties sdk.dir`, or an existing platform default SDK directory: `~/Library/Android/sdk` on macOS, `~/Android/Sdk` on Linux, `%LOCALAPPDATA%\Android\Sdk` on Windows), or wrapper start failure produce `NOT RUN`. When the SDK is found only in the platform default directory, ACLI exports it as `ANDROID_HOME` for the wrapper process because the Android Gradle Plugin does not fall back to those locations on its own. Gradle output is streamed to stderr so stdout stays parseable (for example with `--json`). Gradle failure or timeout produces `FAILED` and command exit `1`; `NOT RUN` exits `0` and never claims the project builds. `--dry-run --validate` reports `NOT RUN` (nothing written).
- **Purpose (continued scope):** Create a new native Android project from maintained templates.
- **High-level inputs:** target directory; project name; package/application ID; language (`kotlin` or `java`); UI toolkit (`compose` or `xml`); template/option selections.
- **High-level outputs:** a new project following Gradle Kotlin DSL and Version Catalog conventions (see [android-support.md](android-support.md)); a summary of created files; validation results where a build/test was attempted.
- **Safety:** refuses to write into a target that conflicts with existing files; deterministic output; never silently overwrites.

### `acli init`

- **Status:** **Implemented (`ACLI-022`)** — writes `acli.yaml` only; no Gradle build files, source, or resources are modified.
- **Syntax:** `acli init [path] [--name <name>] [--package <package>] [--application-id <id>] [--language <kotlin|java>] [--ui <compose|xml>] [--force]`
- **Behavior:** inspects the target project, requires a recognized native Android project, derives `acli.yaml` schema version `4` from detected facts (`project.name`, `project.package`, `project.namespace`, `project.applicationId`, `project.language`, `project.ui`, detected `build.gradle`/`agp`/`kotlin`, `android.compileSdk`/`minSdk`/`targetSdk`, and an all-`none` `structure` block including `backend: none`), and prints the written configuration. `project.namespace` uses the detected module namespace when available, otherwise the resolved package. Optional overrides replace detected values. Unknown build/Android facts are omitted rather than guessed.
- **Safety:** refuses non-Android/unreadable targets (exit `1`) and existing `acli.yaml` (exit `1`) without writing; `--force` atomically replaces `acli.yaml`. Invalid override values exit `2`. Prints no secrets and never reads environment secrets. Schema versions 1–4 are validated read-only by the loader ([project-configuration.md](project-configuration.md)).
- **Purpose:** Initialize ACLI project configuration in an existing native Android project so later commands can rely on explicit project settings.
- **High-level outputs:** an `acli.yaml` at the project root; a summary of detected facts and written configuration.

### `acli migrate`

- **Status:** **Implemented (`ACLI-034`, `ACLI-043`, `ACLI-049`)** — versioned, previewable `acli.yaml` schema migrations applied through the ACLI-030 change-plan boundary with backup, post-apply validation, and rollback.
- **Syntax:** `acli migrate [path] [--dry-run] [--list]` (path defaults to the current directory).
- **Scope:** configuration files only (`acli.yaml`); project build/dependency migrations are not implemented yet.
- **Migration catalogue (versioned, contiguous steps, latest schema version 4):**
  - `config-v1-to-v2-namespace` (`v1 -> v2`, "Add project.namespace"): inserts `project.namespace` after `project.package` (copying `project.package` when absent), preserving comments and unrelated content, and bumps `version` to `2`.
  - `config-v2-to-v3-structure` (`v2 -> v3`, "Add structure selections"): inserts the all-`none` `structure` block before `templates:` (or appends it), preserving comments/unrelated content, and bumps `version` to `3`.
  - `config-v3-to-v4-backend` (`v3 -> v4`, "Add backend selection", implemented `ACLI-049`): inserts `  backend: none` inside the existing `structure:` block (after `stateManagement`, preserving comments/unrelated content) and bumps `version` to `4`; the chain is `v1 -> v2 -> v3 -> v4` and the latest schema version is `4`; v3→v4 backup is `acli.yaml.v3.bak`. Contract/evidence: [backend-options.md](backend-options.md).
- **Behavior:** `--list` prints the available migration steps and latest schema version without touching files. Otherwise the command reads `acli.yaml`, plans all steps from the declared version to the latest supported version, and prints a preview (`create acli.yaml.v<from>.bak` + `update acli.yaml`). Validation runs both on the plan output (before writing) and on the written file after apply; output reports `Validation: PASSED` and `Backup: acli.yaml.v<from>.bak`. `--dry-run` prints the plan without writing.
- **Conflicts and failures:** missing target/`acli.yaml`, invalid/missing `version`, invalid source configuration, and unsupported older versions exit `1` without modifying files. A declared schema version newer than supported (for example `5` with latest `4`) is refused with a clear message and no changes. An existing backup path (`acli.yaml.v<from>.bak`) is a preflight conflict and blocks the migration without writes. If post-apply validation fails, the applied changes are rolled back (`acli.yaml` restored, backup removed), the report says `Rolled back migration after failed validation:` with `Validation: FAILED`, and the command exits `1`.
- **Idempotency:** if `acli.yaml` is already at the latest schema version, nothing is written (no backup) and the command prints `already at schema version <n>; no migration needed.` with exit `0`.
- **Validation:** after apply, `acli.yaml` must load and validate at the target schema version; otherwise the change plan is restored. Other commands never migrate implicitly.
- **Safety:** change plan first; backup created atomically with the migrated file; conflict refusal before writing; no silent upgrades; backup path uses the *from* version so repeated migrations of future versions use distinct backups.

### `acli inspect`

- **Status:** **Implemented (`ACLI-015`–`ACLI-018`)** — read-only, static file inspection; no target code or Gradle build is executed.
- **Purpose:** Report a read-only, structured understanding of an Android project.
- **Inputs:** positional project path (default: current directory).
- **Outputs implemented:** Android project detection, modules, Gradle wrapper version, AGP and Kotlin plugin versions (including Version Catalog aliases), Version Catalog presence and entries, per-module `applicationId`, `namespace`, Kotlin/Java source presence, Compose signals, XML layout count, `compileSdk`/`minSdk`/`targetSdk`, manifest presence, declared dependencies (configuration, declaration, resolved coordinate where statically known), and diagnostics with severity, code, evidence source, and remediation. Each fact is reported as detected, inferred, or unknown with its source; unknown facts state why they could not be determined.
- **Still planned for this command:** output formatting options (such as machine-readable output); Version Catalog bundle expansion.
- **Failure and exit behavior:** missing or non-directory target prints an error to stderr and exits `1`. Diagnostics reported by `inspect` do not fail the command (exit `0`); they are informational findings, not a validation gate (see [Exit codes](#exit-codes-agreed-acli-012)).
- **Safety:** strictly read-only; does not execute project code or builds.
- **Multi-module diagnostics (`ACLI-035`):** for multi-module projects, diagnostics include cross-module consistency checks (duplicate/missing module namespaces, differing `compileSdk`/`targetSdk`/`minSdk`/JDK targets, shared non-AGP/Kotlin plugin version mismatches) with module-scoped messages and build-file evidence; unknown facts from partial modules are ignored. See [multi-module-diagnostics.md](multi-module-diagnostics.md).

### `acli validate`

- **Status:** **Implemented (`ACLI-025`)** — read-only compatibility validation. Rule catalogue: [compatibility-rules.md](compatibility-rules.md).
- **Syntax:** `acli validate [path]` (path defaults to the current directory).
- **Purpose:** Validate compatibility of declared Kotlin, JDK, Gradle, AGP, and Android SDK versions.
- **Behavior:** Inspects the project read-only, loads `acli.yaml` if present (invalid config becomes a `config-invalid` ERROR finding; consistency mismatches become `config-mismatch` WARNING findings), collects declared versions from inspection with `acli.yaml` build-version fallback, and evaluates the versioned rule set `acli-compatibility-rules/1`.
- **Outputs:** Findings with severity (`ERROR`/`WARNING`/`INFO`), rule ID, message, evidence (`file` and `value`), and suggested remediation. Unknown or uncovered versions are reported as informational, never guessed. Per-module `sdk-level-order` findings include the module name, module build file, and declared min/target/compile values in multi-module projects (read-only).
- **Exit codes:** `0` when no ERROR findings (WARNING/INFO allowed); `3` when at least one ERROR finding exists (report on stdout, short error summary on stderr); `1` for operational failures (missing/unreadable target); `2` for usage errors.
- **Safety:** read-only; never executes target builds or project code and never rewrites versions or `acli.yaml`. Fixes, if offered later, are explicit separate modifications.

### `acli deps`

- **Status:** **Read-only report (`ACLI-026`) and safe modification actions (`ACLI-027`) implemented.**
- **Report syntax:** `acli deps [path]` (path defaults to the current directory).
- **Implemented report outputs:** Version Catalog presence, versions, libraries, and plugins; per-module dependency list with configuration name, declaration, and resolved coordinate where statically known (literal, `platform(...)`, `project(...)`, `kotlin(...)`, catalog alias); unknown/dynamic notations show reasons. Findings: `duplicate-dependency`, `conflicting-dependency-version`, `conflicting-module-dependency-version` (WARNING; same artifact with different resolved versions across modules), `missing-catalog-alias`, `missing-version-catalog` (WARNING), `unresolved-dependency` (INFO), `duplicate-catalog-entry`, `invalid-catalog-entry` (WARNING), each with file/value evidence and remediation. The report exits `0` even with WARNING/INFO findings; missing/unreadable target exits `1`.
- **Modification syntax (implemented):**
  - `acli deps add <group:artifact:version> [--module <module>] [--configuration <name>] [--path <dir>] [--dry-run] [--validate]`
  - `acli deps remove <group:artifact:version> [--module <module>] [--configuration <name>] [--path <dir>] [--dry-run] [--validate]`
  - `acli deps update <group:artifact> --version <newVersion> [--module <module>] [--configuration <name>] [--path <dir>] [--dry-run] [--validate]`
  - `acli deps catalog add <group:artifact:version> --alias <alias> [--path <dir>] [--dry-run] [--validate]`
  - `acli deps catalog update <alias> --version <newVersion> [--path <dir>] [--dry-run] [--validate]`
  - `acli deps catalog remove <alias> [--path <dir>] [--dry-run] [--validate]`
- **Modification behavior:** computes a deterministic edit plan before writing. `--dry-run` prints the planned edits without touching files. Literal edits target single-line declarations in the module's dependencies block (creating the block when absent); catalog edits target inline `[libraries]`/`[plugins]` entries and their inline `version` or `version.ref` in `[versions]`. Unrelated content and comments are preserved; unsupported declaration forms, duplicates, missing aliases/targets, malformed catalog syntax, dynamic versions, and file-changed-since-plan conflicts are refused with actionable errors (exit `1`; invalid input exits `2`).
- **Validation and rollback:** `--validate` runs the project's own wrapper (`assembleDebug testDebugUnitTest`) after applying edits and reports `Build validation: PASSED|FAILED|NOT RUN` with command/exit code/reason. `FAILED` rolls back the applied edits and exits `1`; `NOT RUN` keeps edits and exits `0` without claiming the project builds.
- **Safety:** preserving unrelated declarations; refusing duplicates/conflicts; preview before writing; atomic file replacement with rollback; no silent overwrites; compatibility checks where relevant. The read-only report modifies no files or caches and executes no target builds.

### `acli generate`

- **Status:** **`screen` generator (`ACLI-031`) and integration generator (`ACLI-032`) implemented; catalogue and validation matrix documented (`ACLI-033`)**; broader feature catalogue pending.
- **Syntax (implemented):**
  - `acli generate screen <Name> [--path <dir>] [--package <package>] [--dry-run] [--validate]`
  - `acli generate integration <name> [--path <dir>] [--package <package>] [--dry-run] [--validate]`
- **Purpose:** Generate features and source code into an existing managed project, adapting to its detected language, UI toolkit, package/namespace, and conventions.
- **Implemented catalogue (`screen`):**
  - **Kotlin + Compose:** creates `src/main/kotlin/<package>/ui/<Name>Screen.kt` with a `@Composable <Name>Screen` using Material 3.
  - **Kotlin + XML Views:** creates `src/main/res/layout/<snake_name>.xml`, `src/main/kotlin/<package>/ui/<Name>Activity.kt`, and registers the Activity in `AndroidManifest.xml` before `</application>`.
  - **Java + XML Views:** creates the layout, `src/main/java/<package>/ui/<Name>Activity.java`, and the manifest registration.
  - **Java + Compose:** rejected with exit `2` and a clear message (unsupported combination).
- **Implemented catalogue (`integration`, `<name>` is `room`, `datastore`, `retrofit`, `ktor`, `hilt`, or `koin`; Kotlin projects only, Java rejected with exit `2`):**
  - **Room:** catalog `room-runtime`/`room-ktx`/`room-compiler` `2.8.5` + `ksp` plugin `2.3.16`; app plugin `ksp`; `implementation` runtime/ktx, `ksp` compiler; `data/local/AppDatabase.kt` with `@Entity ExampleItem`, `@Dao ExampleItemDao`, `@Database AppDatabase`.
  - **DataStore:** catalog `androidx-datastore-preferences` `1.3.0`; `implementation` dependency; `data/local/UserPreferences.kt` with a `preferencesDataStore` delegate and dark-mode preference flow.
  - **Retrofit:** catalog `retrofit` + `retrofit-converter-gson` `3.0.0`; `implementation` both; `data/remote/ApiClient.kt` with `ExampleApi` and `ApiClient` (`Retrofit.Builder` + `GsonConverterFactory`).
  - **Ktor:** catalog `ktor-client-core`/`ktor-client-okhttp`/`ktor-client-content-negotiation`/`ktor-serialization-kotlinx-json` `3.5.4` (latest compatible with compileSdk `36`; 3.6.x pulls OkHttp 5.5.x requiring compileSdk 37); `implementation` all four; `data/remote/HttpClientFactory.kt` with `HttpClient(OkHttp)` + `ContentNegotiation` JSON.
  - **Hilt:** catalog `hilt-android`/`hilt-compiler` `2.61` + `hilt` plugin `2.61` + shared `ksp` plugin `2.3.16`; app plugins `ksp`/`hilt`; `implementation` Hilt + `ksp` compiler; `AppApplication.kt` with `@HiltAndroidApp`; registers `android:name="<package>.AppApplication"` on `<application>` in `AndroidManifest.xml`.
  - **Koin:** catalog `koin-android` `4.2.2` (plus `koin-androidx-compose` for Compose projects); `implementation` dependency(ies); `di/AppModule.kt` with `val appModule = module { ... }`.
  - Version Catalog entries are appended to `[libraries]`/`[plugins]` with inline versions; app module build changes are inserted after the Android application plugin declaration and `dependencies {`.
- **Behavior:** inspects the project read-only, loads valid `acli.yaml` as a fallback for package/language/UI (invalid `acli.yaml` blocks generation with exit `1`), resolves the app module, and builds a deterministic `GenerationChangePlan` (create/update/delete + preview) applied through the ACLI-030 safe-edit boundary. `--dry-run` prints the preview without writing. Conflicts (existing generated files, missing manifest, ambiguous/missing anchors, unreadable files, duplicate/conflicting catalog entries, plugin alias/id conflicts, existing build-file dependency references, an existing manifest `android:name`, missing catalog/build files) are refused with exit `1`; invalid names/packages/unsupported combinations exit `2`; missing/non-Android targets exit `1`. Multiple text edits to the same file (catalog, build file) are composed into one update; shared plugin requirements (for example KSP for Room and Hilt) are reused when already declared with the expected id.
- **Validation and rollback:** `--validate` runs the project's own wrapper (`assembleDebug testDebugUnitTest`) after applying changes and reports `Build validation: PASSED|FAILED|NOT RUN` with command/exit code/reason. `FAILED` restores the pre-generation files and exits `1`; `NOT RUN` keeps changes and exits `0` without claiming the project builds.
- **Safety:** change plan first; conflict detection for existing files and catalog/build entries; targeted edits that match the target file's line endings; preview; validation through builds/tests where feasible; never silently overwrites; paths escaping the project root (including through symlinks) are refused with exit `1`. Templates use deterministic Kotlin string builders; KotlinPoet/Mustache remain approved by ADR-003 for later structured generation and are not yet added.
- **Validation matrix:** supported combinations, automated matrix coverage, real-build results (Windows, JDK 21, Android SDK, 2026-12-23; macOS arm64, JDK 21, default Android SDK, 2026-12-24), and explicit not-validated notes are recorded in [generation-matrix.md](generation-matrix.md). Java+Compose and Java integrations are unsupported; Groovy DSL, custom catalogs, multi-module generation, Linux real builds, instrumentation tests, and release builds are not validated.

### `acli doctor`

- **Status:** **Implemented (`ACLI-028`; safe remediation `ACLI-039`)** — consolidated diagnostics, read-only by default, with opt-in catalogue-v1 `config-mismatch` remediation via `--fix`.
- **Syntax:** `acli doctor [path] [--fix [--dry-run]] [--json]` (path defaults to the current directory).
- **Purpose:** Diagnose project configuration, compatibility, and dependency issues and report actionable findings; optionally apply supported deterministic `acli.yaml` fixes.
- **Behavior:** inspects the project once and merges: inspection diagnostics (`no-gradle-project`, missing settings/wrapper/manifest/module files, versionless/conflicting plugins, conflicting module configuration), `acli.yaml` findings (`config-invalid` ERROR, `config-mismatch` WARNING), compatibility findings (`acli-compatibility-rules/1`), and dependency findings (`duplicate-dependency`, `conflicting-dependency-version`, `missing-catalog-alias`, `missing-version-catalog`, `unresolved-dependency`, `duplicate-catalog-entry`, `invalid-catalog-entry`). Findings are prioritized by severity (`ERROR` → `WARNING` → `INFO`) with file/value evidence and remediation. With `--fix`, applies only catalogue-v1 supported `config-mismatch` scalar fixes to `acli.yaml` (comments/quoting preserved, conflicts preflighted, atomic write, byte-for-byte rollback on post-apply validation failure, re-diagnosis after apply); `--dry-run` previews only and writes nothing; non-auto-fixable findings are reported explicitly. `--json` adds the additive `remediation` object documented in [safe-remediation.md](safe-remediation.md).
- **Exit codes:** without `--fix`: `0` when no `ERROR` findings (warnings/info allowed); `3` when one or more `ERROR` findings exist (report on stdout, short stderr summary); `1` for operational failures (missing/unreadable target or target not recognized as a native Android project); `2` for usage errors. With `--fix`: `0` when no blocking findings remain or no-op; `3` when blocking findings remain; `1` for conflict/apply failure or rollback after failed validation; `2` for usage errors (including `--dry-run` without `--fix`).
- **Safety:** read-only by default; in `--fix` mode the only possible write is supported `acli.yaml` scalar edits through the change-plan/applier boundary (rollback restores original bytes). Never executes target builds or project code and never modifies other project files. Local JDK/SDK installation is not probed; only declared project facts are diagnosed.
- **Multi-module diagnostics (`ACLI-035`):** `doctor` also reports cross-module consistency findings (duplicate/missing namespaces, SDK/JDK/plugin version mismatches, and `conflicting-module-dependency-version` from the dependency report) with severity, evidence, and remediation; `acli doctor` exits `3` when any ERROR finding exists. See [multi-module-diagnostics.md](multi-module-diagnostics.md).
- **Safe remediation (`ACLI-038`–`ACLI-039`):** catalogue `acli-remediation-catalogue/1` auto-fixes only supported `config-mismatch` fields backed by HIGH-confidence detected facts; compatibility/dependency findings and unsafe/ambiguous mismatches remain not auto-fixable. Contract and safety details: [safe-remediation.md](safe-remediation.md).

## Guided setup (`ACLI-042`–`ACLI-050`)

- **Status:** **Implemented (`ACLI-042`–`ACLI-050`)** — guided single-select structure selection/reconfiguration for existing and new projects, with schema-v4 persistence, catalogue v2 extended state-management options, and catalogue v3 `backend` options. Contracts, catalogues, routing, UX, JSON, and verification matrices: [guided-setup.md](guided-setup.md), [state-management-options.md](state-management-options.md), [backend-options.md](backend-options.md).
- **Syntax:** `acli setup [path] [--database <none|room|datastore>] [--networking <none|retrofit|ktor>] [--di <none|hilt|koin>] [--state <none|viewmodel|orbit|molecule|ballast>] [--backend <none|firebase|supabase>] [--name <name>] [--package <package>] [--application-id <id>] [--language <kotlin|java>] [--ui <compose|xml>] [--dry-run] [--validate] [--json]` (`path` defaults to the current directory).
- **Routing:** existing recognized Android project → guided reconfiguration (current structure loaded from schema-v4 `acli.yaml`; v1/v2/v3 must be migrated first); missing/empty directory → create-new-project flow plus setup; non-empty non-Android directory → safe refusal (exit `1`). Existing Java projects and Java structure selections are refused per contract (exit `2`); Java+XML creation allows only all-`none` selections.
- **Catalogue v1 (`acli-structure-catalogue/1`):** `database` (`none|room|datastore`), `networking` (`none|retrofit|ktor`), `di` (`none|hilt|koin`), `stateManagement` (`none|viewmodel`); single-select groups; shared KSP/plugin reuse; deterministic `AppViewModel` scaffold for `viewmodel`.
- **Catalogue v2 (`acli-structure-catalogue/2`, implemented `ACLI-045`–`ACLI-047`):** extends `stateManagement` additively in schema v3 to `none|viewmodel|orbit|molecule|ballast` (Orbit MVI `12.0.1`, Molecule `2.3.0`, Ballast `5.1.0`); single-select order `none`, `viewmodel`, `orbit`, `molecule`, `ballast`; `--state` accepts all five ids, the interactive prompt is `State management (none, viewmodel, orbit, molecule, ballast)`, and `selections.stateManagement` writes the chosen id with no new JSON fields. `molecule` is Kotlin+Compose-only (Kotlin+XML refused with exit `2`, no writes). Each option generates one deterministic scaffold and pinned dependencies with shared-dependency reuse; switching/removal follows the same conflict/rollback/no-op rules. Contract and verification matrix: [state-management-options.md](state-management-options.md).
- **Catalogue v3 (`acli-structure-catalogue/3`, implemented `ACLI-049`, verified `ACLI-050`):** appends a single-select `backend` group (`none|firebase|supabase`) after `stateManagement` in fixed order `none`, `firebase`, `supabase`. `--backend` accepts those ids (invalid value exits `2`); the interactive prompt appends `Backend (none, firebase, supabase)` after `State management`; `selections.backend` and `currentSelections.backend` are included in `--json`. Firebase uses BoM `35.3.0` (`firebase-auth` `25.0.0`, `firebase-firestore` `27.3.0`), Google Services plugin `4.6.0`, `missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN`, and generates `data/backend/FirebaseProvider.kt` + `FirebaseSampleRepository.kt`; Supabase uses `supabase-kt` `3.8.0` (`auth-kt`, `postgrest-kt`), shared/reused or added `ktor-client-okhttp` `3.5.4`, serialization plugin `2.4.10`, desugaring `2.1.5`, and generates `data/backend/SupabaseProvider.kt` + `SupabaseSampleRepository.kt`. Zero-secret: setup prints value-free guidance (human output only) when Firebase lacks `app/google-services.json` or `supabase.url`/`supabase.anonKey` are absent from `local.properties`; ACLI never writes credentials, `google-services.json`, or `local.properties`, and `--json` contains no secrets. Schema v4 and `config-v3-to-v4-backend` are required (v1/v2/v3 must migrate first). Both providers are valid for Kotlin+Compose and Kotlin+XML. Contract and verification matrix: [backend-options.md](backend-options.md).
- **Interactive/non-interactive:** TTY-only prompts/confirmation on explicit `acli setup` invocation; explicit selection flags (or `--json`) use non-interactive mode; non-TTY/`--json` without explicit selection flags exits `2` with guidance and never prompts. Explicit flags override current selections while unspecified existing groups preserve current selections.
- **Safety and re-run:** additions/removals/composed through `GenerationChangePlan`/`GenerationPlanApplier`; removal only for unmodified generated output (hand-edited conflicts refuse without writes); idempotent no-op reruns; optional `--validate` failure rolls back files (existing) or removes created files (new) and exits `1`; cancellation writes nothing.
- **JSON/output:** `--json` emits single compact deterministic document (`command:"setup"`, `mode`, `result`, `dryRun`, `currentSelections`, `selections` including `backend`, `changes`, `rolledBack`, `failureMessage`, `configFile`, `buildValidation`); exit codes `0` success/no-op/dry-run/cancel, `1` conflict/apply/validation/unsafe target/outdated schema, `2` usage/unsupported/invalid option value/non-TTY without flags, `4` unexpected.

## Planned examples (not runnable)

The following illustrate the intended command shape. `acli --help`, `acli --version`, `acli inspect [path]`, `acli validate [path]`, `acli deps [path]`, `acli doctor [path]`, `acli create ...`, `acli init [path]`, `acli migrate [path]`, `acli setup [path]`, `acli generate screen <Name>`, and `acli generate integration <name>` are runnable today (for example through `gradlew.bat run --args="inspect ."`). The remaining commands are **planned examples; not runnable**, and command names, arguments, and options may change before implementation.

```bash
# Runnable today:
acli --help
acli --version
acli inspect
acli inspect path/to/project
acli validate
acli validate path/to/project
acli deps
acli deps path/to/project
acli doctor
acli doctor path/to/project
acli deps add com.example:lib:1.0 --path path/to/project --dry-run
acli create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose
acli create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --validate
acli create my-app --name MyApp --package com.example.myapp --language java --ui xml --dry-run
acli init
acli init path/to/project --language kotlin --ui compose
acli migrate --list
acli migrate path/to/project --dry-run
acli migrate path/to/project
acli setup path/to/project --dry-run
acli setup path/to/project --database room --networking retrofit --di hilt --state viewmodel
acli generate screen Home --path path/to/project --dry-run
acli generate integration room --path path/to/project --dry-run
acli generate integration hilt --path path/to/project --validate

# Planned examples - NOT runnable. These commands do not exist yet.
acli create my-app --language kotlin --ui compose
acli init
acli inspect
acli validate
acli deps add androidx.core:core-ktx --module app
acli generate screen Home --package com.example.myapp
acli doctor
```

## Safety and error expectations

These expectations apply to every command and are **Proposed** until implemented:

- **Read-only means read-only.** `inspect`, `validate`, and `doctor` never modify project files.
- **Plan before write.** Every modifying command computes a change plan, checks for conflicts, and refuses to silently overwrite existing files. Existing-file edits are targeted and preserve unrelated content.
- **Explicit intent for destructive operations.** Deletions or overwrites require explicit user action/confirmation; in non-interactive environments they require explicit flags (exact design TBD).
- **Validation before success.** Modifying commands report success only after their defined validation steps. If validation could not run (for example no Android SDK or no network), the output says so plainly; generated projects are never claimed to work without validation.
- **Actionable errors.** Failures explain what went wrong, where (file/field where applicable), and what the user can do next. Errors go to stderr with a documented non-zero exit code; stack traces are not shown by default.
- **No secrets.** ACLI never stores secrets in configuration and redacts sensitive values in output.
- **Recoverable changes.** Failed writes or failed validation leave clear recovery information (staged/backed-up files) and avoid leaving half-applied silent corruption.

## Cross-platform notes

- ACLI targets Windows, macOS, and Linux on the JVM (cross-platform support is proposed; the current wrapper build and generated-project validation have been verified on Windows and macOS; Linux CI runs the automated test suite).
- Paths are handled natively on each platform; output and generated content do not assume Unix-only path separators or shell utilities.
- Terminal styling degrades cleanly when output is redirected, captured in CI, or unsupported by the terminal.
- Commands intended for automation must not require interactive prompts when explicit options are supplied (exact non-interactive contract TBD).

## Out of scope for this initial specification

- Exact option/flag names, aliases, and output schemas.
- Packaging and installation instructions for the `acli` executable.
- Detailed diagnostics/rule catalogues, template catalogues, and compatibility matrices.
- Shell completion and plugins.

## Related documents

- [docs/requirements.md](../requirements.md) — FR-001 through FR-013
- [docs/roadmap.md](../roadmap.md) — phasing of commands
- [docs/specifications/project-configuration.md](project-configuration.md)
- [docs/specifications/android-support.md](android-support.md)
- [docs/specifications/generation-matrix.md](generation-matrix.md)
- [docs/specifications/state-management-options.md](state-management-options.md) — implemented extended state-management catalogue v2 and verification matrix (`ACLI-045`–`ACLI-047`)
- [docs/specifications/backend-options.md](backend-options.md) — implemented catalogue v3 `backend` group, `--backend`, schema v4, zero-secret configuration, and verification matrix (`ACLI-048`–`ACLI-050`)
- [docs/specifications/multi-module-diagnostics.md](multi-module-diagnostics.md)
- [docs/specifications/cli-automation.md](cli-automation.md)
- [docs/architecture.md](../architecture.md)
- [TASK.md](../../TASK.md) — operational tasks
