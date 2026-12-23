# ADR-003: Code Generation

## Status

**Accepted — 2026-12-23**, as amended by [ADR-004](ADR-004-configuration-parsing.md).

- **Approved generation dependencies (not yet added to the build):**
  - `com.squareup:kotlinpoet:2.5.0` — Apache-2.0; verified on Maven Central 2026-12-23. Its POM declares `kotlin-stdlib` `2.5.0` at runtime; verify resolved stdlib alignment with the project's Kotlin plugin when it is added.
  - `com.github.spullara.mustache.java:compiler:0.9.14` — Apache-2.0; verified on Maven Central 2026-12-23; no runtime dependencies declared.
- **Configuration input parsing is not part of this decision.** `acli.yaml` is parsed by the dependency-free loader recorded in [ADR-004](ADR-004-configuration-parsing.md) (schema versions 1 and 2). kotlinx.serialization and a YAML library are not approved by this ADR.
- **No dependency is added by this decision task.** `ACLI-031`/`ACLI-032` add the approved libraries through the Version Catalog when generation code needs them, with build/test verification. No generation code or templates exist yet.
- **Implementation note (2026-12-23):** `ACLI-031` initial `screen` templates and `ACLI-032` integration templates use deterministic Kotlin string builders (no new dependencies); KotlinPoet/Mustache remain approved for later structured generation and are not yet added.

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

## Decision

Use a split generation approach with four parts:

1. **KotlinPoet for structured Kotlin source.** Generate new Kotlin files (and Kotlin code fragments where a structured model is appropriate) through KotlinPoet's API rather than string concatenation. This keeps imports, formatting, and syntax valid by construction and makes generated Kotlin easier to test.
2. **Mustache for template-driven output.** Use logic-less Mustache templates for Java sources, XML layouts/resources, manifests, Gradle Kotlin DSL files/snippets, and other text or configuration artifacts. Templates are versioned assets with metadata (target language, UI toolkit, parameters, expected outputs) managed by the template engine.
3. **Project configuration input (superseded by ADR-004).** `acli.yaml` (schema versions 1 and 2) is read by the dependency-free loader recorded in [ADR-004](ADR-004-configuration-parsing.md). This ADR does not approve kotlinx.serialization or a YAML library; revisit separately if a future schema requires them. Configuration describes *what* to generate; it is not itself a template.
4. **Validation and safe-write as a mandatory boundary.** Every generator produces a **change plan** first. The safe-write boundary applies it only after conflict checks and explicit policy; validation runs feasibility-permitting builds/tests of the managed project through its own Gradle Wrapper. Files are never silently overwritten; existing-file edits are targeted and conflict-aware.

Scope notes:

- KotlinPoet is for Kotlin code. Java, XML, and Gradle files are expected to be Mustache-driven unless a later ADR decides otherwise.
- Approved versions for later addition: `com.squareup:kotlinpoet:2.5.0` and `com.github.spullara.mustache.java:compiler:0.9.14`. Template syntax details and helper APIs remain to implementation.
- Generation logic lives in the generator engine and integrations, not in CLI command handlers ([architecture.md](../architecture.md)).

## Alternatives considered

| Alternative | Why it was considered | Why it is rejected or limited (proposed decision) |
| --- | --- | --- |
| **Raw string concatenation / interpolation for all output** | No dependencies, quick for small snippets | Produces brittle formatting and invalid syntax, complicates imports and escaping, and is hard to test or evolve. Rejected for Kotlin source and large files. |
| **Regex- or patch-based edits for everything** | Could preserve existing files byte-for-byte around edits | Fragile against varied formatting and Gradle DSL shapes; risky for user projects. Targeted edits are acceptable only for narrow, well-understood changes after conflict checks, not as the universal mechanism. |
| **A single template engine for all files (Mustache everywhere)** | One mechanism, simple mental model | Loses syntactic guarantees and structured formatting for Kotlin source; complex Kotlin generation becomes template logic that is harder to validate. |
| **Structured AST generation for non-Kotlin formats** | Maximum syntactic control | KotlinPoet targets Kotlin source, not XML resources or Gradle Kotlin DSL project files; full parsers for every format are heavy and unnecessary for Phase 3–5 goals. |
| **KotlinPoet for Kotlin + Mustache for text formats + dependency-free config input** (accepted) | Each tool fits its artifact type; deterministic and testable; configuration parsing kept dependency-free per ADR-004 | Requires maintaining templates, multiple rendering mechanisms, and validation coverage; accepted as the balance between safety and pragmatism. |

## Consequences

### Positive

- Kotlin source output is syntactically valid and consistently formatted by construction.
- Non-Kotlin artifacts remain easy to author and review as versioned templates.
- A single change-plan/safe-write/validation pipeline gives consistent safety guarantees across generators.
- Configuration is validated independently from templates, with a clear schema and no secrets.

### Tradeoffs and risks

- Additional dependencies (KotlinPoet `2.5.0`, Mustache compiler `0.9.14`) and their maintenance footprint; kotlinx.serialization and a YAML library are not added under this ADR. Each generation dependency is added through the Version Catalog with verification when a task needs it.
- Two generation mechanisms (KotlinPoet and Mustache) plus template metadata require clear ownership and conventions in the generator and template engines.
- Template-driven edits to existing files (Gradle build scripts, manifests) are the riskiest area; they need rigorous conflict detection, previews, and tests.
- Real build/test validation can require network access and an Android SDK; when validation cannot run, the result must say so rather than claim success.
- Deterministic output must be enforced deliberately (stable ordering, fixed formatting/line endings).

### Follow-up actions (not started)

1. Design the change-plan and safe-edit contracts before implementing generation (`ACLI-030`, complete).
2. Add KotlinPoet `2.5.0` and Mustache compiler `0.9.14` to the Version Catalog when the generation engine is implemented (`ACLI-031`/`ACLI-032`), verifying resolved `kotlin-stdlib` alignment.
3. Validate representative generated projects for Kotlin/Java and Compose/XML with real builds/tests where feasible (`ACLI-033`).
4. Revisit this ADR if KotlinPoet/Mustache prove insufficient for a concrete generation need.

## Related documents

- [docs/architecture.md](../architecture.md) — generator, template, and integration responsibilities
- [docs/specifications/project-configuration.md](../specifications/project-configuration.md) — proposed `acli.yaml`
- [docs/specifications/android-support.md](../specifications/android-support.md) — managed project support
- [ADR-002 — Project Architecture](ADR-002-project-architecture.md)
- [docs/development/testing.md](../development/testing.md)
