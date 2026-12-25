# Safe Remediation Contract and Catalogue

> **Status: Implemented and verified (`ACLI-038`–`ACLI-041`).** `acli doctor [path] --fix [--dry-run]` applies catalogue-v1 supported `config-mismatch` scalar edits to `acli.yaml`; default `doctor` remains read-only.

## Purpose

`acli doctor` reports project configuration, compatibility, and dependency findings with evidence and remediation hints, but it never changes files. Safe remediation adds an explicit, opt-in path to apply a small set of **deterministic, catalogue-backed** fixes through ACLI's existing change-plan/safe-write boundary.

The goal is to make simple configuration drift easy to repair without introducing speculative edits, silent rewrites, or AI-generated code.

## Command shape

```text
acli doctor [path] --fix [--dry-run] [--json]
```

- `path` defaults to the current directory; the target must be a recognized native Android project.
- Without `--fix`, behavior, output, and exit codes of `acli doctor [path]` are unchanged and read-only.
- `--fix` opts into catalogue-v1 remediation.
- `--fix --dry-run` plans and previews remediation without writing any file.
- `--json` follows the automation contract: exactly one compact deterministic JSON document on stdout, errors on stderr, no ANSI styling.

`--fix` without a supported remediation is a successful no-op when no blocking findings exist: ACLI reports that no auto-fixable findings were found and writes nothing.

## Remediation catalogue v1

Catalogue identifier: `acli-remediation-catalogue/1`.

### Supported rule: supported `config-mismatch` findings

Catalogue v1 contains one rule family: align supported scalar `acli.yaml` fields with confirmed project facts when `ConfigConsistencyChecker` reports `config-mismatch`.

Supported fields:

| `acli.yaml` field | Detected value used | Notes |
| --- | --- | --- |
| `project.name` | detected project name | requires `Fact.Detected` with high confidence |
| `project.namespace` | primary module namespace | v2+ configuration only; v1 `project.package` namespace proxy is not auto-fixable |
| `project.applicationId` | primary module application ID | requires an unambiguous primary module |
| `project.language` | detected source language | only when exactly one language is detected |
| `project.ui` | detected UI toolkit | only when Compose/XML detection is unambiguous |
| `android.compileSdk` | primary module `compileSdk` | field must already exist in `acli.yaml` |
| `android.minSdk` | primary module `minSdk` | field must already exist in `acli.yaml` |
| `android.targetSdk` | primary module `targetSdk` | field must already exist in `acli.yaml` |
| `build.gradle` | detected Gradle wrapper version | field must already exist in `acli.yaml` |
| `build.agp` | detected Android Gradle Plugin version | field must already exist in `acli.yaml` |
| `build.kotlin` | detected Kotlin plugin version | field must already exist in `acli.yaml` |

Preconditions for an auto-fixable mismatch:

1. The project root contains a readable, schema-valid `acli.yaml` (schema versions `1` and `2` today; future schema versions must be explicitly added to the catalogue).
2. The underlying detected value is `Fact.Detected` (not `Inferred` or `Unknown`) with `Confidence.HIGH`, and its source is recorded by inspection.
3. The detected value is unambiguous: a single primary module for module-derived fields, exactly one detected language, and no mixed Compose/XML ambiguity for `project.ui`.
4. The target field is an existing scalar field in `acli.yaml` whose value can be uniquely identified and replaced without changing unrelated content.
5. The replacement value passes the same validation used for `acli.yaml` (quoted scalar safety, allowed enum values, semantic version/build-version validation, SDK integers).
6. No pre-existing plan conflict exists (see safety below).

Planned edit:

- Update only the scalar value for the mismatched field in `acli.yaml` to the detected value.
- Preserve comments, blank lines, key order, unrelated keys, and the rest of the file byte-for-byte.
- Preserve existing quoting style where the field is quoted; otherwise write the catalogue's canonical scalar representation.
- If multiple mismatched fields are supported, compose all edits into one deterministic `GenerationUpdate` for `acli.yaml` (a single update per path, deterministic field order).

Verification after apply:

- Reload `acli.yaml` with the strict loader; it must remain valid at the same schema version.
- Re-run `DoctorService.diagnose`; each remediated `config-mismatch` field must no longer be reported.
- Report any remaining findings with normal severity/evidence; compatibility findings are recalculated after the configuration update.

### Not auto-fixable in v1

The following are reported explicitly as `not-auto-fixable` (with a reason) and are never modified by `--fix`:

- `config-invalid` findings: syntax/schema errors are not guessed or rewritten; report the validation errors and point to [project-configuration.md](project-configuration.md).
- `config-mismatch` for `project.package` under schema v1 (namespace proxy ambiguity): suggest running `acli migrate` first.
- `config-mismatch` whose detected fact is `Inferred`, `Unknown`, non-high confidence, missing, or conflicting across modules.
- `config-mismatch` for a field that cannot be safely located as a single scalar line, or whose replacement value fails schema validation.
- Compatibility findings (`acli-compatibility-rules/1`), inspection diagnostics, multi-module diagnostics, and dependency findings. These remain advisory; ACLI never guesses version rewrites, dependency changes, manifest edits, or module changes.
- Missing `acli.yaml`: `doctor` can report project diagnostics, but there is no configuration file to remediate; no file is created by `--fix`.
- Non-Android or missing targets: operational error, no writes.

