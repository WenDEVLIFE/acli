# CLI Automation Contract

> **Status: Implemented (`ACLI-036`).** Non-interactive operation, stable stream/exit-code behavior, and opt-in machine-readable JSON output for the CLI. CI runs an automation smoke check on every push (`ACLI-036`).

## Non-interactive behavior

- Commands never prompt for input and never read stdin in normal operation. All choices, confirmations, and destructive operations are explicit options/flags (`--force`, `--dry-run`, `--validate`, etc.).
- Refusals (existing files, conflicts, unsupported projects) fail with a non-zero exit code and a concise stderr message; ACLI never waits for a human response.
- No secrets or credentials are printed; environment variables are not dumped.
- Command output goes to stdout and errors/diagnostic summaries to stderr. Human output uses Mordant styling on interactive terminals (shared `TerminalUi`) and degrades to plain text without ANSI when redirected/captured; `--json` is opt-in and changes only the normal success/finding output of the command.

## Exit-code contract

| Exit code | Meaning | Streams |
| --- | --- | --- |
| `0` | Success, including `--help`, `--version`, dry-run results, already-current migrations, and findings that are WARNING/INFO only | command output (human or JSON) on stdout; stderr empty unless validation/doctor emitted a summary for blocking findings |
| `1` | Operational failure: missing/unreadable target, unsupported project, conflict/duplicate, invalid/unmigratable source, build validation `FAILED`, migration validation rollback, remediation conflict/apply failure/rollback, setup conflict/apply failure/validation rollback/unsafe target/outdated schema | concise error on stderr; stdout empty unless a command prints its JSON result before exiting (see JSON contract) |
| `2` | Usage error: invalid or missing arguments/options, invalid names/packages/values (including invalid `--state` values), unsupported language/UI combinations, `--dry-run` without `--fix`, setup non-TTY/`--json` without explicit selection flags or missing create inputs, unsupported Java/setup combinations (`molecule` on Kotlin+XML, Java structure selections); Clikt parse/usage errors are normalized to `2` | usage/error message on stderr; stdout empty |
| `3` | Blocking findings from `acli validate` or `acli doctor` (one or more `ERROR` findings, including remaining findings after `doctor --fix`) | report (human or JSON) on stdout; short summary on stderr |
| `4` | Unexpected internal exception | concise `Error: unexpected failure: ...` on stderr without a stack trace by default |

## Machine-readable output (`--json`)

Every command/subcommand supports an explicit `--json` flag (documented in `--help`). When enabled:

- stdout contains **exactly one compact JSON object** followed by a newline: UTF-8, no ANSI escapes, no headers, no decorative styling, no pretty-printing.
- Build validation output from `--validate` (Gradle) is streamed to stderr, so stdout still contains only the JSON object.
- Output is deterministic for identical inputs: stable key order, catalog entries and versions sorted by alias/key, diagnostics/findings in their deterministic severity/code/path/message order, modules in declaration order.
- `target` fields are absolute normalized paths using `/` separators.
- On a command outcome (including rollback/validation failure that still produces a result object), the JSON object is written to stdout and the command exits with the documented code; a concise error summary stays on stderr.
- On pre-plan failures (usage errors, missing/unreadable targets, conflicts, unsupported/migratable version refusals) stdout is empty and the error is on stderr.
- `schemaVersion` is `1` for all objects in this document; breaking schema changes require a new value and documentation update.

### Shared JSON shapes

**Fact** (`state` is `detected` | `inferred` | `unknown`):

```json
{"state":"detected","value":"Demo App","source":{"path":"settings.gradle.kts","detail":null},"confidence":"high"}
{"state":"inferred","value":true,"source":{"path":"app/build.gradle.kts","detail":"..."},"reason":"..."}
{"state":"unknown","reason":"..."}
```

**Finding** (`validate`, `doctor`, `deps`):

```json
{"severity":"ERROR","ruleId":"gradle-min-for-agp-9.5","message":"...","file":"gradle/wrapper/gradle-wrapper.properties","value":"gradle=9.3.0, required>=9.6.0","remediation":"..."}
```

**Summary**: `{"total":1,"errors":1,"warnings":0,"info":0}`

**Build validation** (null when not requested): `{"status":"PASSED|FAILED|NOT_RUN","command":["gradlew.bat","..."],"exitCode":0,"reason":null}`

**Remediation result** (additive `remediation` object on `doctor --fix --json`):

```json
{"enabled":true,"dryRun":false,"catalogueVersion":"acli-remediation-catalogue/1","applied":true,"rolledBack":false,"failureMessage":null,"actions":[{"ruleId":"config-mismatch","field":"project.name","configured":"Wrong App","detected":"Demo App","detectedSource":"settings.gradle.kts","status":"applied","reason":null}],"changes":["update acli.yaml: align project.name to 'Demo App' (was 'Wrong App')"]}
```

`status` is one of `fixable`, `applied`, `skipped`, `not-auto-fixable`; `changes` are deterministic `GenerationChangePlan.preview()` strings. `rolledBack: true` includes `failureMessage` and exits `1` after printing JSON.

### Commands

