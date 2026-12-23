# Multi-Module Diagnostics and Consistency Checks

> **Status: Implemented (`ACLI-035`).** Read-only cross-module diagnostics for multi-module Android projects, surfaced by `acli inspect`, `acli doctor`, and `acli deps`. No target code or Gradle build is executed.

## Scope

- Applies when a project includes at least two modules via `settings.gradle.kts` `include(...)` entries, including nested module paths (`:feature:ui`).
- Compares only literal/detected facts (`Fact.Detected`). Unknown facts from partial or unreadable modules are ignored so incomplete fixtures do not produce false mismatches.
- Single-module projects produce no cross-module findings.
- Read-only and deterministic: diagnostics are sorted by severity, rule code, source path, then message; repeated inspection of identical files returns identical results; no files are written and no scripts/binaries are executed.
- Existing per-module inspection diagnostics remain: `module-outside-root` (ERROR), `missing-module-directory` (WARNING), `missing-module-build-script` (WARNING), `missing-android-manifest` (WARNING), `conflicting-module-configuration` (WARNING), plus the global `plugin-version-conflict` / `plugin-version-missing` diagnostics for AGP/Kotlin versions.

## Diagnostic catalogue

| Rule id | Severity | Surfaced by | Meaning and evidence |
| --- | --- | --- | --- |
| `missing-module-namespace` | `WARNING` | `inspect`, `doctor` | An Android plugin module (`com.android.application`, `com.android.library`, `com.android.dynamic-feature`, `com.android.test`) has no literal namespace. Skipped when `conflicting-module-configuration` or a missing build script already explains the unknown namespace. Source: module build file. |
| `duplicate-module-namespace` | `ERROR` | `inspect`, `doctor` | Two or more modules declare the same detected Android namespace. Source: build file of the first module by name; detail lists every module and build file sharing the namespace. |
| `cross-module-compile-sdk-mismatch` | `WARNING` | `inspect`, `doctor` | Detected `compileSdk` values differ across modules, for example `:app=36, :core=35`. Evidence lists all modules with detected values. |
| `cross-module-target-sdk-mismatch` | `WARNING` | `inspect`, `doctor` | Detected `targetSdk` values differ across modules. |
| `cross-module-min-sdk-difference` | `INFO` | `inspect`, `doctor` | Detected `minSdk` values differ across modules; informational because libraries may intentionally support lower API levels than the app. |
| `cross-module-jdk-version-mismatch` | `WARNING` | `inspect`, `doctor` | Detected Java/JDK target versions differ across modules. |
| `cross-module-plugin-version-mismatch` | `ERROR` | `inspect`, `doctor` | The same non-AGP/Kotlin plugin id is declared with different explicit versions in two or more modules (for example KSP). AGP/Kotlin version mismatches continue to be reported as `plugin-version-conflict`. Evidence lists module/version pairs and the first build file. |
| `conflicting-module-dependency-version` | `WARNING` | `deps`, `doctor` | The same `group:artifact` is declared with different resolved versions across modules (literal or Version Catalog coordinates). `project(...)` dependencies and versionless/BOM-managed coordinates are skipped. Evidence lists versions/modules and the first build file. |

## Command integration

- **`acli inspect`**: includes inspection and cross-module diagnostics in its diagnostics list.
- **`acli doctor`**: merges inspection/cross-module diagnostics, `acli.yaml` findings, compatibility rules (including existing per-module `sdk-level-order` validation), and dependency findings (including `conflicting-module-dependency-version`).
- **`acli deps`**: reports `conflicting-module-dependency-version` alongside per-module dependency reports.
- **`acli validate`**: module-scoped `sdk-level-order` findings identify the module name and build file; cross-module consistency diagnostics are surfaced by `inspect`/`doctor`/`deps` and are not duplicated in `validate`.
- **Exit codes:** `acli doctor` exits `3` when any ERROR finding exists (for example `duplicate-module-namespace` or `cross-module-plugin-version-mismatch`); warnings/info alone exit `0`.

## Maintenance workflows

No mutating multi-module maintenance command is added: all multi-module analysis is read-only. Fixes remain explicit edits or existing safe commands (`deps`, `generate`, `migrate`). Generation continues to target the primary app module.

## Performance expectations

Representative synthetic tree (in `MultiModuleDiagnosticsTest`): 40 modules (1 application + 39 libraries), each with a Kotlin DSL build script, manifest, and 10 Kotlin source files (400 source files total), plus root settings/build and wrapper properties.

- Measured on 2026-12-23 (Windows, JDK 21, warm JVM after fixture creation): `ProjectInspector.inspect` completed in approximately **52 ms**.
- Automated budget: the test asserts inspection completes in under **15,000 ms (15 s)** to catch pathological regressions while tolerating slow CI hosts.
- Safeguards: language detection stops at the first matching source file instead of walking entire source trees; module/diagnostic checks are linear in modules and declared dependencies; inspection performs no network calls or process execution.
- The test also verifies determinism (two inspections return equal results), read-only behavior (SHA-256 snapshot of every file is unchanged), and no target script execution (fake `gradlew`/`gradlew.bat` scripts are not run).

## Limitations

- Convention plugins or dynamically computed namespaces, SDK levels, and plugin versions are not evaluated; unknown facts are skipped rather than guessed.
- Versionless coordinates (BOM-managed) and `project(...)` dependencies are not compared for cross-module version conflicts.
- Nested modules are inspected by directory; Gradle build logic beyond settings `include(...)`, plugin/dependency declarations, and literal Android/SDK/JDK/namespace declarations is out of scope.
- Multi-module project generation or maintenance commands are not implemented.

## Related documents

- [cli-commands.md](cli-commands.md) — `inspect`, `doctor`, `deps`, and `validate` behavior
- [android-support.md](android-support.md) — Android technology support matrix
- [android-project-detection.md](android-project-detection.md) — inspection facts catalogue
- [docs/development/testing.md](../development/testing.md) — automated coverage and performance budget
- [TASK.md](../../TASK.md) — task evidence (`ACLI-035`)
