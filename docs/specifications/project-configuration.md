# ACLI Project Configuration (`acli.yaml`)

> **Status: Implemented — schema version 4 (current).** `acli init` writes schema version 4; `AcliConfigLoader` validates versions 1–4 read-only (`ACLI-024`, `ACLI-043`, `ACLI-046`, `ACLI-049`); `acli migrate` upgrades older files through versioned, previewable migrations `v1 -> v2 -> v3 -> v4` (`ACLI-034`, `ACLI-043`, `ACLI-049`); `acli validate`/`acli doctor` compare configuration with detected facts; `acli generate` uses it as a fallback for package/language/UI; `acli setup` persists structure selections including catalogue v2 state management and catalogue v3 `structure.backend` (`none|firebase|supabase`) with migration `config-v3-to-v4-backend` and zero-secret policy ([backend-options.md](backend-options.md)). The loader uses the dependency-free strict YAML subset parser recorded in [ADR-004](../decisions/ADR-004-configuration-parsing.md). No `acli.yaml` file exists in this repository.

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

`acli init` writes this file and `AcliConfigLoader` validates schema versions 1–4 read-only (`ACLI-024`, `ACLI-043`, `ACLI-049`); `acli migrate` explicitly upgrades older files through `v1 -> v2 -> v3 -> v4` (`ACLI-034`, `ACLI-043`, `ACLI-049`); `acli validate`/`acli doctor`/`acli setup` consume it ([cli-commands.md](cli-commands.md)). `acli create` does not yet write `acli.yaml`.

## File format

The current schema version is 4; versions 1–3 remain readable by the loader and are upgraded explicitly with `acli migrate`.

```yaml
# ACLI project configuration (schema version 4).
version: 4

project:
  name: MyApplication
  package: com.example.myapplication
  namespace: com.example.myapplication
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

structure:
  database: none          # none | room | datastore
  networking: none        # none | retrofit | ktor
  di: none                # none | hilt | koin
  stateManagement: none   # none | viewmodel | orbit | molecule | ballast
  backend: none           # none | firebase | supabase

templates:
  set: default

generation:
  tests: true
```

## Schema and field status

All fields are **Implemented** in the schema-v1–v4 loader. "Required" describes the loader rule.

| Field | Purpose | Required | Status |
| --- | --- | --- | --- |
| `version` | Schema version for this configuration format | Yes (integer; supported: `1`, `2`, `3`, `4`) | **Implemented** |
| `project.name` | Human-readable project name | Yes for generated projects; populated by `init` | **Implemented** |
| `project.package` | Base package for generated code | Yes for generation | **Implemented** |
| `project.namespace` | Android namespace used for resources/generated imports | Yes in schema version 2; absent in version 1 (v1 used `project.package` as the namespace proxy) | **Implemented** |
| `project.applicationId` | Android application ID | Yes for app modules | **Implemented** |
| `project.language` | Managed project's source language | Yes | **Implemented** |
| `project.ui` | Managed project's UI toolkit | Yes | **Implemented** |
| `build.gradle` | Gradle version selected for the project | Optional; detected from the project when omitted | **Implemented** |
| `build.agp` | Android Gradle Plugin version | Optional; detected when omitted | **Implemented** |
| `build.kotlin` | Kotlin version | Optional; detected when omitted | **Implemented** |
| `build.jdk` | JDK version intended for the project | Optional; detected/validated when omitted | **Implemented** |
| `android.compileSdk` | Android compile SDK level | Optional; detected when omitted | **Implemented** |
| `android.minSdk` | Android minimum SDK level | Optional; detected when omitted | **Implemented** |
| `android.targetSdk` | Android target SDK level | Optional; detected when omitted | **Implemented** |
| `structure.database` | Structure selection for local database | Required in schema versions 3–4 (`none\|room\|datastore`) | **Implemented (`ACLI-043`)** |
| `structure.networking` | Structure selection for networking | Required in schema versions 3–4 (`none\|retrofit\|ktor`) | **Implemented (`ACLI-043`)** |
| `structure.di` | Structure selection for dependency injection | Required in schema versions 3–4 (`none\|hilt\|koin`) | **Implemented (`ACLI-043`)** |
| `structure.stateManagement` | Structure selection for state management | Required in schema versions 3–4 (`none\|viewmodel\|orbit\|molecule\|ballast` — [state-management-options.md](state-management-options.md)) | **Implemented (`ACLI-043`, `ACLI-046`)** |
| `structure.backend` | Structure selection for backend provider | Required in schema version 4 (`none\|firebase\|supabase` — [backend-options.md](backend-options.md)); rejected as an unknown field in schema v3 | **Implemented (`ACLI-049`)** |
| `templates.set` | Named template set used by generation commands | Optional (default: `default`) | **Implemented** |
| `generation.tests` | Whether generated features include tests where supported | Optional (default: `true`) | **Implemented** |

