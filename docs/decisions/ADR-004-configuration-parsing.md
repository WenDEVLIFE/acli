# ADR-004: Configuration Parsing for `acli.yaml`

## Status

**Accepted — 2026-12-23.** `acli.yaml` schema version 1 is loaded and validated by a dependency-free strict subset parser in `src/main/kotlin/wendev/acli/core/configuration/` (`ACLI-024`). No YAML library is added to the build. [ADR-003](ADR-003-code-generation.md) was still **Proposed** when this decision was made; it was later accepted (2026-12-23) for KotlinPoet/Mustache only, not for YAML parsing.

## Context

`acli init` writes `acli.yaml` (schema version 1) and later commands (`validate`, `deps`, `doctor`, migrations) need to read it. The proposed project configuration format ([project-configuration.md](../specifications/project-configuration.md)) uses a deliberately small YAML shape: a top-level mapping with a `version` scalar, nested `project`, `build`, `android`, `templates`, and `generation` mappings, and scalar values (strings, integers, booleans, comments).

Requirements for parsing:

- Malformed YAML, duplicate keys, unknown fields, unsupported schema versions, invalid enums, invalid identifiers, and invalid version/API-level syntax must produce field-path errors and must never modify the file.
- Parsing must be deterministic and free of secret exposure.
- The project has not approved a YAML/kotlinx.serialization dependency; [ADR-003](ADR-003-code-generation.md) (which originally proposed YAML + kotlinx.serialization for generation) was still Proposed at the time and no dependency may be added speculatively.

## Decision

Use a **dependency-free, strict subset parser** for `acli.yaml` schema version 1:

- Supported syntax: nesting by spaces, mappings (`key: value`), double/single-quoted strings with basic escapes, plain strings, integers, booleans, and comments (`#` outside quotes). Tabs for indentation are rejected.
- Rejected syntax: lists, inline collections, null values, unknown keys, duplicate keys, malformed mapping lines, unexpected indentation, unterminated/malformed quoted strings, and unsupported schema versions.
- `AcliConfigLoader` returns a sealed `ConfigLoadResult` (`Valid`, `Invalid` with field-path errors, `Missing`) and is strictly read-only.
- Typed configuration models live in `core/domain/AcliConfiguration.kt`; schema validation is separate from syntax parsing; a `ConfigConsistencyChecker` compares loaded values with detected project facts without rewriting either side.
- If future schema versions need lists, anchors/aliases, multiline scalars, or full YAML features, this decision must be revisited (with a new or updated ADR) before extending the parser or adding a YAML library.

## Alternatives considered

| Alternative | Why considered | Why rejected for schema version 1 |
| --- | --- | --- |
| **Add a YAML library (for example Kaml/SnakeYAML) with kotlinx.serialization** | Mature parsing of general YAML | Adds unapproved dependencies before ADR-003 is decided; the schema needs only mappings and scalars, so the dependency cost is not justified yet. Revisit if `acli.yaml` grows beyond this subset. |
| **Regex/line-based extraction without a parser structure** | Minimal code | Fragile for nested mappings, comments, and duplicate detection; does not produce reliable indentation/duplicate errors. Rejected. |
| **Dependency-free subset parser (chosen)** | No new dependencies; strict validation tailored to schema v1; deterministic field-path errors | Must be maintained alongside schema changes and cannot parse arbitrary YAML; accepted as the narrow, honest scope for the current draft schema. |

## Consequences

- No build or runtime dependency is added; ADR-003 remains open for Phase 5 generation libraries.
- `acli.yaml` files using unsupported YAML features are rejected with clear errors rather than partially parsed.
- The loader and consistency checker provide the read-only foundation for `acli validate`, `acli deps`, `acli doctor`, and future migrations.
- Schema changes that require richer YAML must revisit this ADR explicitly.
- **Implementation note (2026-12-23, `ACLI-034`):** schema version 2 adds a required `project.namespace` scalar field (copied from `project.package` by migration). The same dependency-free strict subset parser now validates versions 1 and 2 (version 1 remains readable; a v1 file with `namespace` is rejected as unknown; v2 requires a valid namespace); `acli migrate` upgrades v1 files through the versioned migration engine (`engines/migration`) using the existing change-plan boundary. No parser dependency was added.
- **Implementation note (2026-12-25, `ACLI-043`):** schema version 3 adds the required `structure` selection block (`database`, `networking`, `di`, `stateManagement`; all-`none` defaults via `config-v2-to-v3-structure`). The loader accepts versions 1, 2, and 3; v1/v2 reject `structure` as unknown; `acli init` writes v3; `acli setup` persists selections. Parsing remains dependency-free.
- **Implementation note (2026-12-27, `ACLI-049`):** schema version 4 adds the required `structure.backend` field (`none|firebase|supabase`) with migration `config-v3-to-v4-backend` (`v3 -> v4`, "Add backend selection"; chain `v1 -> v2 -> v3 -> v4`). The loader accepts versions 1–4: v1/v2 reject `structure`, v3 keeps the 4-field `structure` block and rejects `backend`, and v4 requires the complete 5-field `structure` block. `acli init` writes v4; `acli setup` requires v4 and persists `backend`. The parser remains dependency-free; no YAML or serialization dependency was added.