| Command | JSON fields |
| --- | --- |
| `inspect` | `schemaVersion`, `command:"inspect"`, `target`, `projectName` (string Fact), `androidProject` (boolean Fact), `gradleWrapperVersion`/`agpVersion`/`kotlinPluginVersion` (string Facts), `versionCatalog` (`present` boolean Fact, `versions` sorted object, `libraries`/`plugins` sorted by alias), `modules` (`name`, `directory`, `buildScript`, `pluginIds`, `pluginVersions` sorted object, `applicationId`, `namespace`, `languages` (`kotlin`/`java` boolean Facts), `ui` (`compose` boolean Fact, `xmlLayoutCount` integer Fact), `androidSdk` (`compileSdk`/`minSdk`/`targetSdk` integer Facts), `manifest`, `jdkVersion`, `dependencies` (`configuration`, `declaration`, `coordinate` string Fact)), `diagnostics` (`severity`, `code`, `message`, `source` (`path`, `detail`), `remediation`). |
| `validate` | `schemaVersion`, `command:"validate"`, `target`, `valid` (boolean: no ERROR findings), `summary`, `findings`. With ERROR findings: JSON is printed on stdout, stderr gets `Validation failed with N blocking finding(s).`, exit `3`. |
| `doctor` | `schemaVersion`, `command:"doctor"`, `target`, `summary`, `findings`. With `--fix`, adds `remediation` (`enabled`, `dryRun`, `catalogueVersion`, `applied`, `rolledBack`, `failureMessage`, `actions`, `changes`). With ERROR findings: JSON is printed on stdout, stderr gets `Doctor found N blocking finding(s).`, exit `3`; rollback prints JSON then exits `1` with a stderr summary. |
| `deps` (report) | `schemaVersion`, `command:"deps"`, `target`, `catalog` (same shape as inspect `versionCatalog`), `modules` (`name`, `directory`, `buildScript`, `dependencies`), `findings`. Exit `0` even with findings. |
| `deps add\|remove\|update`, `deps catalog add\|update\|remove` | `schemaVersion`, `command` (e.g. `"deps add"`, `"deps catalog add"`), `result` (`dry-run`/`applied`/`rolled-back`), `dryRun`, `applied`, `rolledBack`, `changes` (`path`, `description`), `buildValidation`. Validation failure prints the rolled-back JSON then exits `1` with a stderr summary. |
| `create` | `schemaVersion`, `command:"create"`, `target`, `result` (`created`/`dry-run`), `dryRun`, `files` (relative paths), `buildValidation`. Validation `FAILED` prints JSON then exits `1`. |
| `init` | `schemaVersion`, `command:"init"`, `target`, `configFile:"acli.yaml"`, `overwritten`, `content` (written YAML). Existing file without `--force`: exit `1`, stdout empty, stderr conflict. |
| `generate screen` / `generate integration` | `schemaVersion`, `command` (`"generate screen"`/`"generate integration"`), `result` (`dry-run`/`applied`/`rolled-back`), `dryRun`, `applied`, `rolledBack`, `changes` (`action` `create|update|delete`, `path`, `description`), `buildValidation`. Validation `FAILED` prints rolled-back JSON then exits `1`. |
| `migrate --list --json` | `schemaVersion`, `command:"migrate"`, `action:"list"`, `latestVersion`, `steps` (`id`, `fromVersion`, `toVersion`, `title`, `description`). |
| `migrate --json` | `schemaVersion`, `command:"migrate"`, `result` (`already-current`/`dry-run`/`applied`/`rolled-back`), `alreadyCurrent`, `dryRun`, `applied`, `rolledBack`, `currentVersion`, `targetVersion`, `steps`, `changes` (`action`, `path`, `description`), `backup` (`acli.yaml.v<from>.bak` or null), `validationErrors`. Rollback prints JSON then exits `1` with a stderr summary. |
| `setup --json` | `schemaVersion`, `command:"setup"`, `target`, `mode` (`reconfigure`/`create`), `result` (`applied`/`dry-run`/`no-op`/`rolled-back`), `dryRun`, `currentSelections`, `selections` (`database`, `networking`, `di`, `stateManagement` — state ids `none|viewmodel|orbit|molecule|ballast`), `changes` (deterministic preview strings), `rolledBack`, `failureMessage`, `configFile`, `buildValidation`. Non-interactive requires explicit selection flags (and create inputs for new projects); rollback prints JSON then exits `1`; remaining pre-plan conflicts/refusals leave stdout empty with stderr guidance. **Planned additive field (`ACLI-048` contract; `ACLI-049` implementation):** `selections.backend` and `currentSelections.backend` (`none|firebase|supabase`) when catalogue v3 ships; the document otherwise stays unchanged, includes no secrets/`local.properties` values, and guidance for absent `app/google-services.json` or Supabase keys is value-free. |

### JSON examples

```bash
acli inspect path/to/project --json
acli validate path/to/project --json
acli deps path/to/project --json
acli doctor path/to/project --json
acli create my-app --name MyApp --package com.example.myapp --language kotlin --ui compose --json
acli generate screen Home --path path/to/project --dry-run --json
acli migrate path/to/project --dry-run --json
```