Placeholders such as `"<agp-version>"` in the draft are not valid production values; real values must be concrete version strings validated as described below. No specific version numbers are mandated by this specification.

## Validation rules (proposed)

1. **Schema version.** `version` must be present and be one of the supported versions (`1`, `2`, `3`, `4`). A file declaring a newer, unsupported version (for example `5`) is rejected with a clear error and is **not modified**; `acli migrate` refuses it without writes. Older files remain readable and can be upgraded explicitly through `v1 -> v2 -> v3 -> v4`.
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

- The top-level `version` field identifies the schema version. Schema version 1 was the initial format; version 2 added required `project.namespace`; version 3 added the required `structure` selection block; version 4 adds required `structure.backend` (`none|firebase|supabase`).
- Additive, backward-compatible fields may keep the same schema version if old files remain valid; breaking changes require a new schema version. The loader accepts versions `1`–`4`; newer versions are rejected without modification, v1/v2 reject a `structure` block as unknown, v3 requires the 4-field `structure` block and rejects `backend`, and v4 requires the 5-field `structure` block.
- `acli migrate [path] [--dry-run] [--list]` (`ACLI-034`, `ACLI-043`, `ACLI-049`, implemented) runs versioned, contiguous migration steps from the file's declared version to the latest supported version. The current catalogue contains:
  - `config-v1-to-v2-namespace` — `v1 -> v2`, "Add project.namespace": inserts `project.namespace` after `project.package` (preserving comments/order) and bumps `version` to `2`.
  - `config-v2-to-v3-structure` — `v2 -> v3`, "Add structure selections": inserts the all-`none` `structure` block before `templates:` (or appends it), preserving comments/unrelated content, and bumps `version` to `3`.
  - `config-v3-to-v4-backend` — `v3 -> v4`, "Add backend selection": inserts `  backend: none` inside the existing `structure:` block after `stateManagement` (preserving comments/unrelated content) and bumps `version` to `4`; backup is `acli.yaml.v3.bak` for a v3→v4 upgrade. The full chain is `v1 -> v2 -> v3 -> v4`.
- Migrations are explicit and previewable (`--dry-run` and `--list`), applied through the ACLI-030 change-plan/applier boundary with conflict detection, and create a pre-migration backup (`acli.yaml.v<from-version>.bak`) atomically with the migrated file. An existing backup path is a conflict and blocks the migration without writes.
- After applying, the migrated file is validated against the schema; validation failure restores `acli.yaml` and removes the backup. Already-current files are a no-op (idempotent). Newer/unknown schema versions and invalid source files are refused with clear errors and no changes.
- ACLI never silently upgrades or rewrites a user's configuration: migrations are explicit, previewable, and backed up.

## Interaction with planned commands

| Command | Relationship to `acli.yaml` |
| --- | --- |
| `acli init` | **Implemented**: creates schema version 4 configuration from detected project facts (including `project.namespace`, all-`none` structure defaults, and `backend: none`) and user overrides; refuses to overwrite an existing file unless `--force`. |
| `acli migrate` | **Implemented**: lists/previews/applies versioned configuration migrations (`v1 -> v2 -> v3 -> v4` chain); backup, validation, and rollback. |
| `acli create` | Does not write `acli.yaml`; `acli setup` creates schema-v4 configuration for new projects. |
| `acli inspect` / `acli validate` / `acli doctor` | Read configuration when present and compare it with detected project facts; read-only. `validate`/`doctor` accept schema versions 1–4; newer/invalid versions produce `config-invalid` findings. |
| `acli deps` / `acli generate` | Read configuration as a fallback for defaults/target conventions (for example package/language/UI/namespace); they do not modify `acli.yaml`. |
| `acli setup` | **Implemented (`ACLI-043`, `ACLI-046`, `ACLI-049`)**: guided structure selection/reconfiguration including extended state-management options (`orbit`, `molecule`, `ballast`) and catalogue v3 backend (`none|firebase|supabase`, zero-secret); reads/persists schema-v4 `structure` selections and requires current schema or creates v4 when absent (v1/v2/v3 must run `acli migrate` first). Contract: [guided-setup.md](guided-setup.md), [state-management-options.md](state-management-options.md), [backend-options.md](backend-options.md). |

`acli init` writes schema version 4; the loader (`ACLI-024`, `ACLI-043`, `ACLI-049`) validates versions 1–4 read-only; `acli migrate` (`ACLI-034`, `ACLI-043`, `ACLI-049`) upgrades older files explicitly; `acli validate`/`acli doctor` report mismatches between configured `project.namespace` (or `project.package` for v1 files) and detected facts ([cli-commands.md](cli-commands.md)).

