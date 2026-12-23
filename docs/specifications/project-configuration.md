# ACLI Project Configuration (`acli.yaml`)

> **Status: Draft schema — written by `acli init` and loaded/validated read-only by the schema-v1 loader (`ACLI-024`); no CLI command surfaces it yet.** The loader uses the dependency-free strict YAML subset parser recorded in [ADR-004](../decisions/ADR-004-configuration-parsing.md). No `acli.yaml` file exists in this repository.

## Purpose and scope

`acli.yaml` is the proposed persistent configuration file for a managed Android project. It records the project choices ACLI needs to inspect, validate, generate into, and maintain that project consistently.

- **In scope:** ACLI-specific project metadata and defaults (project identity, language, UI toolkit, intended toolchain versions, template/generation preferences).
- **Out of scope:** Replacing the managed project's own Gradle build files, settings files, or `gradle/libs.versions.toml`. Gradle remains the source of truth for building; `acli.yaml` must stay consistent with it and is validated against it.
- **Never in scope:** secrets or credentials (see [Secrets policy](#secrets-policy)).

## File name and location

| Aspect | Proposal |
| --- | --- |
| File name | `acli.yaml` |
| Location | Project root of the managed Android project (single file per repository; multi-module details are an open question) |
| Encoding | UTF-8 |
| Format | YAML subset parsed by the dependency-free loader (`ACLI-024`, [ADR-004](../decisions/ADR-004-configuration-parsing.md)); no YAML library is added |

`acli init` writes this file and `AcliConfigLoader` validates schema version 1 read-only (`ACLI-024`); no CLI command consumes configuration yet ([cli-commands.md](cli-commands.md)). `acli create` does not yet write `acli.yaml`.

## Draft file format

The following is an illustrative **draft only**; field names, structure, and placeholders may change before implementation.

```yaml
# ACLI project configuration - DRAFT (Proposed).
# No parser or loader is implemented. Version placeholders are illustrative.
version: 1

project:
  name: MyApplication
  package: com.example.myapplication
  applicationId: com.example.myapplication
  language: kotlin        # kotlin | java
  ui: compose             # compose | xml

build:
  gradle: "<gradle-version>"
  agp: "<agp-version>"
  kotlin: "<kotlin-version>"
  jdk: "<jdk-version>"

android:
  compileSdk: "<api-level>"
  minSdk: "<api-level>"
  targetSdk: "<api-level>"

templates:
  set: default

generation:
  tests: true
```

## Schema and field status

All fields are **Proposed / Draft**. "Required" describes the intended rule once a loader exists.

| Field | Purpose | Required (proposed) | Status |
| --- | --- | --- | --- |
| `version` | Schema version for this configuration format | Yes (integer) | **Proposed** |
| `project.name` | Human-readable project name | Yes for generated projects; populated by `init` | **Proposed** |
| `project.package` | Base package/namespace for generated code | Yes for generation | **Proposed** |
| `project.applicationId` | Android application ID | Yes for app modules | **Proposed** |
| `project.language` | Managed project's source language | Yes | **Proposed** |
| `project.ui` | Managed project's UI toolkit | Yes | **Proposed** |
| `build.gradle` | Gradle version selected for the project | Optional; detected from the project when omitted | **Proposed** |
| `build.agp` | Android Gradle Plugin version | Optional; detected when omitted | **Proposed** |
| `build.kotlin` | Kotlin version | Optional; detected when omitted | **Proposed** |
| `build.jdk` | JDK version intended for the project | Optional; detected/validated when omitted | **Proposed** |
| `android.compileSdk` | Android compile SDK level | Optional; detected when omitted | **Proposed** |
| `android.minSdk` | Android minimum SDK level | Optional; detected when omitted | **Proposed** |
| `android.targetSdk` | Android target SDK level | Optional; detected when omitted | **Proposed** |
| `templates.set` | Named template set used by generation commands | Optional (default: `default`) | **Proposed** |
| `generation.tests` | Whether generated features include tests where supported | Optional (default: `true`) | **Proposed** |

Placeholders such as `"<agp-version>"` in the draft are not valid production values; real values must be concrete version strings validated as described below. No specific version numbers are mandated by this specification.

## Validation rules (proposed)

1. **Schema version.** `version` must be present and supported. A file declaring a newer, unsupported version is rejected with a clear error and is **not modified**.
2. **Structure.** The file must be a valid YAML mapping with the expected top-level keys and value types; duplicate keys and malformed YAML are errors.
3. **Required fields.** Fields required for the requested operation must be present (with `init` and `create` populating them from input and detection). Missing values are reported with the field path.
4. **Enumerations.** `project.language` must be one of `kotlin`, `java`; `project.ui` must be one of `compose`, `xml`. All four combinations are intended to be valid.
5. **Identifiers.** `project.package` and `project.applicationId` must be syntactically valid Android package/application ID identifiers. `project.name` must be non-empty and must not contain path separators or control characters.
6. **Versions.** `build.*` values must be syntactically valid versions for their tool. `android.*` values must be valid API levels (or a supported preview identifier if that is added later). Whether a version is *compatible* is decided by compatibility validation, not by schema parsing alone.
7. **Unknown fields.** Unknown fields are rejected or explicitly reported rather than silently ignored (exact policy to be finalized; rejecting typos is the preferred default).
8. **Consistency with the project.** A loader or validating command compares configured values with the managed project's Gradle files and reports mismatches; it does not silently rewrite either side.
9. **Paths.** Any path-valued setting (if added later) must resolve within the managed project root; absolute paths and traversal outside the project are rejected.
10. **Comments and formatting.** When ACLI modifies `acli.yaml`, it produces a previewable change and preserves unrelated content and comments where feasible. It never silently rewrites the file.

## Secrets policy

`acli.yaml` is committed project configuration and **must never contain secrets or credentials**:

- No passwords, API keys, access tokens, private keys, signing keys, keystore passwords, or connection strings containing credentials.
- Signing configuration, SDK paths, and machine-specific settings belong to the managed project's existing local/Gradle/CI mechanisms (for example untracked local properties or CI secret stores), not to ACLI configuration.
- ACLI must not copy values from environment variables or local secret files into `acli.yaml`, must not log them, and must redact sensitive values in errors.

## Versioning and migration

- The top-level `version` field identifies the schema version. The draft starts at `1`.
- Additive, backward-compatible fields may keep the same schema version if old files remain valid; breaking changes require a new schema version.
- Migration of configuration files is planned for the migration engine in Phase 6 ([architecture.md](../architecture.md), [roadmap.md](../roadmap.md)). Until migrations exist, a loader must either support older versions explicitly or refuse with a clear error and leave the file untouched.
- ACLI never silently upgrades or rewrites a user's configuration: migrations are explicit, previewable, and backed up.

## Interaction with planned commands

| Command | Relationship to `acli.yaml` (proposed) |
| --- | --- |
| `acli init` | **Implemented**: creates initial configuration from detected project facts and user overrides; refuses to overwrite an existing file unless `--force`. |
| `acli create` | Does not write `acli.yaml` yet; planned to generate initial configuration for a new project. |
| `acli inspect` / `acli validate` / `acli doctor` | Read configuration when present and compare it with detected project facts; read-only. |
| `acli deps` / `acli generate` | Read configuration for defaults and target conventions; do not modify `acli.yaml` unless an explicit option requests it. |

`acli init` is implemented and writes the file; the schema-v1 loader (`ACLI-024`) validates it read-only, but no command exposes or consumes those values yet ([cli-commands.md](cli-commands.md)).

## Open questions

- Whether multi-module projects need per-module configuration sections or only root-level settings.
- Final unknown-field policy (reject vs. warn) and how deprecations are reported.
- Whether version fields in `acli.yaml` are advisory defaults, recorded baselines, or both.
- Schema documentation format and editor-assist artifacts (if any).

## Related documents

- [docs/architecture.md](../architecture.md) — `core/configuration` responsibilities
- [ADR-003 — Code Generation](../decisions/ADR-003-code-generation.md) — YAML + kotlinx.serialization input
- [docs/specifications/cli-commands.md](cli-commands.md) — command behavior
- [docs/specifications/android-support.md](android-support.md) — managed project support
- [docs/requirements.md](../requirements.md) — FR-009