Example success shape (`validate` on a clean project):

```json
{"schemaVersion":1,"command":"validate","target":"/work/demo","valid":true,"summary":{"total":0,"errors":0,"warnings":0,"info":0},"findings":[]}
```

Example error behavior:

```text
$ acli create
(stderr) Usage: acli [<options>] <command> [<args>]...
        Error: missing argument <directory>
        ...
$ echo $?
2
```

## CI smoke usage

The repository CI workflow runs a CLI automation smoke after building (`ACLI-036`):

```bash
./gradlew installDist --console=plain
CLI=build/install/acli/bin/acli
"$CLI" --version
"$CLI" --help > /dev/null
WORK="$(mktemp -d)"
"$CLI" create "$WORK/demo" --name "Demo App" --package com.example.demo --language kotlin --ui compose --json > "$WORK/create.json"
grep -q '"schemaVersion":1' "$WORK/create.json"
"$CLI" init "$WORK/demo" --json > "$WORK/init.json"
"$CLI" inspect "$WORK/demo" --json > "$WORK/inspect.json"
"$CLI" deps "$WORK/demo" --json > "$WORK/deps.json"
"$CLI" validate "$WORK/demo" --json > "$WORK/validate.json"
"$CLI" doctor "$WORK/demo" --json > "$WORK/doctor.json"
"$CLI" migrate --list --json > "$WORK/migrate.json"
set +e
"$CLI" create > /dev/null 2> "$WORK/usage.err"
USAGE_CODE=$?
set -e
[ "$USAGE_CODE" -eq 2 ]
```

The smoke check requires no Android SDK or network; `validate`/`doctor` operate on declared facts of the newly created project. CI also runs a Linux **release-artifact smoke** (`clean releaseArtifacts "-PreleaseVersion=0.0.0-ci"`, `SHA256SUMS` verification, zip extraction, POSIX launcher `--version`/`--help`, `LICENSE`/`NOTICE` presence); see [release.md](../development/release.md).

## Limitations

- JSON is the only structured format; a `--format` option or JSON schema files are not provided.
- Human output uses Mordant styling on interactive terminals and plain text when captured/redirected; exact wording is not a stability guarantee for scripts (use `--json` and exit codes).
- Non-interactive behavior relies on explicit options; ACLI has no interactive prompt mode for arbitrary scripts. `acli setup` prompts only on an interactive TTY when no explicit selection flags/`--json` are supplied; non-interactive/`--json` invocation without explicit selection flags exits `2` with guidance.
- `doctor --fix` is limited to catalogue-v1 supported `config-mismatch` scalar edits in `acli.yaml`; compatibility, dependency, build, manifest, and source findings are never auto-fixed. Default `doctor` remains read-only.
- `acli setup` implements `acli-structure-catalogue/2` (single-select `database`/`networking`/`di`/`stateManagement`, adding `orbit`/`molecule`/`ballast` state management; `molecule` is Kotlin+Compose only; Kotlin-only structure options; schema-v3 `structure` persistence; safe reconfigure/rollback); non-catalogue groups, multi-module/Groovy generation, and automatic removal of hand-edited generated files are not supported. **Planned (`ACLI-048` contract; `ACLI-049`–`ACLI-050`):** catalogue v3 appends the single-select `backend` group (`none|firebase|supabase`) with schema v4 (`structure.backend`, `config-v3-to-v4-backend`) and additive `selections.backend`/`currentSelections.backend` JSON fields. Zero-secret configuration applies: ACLI never writes credentials — Firebase uses a user-supplied `app/google-services.json` (not generated/committed; guidance/preflight only) and Supabase reads project URL + anon key from gitignored `local.properties` into `BuildConfig` with empty defaults, never into `acli.yaml`, generated source literals, logs, or JSON. Contract: [backend-options.md](backend-options.md).
- Unexpected internal exceptions exit `4` with a concise message and no stack trace by default; no verbose stack-trace flag is implemented yet.

## Related documents

- [cli-commands.md](cli-commands.md) — command syntax and behavior
- [compatibility-rules.md](compatibility-rules.md) — validation/doctor rule catalogue
- [multi-module-diagnostics.md](multi-module-diagnostics.md) — multi-module diagnostic rules
- [safe-remediation.md](safe-remediation.md) — `doctor --fix`, `acli-remediation-catalogue/1`, and safety contract
- [guided-setup.md](guided-setup.md) — `acli setup`, `acli-structure-catalogue/1` and `/2`, schema-v3 structure persistence, and reconfiguration contract
- [state-management-options.md](state-management-options.md) — catalogue v2 extended state-management options and verification matrix (`ACLI-045`–`ACLI-047`)
- [backend-options.md](backend-options.md) — planned catalogue v3 backend options (`none|firebase|supabase`), schema v4, zero-secret configuration, and compatibility gate (`ACLI-048`–`ACLI-050`)
- [docs/development/testing.md](../development/testing.md) — automated coverage and CI
- [TASK.md](../../TASK.md) — task evidence (`ACLI-036`, `ACLI-038`–`ACLI-047`)