## Plan and operation model

Remediation is planned before any write. The planner consumes project inspection facts, the loaded `acli.yaml`, and consistency mismatches carrying field/configured/detected/source metadata; it does not parse human finding messages.

Conceptual model (names may be refined during implementation):

```text
RemediationPlan(
  catalogueVersion,     // "acli-remediation-catalogue/1"
  targetRoot,
  actions,              // deterministic, ordered by field
  changePlan,           // GenerationChangePlan (at most one update for acli.yaml)
)
RemediationAction(
  ruleId,               // "config-mismatch"
  field,                // e.g. "project.name"
  configuredValue,
  detectedValue,
  detectedSource,
  status,               // fixable | applied | skipped | not-auto-fixable
  reason,               // required when skipped/not-auto-fixable
)
```

- Only supported, precondition-satisfied actions produce `GenerationUpdate` entries in `GenerationChangePlan`.
- Unsupported findings remain in the report with explicit reasons; they do not block supported fixes unless they are unrelated blocking findings that remain after apply.
- Preview lines are deterministic and human-readable, for example:
  `update acli.yaml: align project.name to 'Demo App' (was 'Old Name')`
- `--fix --dry-run` prints the same deterministic plan preview and writes nothing; exit status still reflects remaining findings (see exit codes).

## Safety and change boundary

- **Same boundary as other mutations:** build a `GenerationChangePlan` and apply it with `GenerationPlanApplier.apply`, which performs preflight checks, atomic writes, and rollback/restore support. Use `GenerationPlanApplier.restore` when post-apply validation or re-diagnosis fails.
- **Preflight conflicts:** if `acli.yaml` changed since the plan was computed (content mismatch), or any path escapes the project root, refuse with exit `1` and write nothing.
- **Atomic writes:** never partially write `acli.yaml`; the applier writes via its existing atomic strategy.
- **Byte-for-byte rollback:** if the loader rejects the written config or post-apply re-diagnosis cannot confirm the remediated finding is gone, restore the original `acli.yaml` exactly and exit `1`.
- **No hidden side effects:** remediation never edits build scripts, manifests, source files, dependencies, or creates backup files. Its only possible write is the updated `acli.yaml`.
- **Determinism:** action order, preview lines, JSON ordering, and applied edits are deterministic for identical inputs.
- **Interactive behavior:** no prompts; `--fix` is explicit opt-in and works non-interactively in CI.
- **No secrets:** output contains only existing finding/config values already reported by diagnostics; no environment or secret material is printed.

## Exit codes and stream contract

| Condition | Exit code |
| --- | --- |
| `doctor` without `--fix` | Unchanged: `0` no ERROR findings, `3` blocking findings exist, `1` operational failure, `2` usage |
| `--fix --dry-run` or `--fix` with no errors remaining after apply/no-op | `0` |
| `--fix --dry-run` or `--fix` with ERROR findings still present after planning/apply | `3` |
| conflict, apply failure, or rollback after failed post-apply validation | `1` |
| invalid usage/missing required option combinations | `2` |
| unexpected exception | `4` (existing global mapping) |

- Human findings/preview/summary go to **stdout**; short failure summaries go to **stderr**, consistent with `cli-automation.md`.
- `--json` stdout remains exactly one compact deterministic JSON document; errors stay on stderr.

### `--json` additive shape

Existing `doctor --json` fields remain unchanged (`schemaVersion` stays `1`; additive fields are backwards-compatible). When remediation is requested/attempted, add a `remediation` object:

```json
{
  "enabled": true,
  "dryRun": false,
  "catalogueVersion": "acli-remediation-catalogue/1",
  "applied": true,
  "rolledBack": false,
  "actions": [
    {
      "ruleId": "config-mismatch",
      "field": "project.name",
      "configured": "Old Name",
      "detected": "Demo App",
      "status": "applied",
      "reason": null
    }
  ],
  "changes": [
    "update acli.yaml: align project.name to 'Demo App' (was 'Old Name')"
  ]
}
```

- `status` values: `fixable`, `applied`, `skipped`, `not-auto-fixable`.
- `changes` uses the deterministic `GenerationChangePlan.preview()` strings.
- Existing consumers that ignore unknown fields keep working; docs/tests cover the additive fields.

## Verification and testing requirements (`ACLI-040`)

