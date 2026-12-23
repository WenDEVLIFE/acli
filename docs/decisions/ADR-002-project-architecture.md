# ADR-002: Project Architecture

## Status

**Accepted — 2026-12-22.** The repository remains a single root Gradle module (`acli`) with the bootstrapped root CLI entry point in `src/main/kotlin/wendev/acli/Main.kt`. No `apps/`, `core/`, `engines/`, `integrations/`, `templates/`, `tests/`, or `examples/` Gradle modules exist. No speculative Gradle modules should be created; modules will be introduced progressively when real implementation needs justify them.

## Context

ACLI is planned to grow from a single CLI entry point into a tool that creates, inspects, validates, generates, and maintains Android projects. Without boundaries, several problems would appear quickly:

- CLI parsing, terminal output, and exit-code handling would mix with project inspection and file-writing logic, making engines hard to test and reuse.
- Generated Android project concerns (Android Gradle Plugin, Compose/XML, library integrations) could leak into the ACLI runtime, which must remain a plain Kotlin/JVM application.
- A single flat codebase would become difficult to navigate as engines and templates multiply.
- Conversely, splitting everything into Gradle modules up front would create empty, speculative modules and slow early development without adding value.

The architecture needs clear conceptual boundaries, an explicit dependency direction, and a progressive adoption path.

## Decision

Adopt the target area structure and dependency rules described in [docs/architecture.md](../architecture.md), and introduce Gradle modules **progressively** as real code justifies them.

### Target structure (proposed; none of these modules exists today)

```text
apps/
  acli-cli/
core/
  domain/
  application/
  configuration/
  common/
engines/
  project/
  generator/
  dependency/
  compatibility/
  migration/
  template/
integrations/
  compose/
  xml/
  room/
  datastore/
  retrofit/
  ktor/
  hilt/
  koin/
templates/
tests/
docs/
examples/
```

### Boundary rules

1. **`apps/acli-cli`** is the CLI application and the only composition root: argument parsing, terminal output, exit codes, and wiring. No engineering logic and no direct project file writes.
2. **`core/application`** contains use-case services that orchestrate engines and enforce safety policy (planning, preview, confirmation, validation).
3. **`core/domain`** holds pure Kotlin domain types and contracts, with no I/O, CLI, or Android dependencies. **`core/configuration`** owns the proposed `acli.yaml` configuration; **`core/common`** holds shared infrastructure helpers (safe filesystem, process execution, errors) without domain policy.
4. **Engines** (`project`, `generator`, `dependency`, `compatibility`, `migration`, `template`) implement inspection, generation, dependency changes, compatibility validation, migrations, and template management. Engines never depend on the CLI.
5. **Android integrations** (`compose`, `xml`, `room`, `datastore`, `retrofit`, `ktor`, `hilt`, `koin`) contribute library- and UI-specific templates, generation rules, and dependency knowledge. They do not run inside managed Android apps and never bring AGP into the ACLI runtime.
6. **`templates/`** stores versioned template assets. **`tests/`** is reserved for future cross-cutting or end-to-end test suites/fixtures (module-level unit tests stay in each module's `src/test`). **`examples/`** is for example projects and fixtures. **`docs/`** is documentation.
7. **Dependencies point inward:** CLI → application → domain/contracts; engines and integrations depend on core modules and contracts, not on the CLI or on each other's internals. Concrete implementations are wired only in `apps/acli-cli`.
8. **All modifications to managed projects** pass through the safe-write and validation boundary owned by the application layer (see [docs/architecture.md](../architecture.md)).
9. **No AGP on ACLI.** The Android Gradle Plugin belongs only to Android projects ACLI creates, inspects, or manages.

### Progressive adoption

- Today the project stays a single root Gradle module. Packages can reflect the areas as code is added.
- Create a Gradle module only when it contains real code and its boundary reduces coupling or enables independent testing.
- Never create empty modules or directories solely to mirror the tree.
- The first expected splits (subject to task-level design) are CLI runtime vs. core/engines, not the full tree at once.

## Alternatives considered

| Alternative | Why it was considered | Why it is rejected (proposed decision) |
| --- | --- | --- |
| **Single-module monolith** | Simplest for a small project; no Gradle overhead | Would mix CLI, engines, and Android integration concerns over time and make it harder to keep AGP and CLI runtime dependencies separated; kept as the starting point but not the long-term structure. |
| **Technical-layer modules** (for example `cli`, `services`, `models`, `utils`) | Familiar layered layout | Encourages dumping grounds and does not reflect distinct engineering domains (inspection, generation, compatibility); poor fit for independent Android integrations. |
| **Domain/feature-area modules with an app shell** (chosen direction) | Boundaries match actual work; engines and integrations can evolve and be tested independently | More upfront design discipline and inter-module coordination as modules appear; mitigated by progressive adoption. |
| **AGP-based Android project structure** (Android app/library modules) | Common for Android tooling repositories | ACLI is a JVM CLI, not an Android app; applying AGP to the runtime would add Android build requirements and blur the boundary with managed projects. Rejected. |
| **Full module tree immediately** | Matches the target diagram from day one | Creates empty modules, slows the build, and freezes boundaries before real code validates them. Rejected in favor of progressive adoption. |

## Consequences

### Positive

- Clear separation between CLI presentation, orchestration, engines, and Android integrations.
- Engines can be unit- and integration-tested without the terminal; Android-specific knowledge is isolated.
- AGP and Android project concerns stay out of the CLI runtime by construction.
- New Android integrations can be added without changing unrelated engines.

### Tradeoffs and risks

- More concepts for contributors to learn; documentation and code review must reinforce the boundaries.
- Moving code into modules later requires refactoring; keeping packages aligned with the proposed areas from the start reduces churn.
- Module boundaries add build configuration and coordination cost; progressive adoption and "no empty modules" mitigate this.
- Engine contracts must be designed carefully to avoid cycles or CLI leakage.

### Follow-up actions (not started)

1. Establish module boundaries through tasks when real functionality is added (starting with the CLI runtime and inspection engine).
2. Keep [docs/architecture.md](../architecture.md) updated as the structure becomes concrete.
3. Do not create any module tree directories until a task explicitly calls for them.

## Related documents

- [docs/architecture.md](../architecture.md) — full component responsibilities, flows, and dependency direction
- [ADR-001 — CLI Technology](ADR-001-cli-technology.md)
- [ADR-003 — Code Generation](ADR-003-code-generation.md)
- [docs/development/build-system.md](../development/build-system.md)