## Schema version 3/4 structure selections (`ACLI-042`/`ACLI-043`/`ACLI-049`)

Schema version 3 adds the required top-level `structure` mapping with single-select groups (defaults `none`): `database` (`none|room|datastore`), `networking` (`none|retrofit|ktor`), `di` (`none|hilt|koin`), `stateManagement` (`none|viewmodel|orbit|molecule|ballast`). Full selection/reconfiguration contract: [guided-setup.md](guided-setup.md).

- **Additive extension implemented (`ACLI-045`–`ACLI-046`, 2026-12-25):** `structure.stateManagement` accepts `none|viewmodel|orbit|molecule|ballast` in schema version 3 with no schema bump and no migration step; existing v1/v2/v3 files remain valid, v1/v2 still reject `structure`, and `acli init` / `config-v2-to-v3-structure` stay all-`none`. Contract and verification matrix: [state-management-options.md](state-management-options.md).
- The loader accepts versions `1`–`4`; version 3 requires the complete valid 4-field `structure` block and rejects unknown fields; version 4 requires the complete valid 5-field `structure` block including `backend`; v1/v2 continue to reject `structure`.
- Migration `config-v2-to-v3-structure` inserts all-`none` defaults while preserving comments/unrelated content; `config-v3-to-v4-backend` inserts `backend: none` after `stateManagement`; `acli init` writes version `4`.
- `acli setup` requires the current schema version (v1/v2/v3 must run `acli migrate` first) or creates v4 when config is absent; selections are persisted on apply after confirmation.

## Schema version 4 (`structure.backend`, implemented `ACLI-049`)

Schema version 4 (`ACLI-049`, verified by the real-build matrix in `ACLI-050`; contract in [backend-options.md](backend-options.md)) adds the required `structure.backend` field (`none|firebase|supabase`):

```yaml
version: 4

structure:
  database: none
  networking: none
  di: none
  stateManagement: none
  backend: none           # none | firebase | supabase
```

- **Schema:** `ConfigSchema.VERSION_4 = 4`, `CURRENT_VERSION = VERSION_4`, supported versions `1, 2, 3, 4`. `structure.backend` is required in v4.
- **Loader rules:** v1/v2 reject `structure`; v3 requires the 4-field `structure` and rejects `backend` as an unknown field (strict); v4 requires the complete 5-field `structure` (`database`, `networking`, `di`, `stateManagement`, `backend`) with valid ids. `acli validate`/`acli doctor` accept versions 1–4; newer versions are `config-invalid` findings without modification.
- **`acli init`:** writes schema version 4 with all structure groups `none` (`backend: none` included).
- **Migration:** `config-v3-to-v4-backend` (`v3 -> v4`, "Add backend selection") inserts `  backend: none` inside the existing `structure:` block after `stateManagement` (preserving comments/unrelated content) and bumps `version` to `4`; the chain is `v1 -> v2 -> v3 -> v4` with backup (`acli.yaml.v3.bak` for v3→v4), validation, rollback, and idempotence unchanged.
- **`acli setup`:** requires schema v4; v1/v2/v3 files must run `acli migrate` first (explicit, never implicit). Existing v3 files remain readable by the loader until migrated. Zero-secret policy: `acli.yaml` stores only structure ids, never credentials (`app/google-services.json` or `local.properties` values).
- **Forward compatibility:** older CLI releases reject schema v4 as a newer unsupported version and reject `structure.backend` in v3 as an unknown field.

## Open questions

- Whether multi-module projects need per-module configuration sections or only root-level settings.
- Final unknown-field policy (reject vs. warn) and how deprecations are reported.
- Whether version fields in `acli.yaml` are advisory defaults, recorded baselines, or both.
- Schema documentation format and editor-assist artifacts (if any).

## Related documents

- [docs/architecture.md](../architecture.md) — `core/configuration` and `engines/migration` responsibilities
- [ADR-004 — Configuration Parsing](../decisions/ADR-004-configuration-parsing.md) — dependency-free strict YAML-subset parser
- [docs/specifications/cli-commands.md](cli-commands.md) — command behavior (`init`, `migrate`, `validate`, `doctor`)
- [docs/specifications/state-management-options.md](state-management-options.md) — implemented extended `structure.stateManagement` values and verification matrix (`ACLI-045`–`ACLI-047`)
- [docs/specifications/backend-options.md](backend-options.md) — implemented catalogue v3 `backend` group, schema v4, zero-secret configuration, and verification matrix (`ACLI-048`–`ACLI-050`)
- [docs/specifications/android-support.md](android-support.md) — managed project support
- [docs/requirements.md](../requirements.md) — FR-009
