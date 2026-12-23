# Compatibility Validation Rules

> **Status: Implemented (`ACLI-025`, rule set `acli-compatibility-rules/1`).** `acli validate [path]` evaluates these rules read-only from inspected project facts and optional `acli.yaml` values. No target code or Gradle build is executed; no AGP is on the ACLI runtime.

## How validation works

- Declared versions are collected from `acli inspect` facts (Gradle wrapper, AGP, Kotlin plugin, JDK target from build scripts, SDK levels per module). If a version is unknown from inspection and a valid `acli.yaml` declares `build.gradle`/`build.agp`/`build.kotlin`/`build.jdk`, the configured value is used as a fallback.
- Rules are declarative data (`engines/compatibility/CompatibilityRules.kt`) and the engine (`CompatibilityValidator`) only evaluates them. No compatibility claims are made outside this catalogue.
- Findings include severity, evidence (file and value), and suggested remediation where applicable. ACLI never rewrites project files.

## Rule catalogue (`acli-compatibility-rules/1`)

Version comparisons are numeric dotted versions (`9.6.0`, `17`); pre-release or non-numeric versions cannot be evaluated and are reported as unknown/informational.

| Rule ID | Applies when | Requires | Severity | Source / notes |
| --- | --- | --- | --- | --- |
| `gradle-min-for-agp-9.5` | AGP `>= 9.5.0` | Gradle `>= 9.6.0` | ERROR | Observed from AGP 9.5.3 plugin version-check failure during template verification (2026-12-22) |
| `gradle-min-for-agp-9.3` | AGP `>= 9.3.0` and `< 9.5.0` | Gradle `>= 9.5.0` | ERROR | Observed from AGP 9.3.0 plugin version-check failure during template verification (2026-12-22) |
| `gradle-min-for-agp-9.0` | AGP `>= 9.0.0` and `< 9.1.0` | Gradle `>= 9.1.0` | ERROR | AGP 9.0 compatibility documentation |
| `jdk-min-for-agp-9` | AGP `>= 9.0.0` | JDK `>= 17` | ERROR | AGP 9.0 compatibility documentation (minimum JDK 17) |
| `kotlin-min-for-agp-9` | AGP `>= 9.0.0` and a Kotlin plugin is declared | Kotlin plugin `>= 2.2.10` | ERROR | Android built-in Kotlin documentation (minimum KGP 2.2.10 with AGP 9.x); skipped when Kotlin is absent |
| `sdk-level-order` | Per module with known SDK levels | `minSdk <= targetSdk <= compileSdk` | ERROR | Android module configuration consistency |

## Unknown and uncovered cases (informational)

| Situation | Rule ID | Severity | Behavior |
| --- | --- | --- | --- |
| AGP version is unknown or unparseable | `agp-unknown` | INFO | Compatibility rules are not evaluated; says why |
| No rule condition matches the declared AGP version (for example AGP 8.x) | `agp-no-rule` | INFO | No compatibility claim is made |
| A required component (Gradle/JDK/Kotlin) is unknown while a rule applies | `<rule-id>-unknown-<component>` | INFO | Reports the unknown fact and reason; does not guess |

## Configuration findings

`acli validate` also loads `acli.yaml` when present:

| Rule ID | Severity | Condition |
| --- | --- | --- |
| `config-invalid` | ERROR | `acli.yaml` is malformed, has unknown fields/duplicate keys, unsupported schema version, invalid identifiers/enums/versions/API levels |
| `config-mismatch` | WARNING | A configured value disagrees with a detected project fact (name, package, applicationId, language, UI, build versions, SDK levels) |

Consistency mismatches are reported without rewriting either `acli.yaml` or the project.

## Exit codes

- `0` — validation completed with no ERROR findings (INFO/WARNING may be present).
- `3` — validation completed with one or more ERROR findings (blocking).
- `1` — operational failure (for example missing/unreadable target).
- `2` — usage error.

## Detection notes and limitations

- JDK target is detected from build scripts (`targetCompatibility`/`sourceCompatibility` with `JavaVersion.VERSION_N`, `jvmTarget`, or `jvmToolchain`); conflicting declarations across modules are reported as unknown.
- Kotlin plugin version detection falls back to other `org.jetbrains.kotlin.*` plugin declarations (for example the Compose compiler plugin) when no platform plugin is declared.
- Only numeric dotted versions are compared; suffixes such as `-beta` are treated as unknown.
- The catalogue covers tested AGP 9.x ranges; AGP 8.x and other combinations are informational until rules with documented sources are added.
- No network or compatibility lookup service is used; rules are offline data reviewed in source.

## Related documents

- [docs/specifications/cli-commands.md](cli-commands.md) — `acli validate` command behavior
- [docs/specifications/android-support.md](android-support.md) — Android technology support matrix
- [docs/specifications/project-configuration.md](project-configuration.md) — `acli.yaml` schema and validation rules
- [docs/architecture.md](../architecture.md) — compatibility validation engine
- [TASK.md](../../TASK.md) — `ACLI-025`