- Unit tests: catalogue lookup/preconditions, field eligibility/refusal reasons, deterministic plan ordering, scalar edit formatting/quote preservation.
- Service tests: dry-run writes nothing; apply updates only the target scalar(s) and preserves comments/format; no-op when no fixable findings; preflight conflict refusal; loader failure/rollback restores bytes exactly; post-apply re-diagnosis confirms the fixed mismatch is gone; rerun is idempotent.
- CLI tests: default `doctor` unchanged; `--fix`, `--dry-run`, `--json`, help text, exit codes (`0`/`1`/`3`/`2`), unsupported/non-Android/missing targets.
- Automation tests: single-line deterministic JSON with no ANSI, stderr separation, exit-code mapping.
- Representative fixture tests: v1/v2 `acli.yaml` with supported mismatches, ambiguous/multi-module mismatches, invalid config, and unfixable compatibility/dependency findings.

## Verification matrix and evidence (`ACLI-040`/`ACLI-041`)

Environment: Windows, JDK 21 (`%USERPROFILE%\.jdks\temurin-21`), Gradle Wrapper `9.3.0`; verification date 2026-12-25. Commits: implementation `0ba69a2`, verification coverage `dd4ed48`.

| Behaviour / case | Automated coverage | Result |
| --- | --- | --- |
| All catalogue-v1 scalar fields (name, namespace, applicationId, language, ui, build.gradle/agp/kotlin, compileSdk/minSdk/targetSdk) | `RemediationServiceTest` (`applies all catalogue v1 scalar fields...`) | PASS: all applied, quoted/unquoted style preserved, post-fix findings empty |
| Dry-run preview writes nothing | `RemediationServiceTest`, `DoctorCommandTest`, `AutomationContractTest` | PASS: deterministic preview, file unchanged |
| Apply updates only mismatched scalar fields; comments/line endings/unrelated content preserved | `RemediationServiceTest` | PASS: exact expected content; comments and inline comment preserved |
| Remaining blocking finding exits `3` after applying supported fixes | `DoctorCommandTest` (`doctor fix applies supported mismatch but exits 3...`) | PASS: config fixed, blocking compatibility finding reported |
| Schema v1 `project.package` mismatch / unsupported finding reporting | `RemediationServiceTest` | PASS: `not-auto-fixable` with migrate guidance, no writes |
| Conflict after planning refuses apply | `RemediationServiceTest` + `GenerationPlanApplierTest` | PASS: `GenerationConflictException`, concurrent edit untouched |
| Post-apply validation failure rolls back byte-for-byte | `RemediationServiceTest` (post-apply validator seam) | PASS: original bytes restored, actions `skipped`, findings retained |
| Rerun idempotence / clean no-op | `RemediationServiceTest`, `DoctorCommandTest`, `AutomationContractTest` | PASS: no changes, exit `0` |
| `doctor --fix --json` additive shape, one-line deterministic JSON, no ANSI | `AutomationContractTest` | PASS: dry-run/apply/no-op JSON fields and ordering verified |
| Default `doctor` read-only behavior unchanged | Existing `DoctorCommandTest`, `AutomationContractTest`, `DoctorServiceTest` | PASS |
| `--dry-run` without `--fix` usage error | `DoctorCommandTest` | PASS: exit `2`, no writes |
| Docs link integrity | repository link scan | `LINKS_OK` |

Commands verified on Windows/JDK 21:

```powershell
.\gradlew.bat clean test --rerun-tasks --console=plain   # 230 tests, 0 failures
.\gradlew.bat build installDist --console=plain          # BUILD SUCCESSFUL
```

Runtime smoke on a temporary Kotlin+Compose project: `doctor --fix --dry-run` previewed `update acli.yaml: align project.name to 'Demo App' (was 'Wrong App')` without writes; `doctor --fix` updated `acli.yaml`, re-diagnosed with no findings, exit `0`; rerun `doctor --fix --json` emitted a single-line JSON no-op with empty `actions`/`changes`.

Platform limitation: remediation-specific runtime verification was executed on Windows only; macOS/Linux remediation execution was not available in this environment (baseline project macOS validation was completed 2026-12-24). Verification changes only `acli.yaml`; no Android build/device execution is involved.

## Explicit non-goals

- No auto-fix of AGP/Gradle/Kotlin/JDK/SDK compatibility rules, dependency versions, catalog entries, manifests, source, or generated code in catalogue v1.
- No AI-generated patches, no inference from prose remediation text, no silent writes outside `--fix`.
- No migration of `acli.yaml` schema versions inside `doctor --fix`; use `acli migrate`.
- No change to the existing read-only `doctor` contract when `--fix` is absent.

## Related documents

- [cli-commands.md](cli-commands.md) — CLI syntax and exit-code contract
- [cli-automation.md](cli-automation.md) — JSON/stream/non-interactive contract
- [project-configuration.md](project-configuration.md) — `acli.yaml` schema and migrations
- [compatibility-rules.md](compatibility-rules.md) — read-only compatibility rule catalogue
- [TASK.md](../../TASK.md) — Phase 7 tasks (`ACLI-038`–`ACLI-041`)
