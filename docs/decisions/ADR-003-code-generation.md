# ADR-003: Code Generation

## Status

**Proposed** — not formally adopted. **None of this is implemented yet:** KotlinPoet, Mustache, kotlinx.serialization, and any YAML parser are not in the build, and no generation code or templates exist.

## Context

ACLI is planned to generate and modify files in native Android projects:

- Kotlin source files (for example features, screens, view models, and wiring) where structured syntax matters.
- Java source files, XML resources/layouts, manifests, Gradle Kotlin DSL snippets, and other text/configuration files.
- Project configuration input read from the proposed `acli.yaml` (YAML) and managed-project files such as `libs.versions.toml` and Gradle build scripts.

Generation must be **safe, deterministic, and validated**:

- Existing user files must never be silently overwritten; edits to existing files need conflict detection and a change plan.
- Output must not depend on random ordering, timestamps, or machine-specific formatting.
- Generated code is not "done" until validated with actual builds/tests where feasible.
- Project configuration must never contain secrets.

## Decision (proposed)

Use a split generation approach with four parts:

1. **KotlinPoet for structured Kotlin source.** Generate new Kotlin files (and Kotlin code fragments where a structured model is appropriate) through KotlinPoet's API rather than string concatenation. This keeps imports, formatting, and syntax valid by construction and makes generated Kotlin easier to test.
2. **Mustache for template-driven output.** Use logic-less Mustache templates for Java sources, XML layouts/resources, manifests, Gradle Kotlin DSL files/snippets, and other text or configuration artifacts. Templates are versioned assets with metadata (target language, UI toolkit, parameters, expected outputs) managed by the template engine.
3. **YAML + kotlinx.serialization for project configuration input.** The proposed `acli.yaml` project configuration is YAML decoded by a dedicated YAML library (not yet selected) into kotlinx.serialization models and then validated (see [project-configuration.md](../specifications/project-configuration.md)). Configuration describes *what* to generate; it is not itself a template.
4. **Validation and safe-write as a mandatory boundary.** Every generator produces a **change plan** first. The safe-write boundary applies it only after conflict checks and explicit policy; validation runs feasibility-permitting builds/tests of the managed project through its own Gradle Wrapper. Files are never silently overwritten; existing-file edits are targeted and conflict-aware.

Scope notes:

- KotlinPoet is for Kotlin code. Java, XML, and Gradle files are expected to be Mustache-driven unless a later ADR decides otherwise.
- Generation logic lives in the generator engine and integrations, not in CLI command handlers ([architecture.md](../architecture.md)).
- Exact library coordinates, template syntax details, and helper APIs are not chosen by this ADR and are not added to the build yet.

## Alternatives considered

| Alternative | Why it was considered | Why it is rejected or limited (proposed decision) |
| --- | --- | --- |
| **Raw string concatenation / interpolation for all output** | No dependencies, quick for small snippets | Produces brittle formatting and invalid syntax, complicates imports and escaping, and is hard to test or evolve. Rejected for Kotlin source and large files. |
| **Regex- or patch-based edits for everything** | Could preserve existing files byte-for-byte around edits | Fragile against varied formatting and Gradle DSL shapes; risky for user projects. Targeted edits are acceptable only for narrow, well-understood changes after conflict checks, not as the universal mechanism. |
| **A single template engine for all files (Mustache everywhere)** | One mechanism, simple mental model | Loses syntactic guarantees and structured formatting for Kotlin source; complex Kotlin generation becomes template logic that is harder to validate. |
| **Structured AST generation for non-Kotlin formats** | Maximum syntactic control | KotlinPoet targets Kotlin source, not XML resources or Gradle Kotlin DSL project files; full parsers for every format are heavy and unnecessary for Phase 3–5 goals. |
| **KotlinPoet for Kotlin + Mustache for text formats + YAML/kotlinx.serialization input** (proposed) | Each tool fits its artifact type; deterministic and testable | Requires maintaining templates, multiple rendering mechanisms, and validation coverage; accepted as the balance between safety and pragmatism. |

## Consequences

### Positive

- Kotlin source output is syntactically valid and consistently formatted by construction.
- Non-Kotlin artifacts remain easy to author and review as versioned templates.
- A single change-plan/safe-write/validation pipeline gives consistent safety guarantees across generators.
- Configuration is validated independently from templates, with a clear schema and no secrets.

### Tradeoffs and risks

- Additional dependencies (KotlinPoet, Mustache, kotlinx.serialization, a YAML parser) and their maintenance footprint; each must be approved before addition.
- Two generation mechanisms (KotlinPoet and Mustache) plus template metadata require clear ownership and conventions in the generator and template engines.
- Template-driven edits to existing files (Gradle build scripts, manifests) are the riskiest area; they need rigorous conflict detection, previews, and tests.
- Real build/test validation can require network access and an Android SDK; when validation cannot run, the result must say so rather than claim success.
- Deterministic output must be enforced deliberately (stable ordering, fixed formatting/line endings).

### Follow-up actions (not started)

1. Design the change-plan and safe-write contracts before implementing generation.
2. Select and approve dependency versions (with the Version Catalog, `ACLI-010`) when the generation engine is implemented.
3. Validate representative generated projects for Kotlin/Java and Compose/XML with real builds/tests where feasible.
4. Revisit this ADR if KotlinPoet/Mustache prove insufficient for a concrete generation need.

## Related documents

- [docs/architecture.md](../architecture.md) — generator, template, and integration responsibilities
- [docs/specifications/project-configuration.md](../specifications/project-configuration.md) — proposed `acli.yaml`
- [docs/specifications/android-support.md](../specifications/android-support.md) — managed project support
- [ADR-002 — Project Architecture](ADR-002-project-architecture.md)
- [docs/development/testing.md](../development/testing.md)
