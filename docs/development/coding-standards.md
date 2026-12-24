# Coding Standards

> **Status:** Current enforcement is minimal: `kotlin.code.style=official` is set in `gradle.properties`. No linter, formatter plugin, or static analysis tool (such as ktlint or detekt) is configured. Conventions described as *proposed* or *planned* are team agreements for upcoming code and are not yet tool-enforced.

## Current vs. proposed at a glance

| Area | Current state | Proposed / planned |
| --- | --- | --- |
| Kotlin style | Official Kotlin code style enabled in Gradle properties | Consistent with official style; conventions below |
| Java | No Java sources in ACLI | Conventions for generated Java Android code (planned) |
| Linters / formatters | None configured | Not planned in the current baseline; add only through an approved task |
| Error handling | Structured errors mapped at the CLI boundary (validation/doctor findings, conflict exceptions, Clikt errors with documented exit codes) | Continue mapping expected failures to concise messages and documented exit codes (`ACLI-012`) |
| Dependency injection | None used | Constructor injection; composition root at CLI entry |
| Logging / terminal output | Shared Mordant-based `TerminalUi` theme (colors, bold labels, severity/status badges, section rules); commands print through Clikt `echo` | Mordant-based terminal output (implemented, ADR-001); conventions below (`ACLI-009`) |
| Code organization | Single root module, `src/main/kotlin/wendev/acli/` (`Main.kt`, `AcliVersion.kt`, subpackages) | Boundaries from [architecture.md](../architecture.md) (proposed) |
| Documentation | README/docs baseline | KDoc for public API; ADRs and specs updated with changes |

## Kotlin conventions (ACLI codebase)

- Follow the **official Kotlin code style** (`kotlin.code.style=official`). Use four-space indentation, standard Kotlin formatting, and the project's existing file layout.
- Keep files and functions focused. Prefer small, single-purpose functions and clear names over clever abstractions.
- Use `val` by default; use `var` only when mutation is necessary and locally contained.
- Prefer immutable data and explicit domain types over passing raw strings or maps between layers.
- Use explicit return types for public API and non-trivial functions; let simple local expressions infer.
- Avoid platform types (`!`) and unchecked casts at boundaries. Handle nullable values explicitly with `when`, safe calls, or early returns.
- Use wildcard imports only with a documented reason; keep imports explicit and remove unused imports.
- Do not leave commented-out code or template comments in production files.
- Use Kotlin idioms (sealed types for results/errors, data classes for value objects, `when` exhaustiveness) rather than Java-style patterns.
- Keep dependencies on third-party libraries behind the layers that need them (see [architecture.md](../architecture.md)); `core/domain` should stay pure Kotlin.
- No global mutable state or service locators.
- Do not add linter, formatter, or style plugins without an approved task. `kotlin.code.style=official` is a Gradle property, not an auto-formatter.

## Java conventions (planned — generated Android projects)

ACLI itself is Kotlin. Java conventions apply to Java source code **generated for managed Android projects** once Java support is implemented (Phase 3/5).

- Follow standard Java naming and formatting conventions consistent with the Android project and its existing code.
- Generate idiomatic Java for the project's configured language level; do not emit Kotlin-only constructs.
- Match the target project's package structure, annotations, and dependency set.
- Generated Java must compile; validate via the managed project's build where feasible.
- Exact Java style rules and any formatter configuration are **planned** and will be finalized with the code generation engine (see [ADR-003](../decisions/ADR-003-code-generation.md)).

## Naming conventions

| Element | Convention | Example (proposed) |
| --- | --- | --- |
| Packages | lowercase, reverse-DNS or project namespace | `wendev.acli.cli` (project namespace `wendev.acli`) |
| Classes / interfaces / objects | `UpperCamelCase`, noun phrases | `ProjectInspector`, `ChangePlan` |
| Functions / properties | `lowerCamelCase`, verb phrases for functions | `inspectProject()`, `resolveTemplate()` |
| Constants / enum entries | `UPPER_SNAKE_CASE` (enum entries may use Kotlin style) | `MAX_RETRIES` |
| Test classes | `<Subject>Test` mirroring the production package | `ProjectInspectorTest` |
| Test functions | descriptive behavior names | `reports missing settings file` |
| CLI commands | lowercase words; subcommands kebab-case if multi-word (proposed) | `inspect`, `deps`, `doctor` |
| Config keys (`acli.yaml`) | `lowerCamelCase` | `applicationId`, `minSdk` |
| Gradle tasks | camelCase via Gradle conventions | `build`, `test` |
| Task IDs | `ACLI-NNN` | `ACLI-006` |
| Branch names | `type/ACLI-NNN-short-description` | `feat/ACLI-004-help-command` |

## Error handling

- **Do not silently swallow failures.** Catch exceptions only where you can handle them meaningfully; never use empty `catch` blocks or log-and-continue for operations that affect user files.
- **Preserve causes.** When wrapping an exception, keep the original as the cause so diagnostics are traceable.
- **Use structured errors.** Domain and engine layers return or throw explicit, typed errors (for example invalid input, unsupported project, conflict detected, validation failed, external tool failure) rather than generic strings.
- **Map errors at the CLI boundary.** Command handlers translate structured failures into user-facing messages and documented exit codes (see [cli-commands.md](../specifications/cli-commands.md); exit-code conventions are tracked as ACLI-012).
- **No stack traces by default.** Expected user errors get concise, actionable messages. Stack traces are for unexpected internal defects and should be available only through an explicit diagnostic/verbose mechanism (planned).
- **Fail safely.** A failed operation must not leave a managed project half-written without a recovery path; use the safe-write/rollback boundary from [architecture.md](../architecture.md).
- **Close resources** deterministically (use `use` for streams, readers, and other closeable resources).
- **Validate at the edges.** Validate CLI arguments, config values, and parsed project data close to where they enter the system; do not rely on callers to pass valid data deeper in.

## Dependency injection boundaries

- **No DI framework is in use.** Do not add Hilt, Koin, Spring, Guice, or another container to ACLI itself. (Hilt and Koin are planned Android integrations for *generated/managed projects*, not ACLI runtime dependencies.)
- **Constructor injection.** Classes receive their collaborators through constructors; avoid hard-coded instantiation of engines/services inside business logic.
- **Composition root at the CLI entry point.** `apps/acli-cli` (once it exists) constructs concrete implementations and wires services, engines, configuration, and integrations.
- **Depend on abstractions at layer boundaries.** Application services depend on engine contracts and domain types; engines do not reach back into the CLI or into each other's concrete implementations.
- **Keep test seams real.** Interfaces/contracts at engine and filesystem boundaries exist so tests can substitute fakes or temporary directories without mocking everything.

## Logging and terminal output

These conventions are **agreed** (`ACLI-009`). The CLI runtime uses a shared Mordant-based `TerminalUi` theme (colors, bold labels, severity/status badges, section rules) through Clikt's `echo`; apply the same helpers in all new commands and keep the plain fallback intact.

- **Separate primary output from diagnostics.** Command results go to **stdout**; errors, warnings, and progress/diagnostic messages go to **stderr** so scripts can consume stdout reliably. Help and version output may use stdout, as Clikt does.
- **Human output uses Mordant.** Styling (color, emphasis, badges, section rules) is applied through the shared `TerminalUi` theme where supported, and degrades cleanly when output is not an interactive terminal or when a plain/no-color mode is requested.
- **Plain and non-interactive output.** When stdout/stderr is not an interactive terminal (piped, captured, or running in CI) or when a plain mode is requested, output must contain no ANSI escape sequences or decorative styling. Do not emit interactive prompts or progress animations in non-interactive environments; use stable line-oriented text instead.
- **Machine-readable output is explicit.** If structured output (for example JSON) is added, it must not be mixed with human banners or styling; keep it opt-in per command.
- **Verbosity is controlled.** Default output is concise. `--verbose` adds diagnostic detail on stderr; `--quiet` suppresses non-essential output while keeping errors on stderr. Verbosity must be an explicit option, not an environment-dependent surprise. (The flags are the convention for future commands; no command parses them yet.)
- **Never print secrets.** Tokens, passwords, keystore credentials, environment dumps, and sensitive file contents must not appear in logs, errors, or generated output. Redact values that might be sensitive.
- **No logging framework yet.** Do not add one speculatively; terminal output goes through the CLI/Mordant layer. Revisit only with an approved task.

## Code organization

- Follow the proposed boundaries in [architecture.md](../architecture.md) and [ADR-002](../decisions/ADR-002-project-architecture.md): CLI command handling stays thin, application services orchestrate, engines perform inspection/generation/validation, and integrations contribute Android-library-specific knowledge.
- **Current reality:** a single root Gradle module with `src/main/kotlin/wendev/acli/Main.kt` and `src/main/kotlin/wendev/acli/AcliVersion.kt`, plus `src/test/kotlin/wendev/acli/AcliHelpTest.kt`. Do not create modules or packages ahead of real code.
- Commands must not write project files directly; mutating operations go through the application service and safe-write/validation boundary.
- Keep generated Android project concerns out of the ACLI runtime; never apply AGP to ACLI.
- Tests mirror the production package structure under `src/test/kotlin/`.
- Place reusable test fixtures under `src/test/resources/` or generate them in temporary directories; do not place fixtures in the repository root.

## Documentation standards

- **KDoc for public API.** Public classes, interfaces, and functions in ACLI code should have KDoc describing purpose, parameters, return values, and notable failure modes. Internal helpers need comments only where intent is non-obvious.
- **Comments explain why.** Do not narrate obvious code; explain constraints, tradeoffs, and non-obvious behavior.
- **Update docs with behavior.** Keep [README.md](../../README.md), [docs/specifications](../specifications/cli-commands.md), [docs/architecture.md](../architecture.md), and the development docs consistent with code changes.
- **Record decisions as ADRs.** Significant technology, architecture, or generation decisions go in [docs/decisions](../decisions/ADR-001-cli-technology.md) with Status, Context, Decision, Alternatives considered, and Consequences. ADRs remain **Proposed** until formally adopted.
- **Label status accurately.** Use **Implemented**, **Planned**, and **Proposed**. Never describe proposed behavior as current.
- **Evidence in `TASK.md`.** Mark a task complete only with recorded evidence (files, commands run, observed results).
- **Relative links only.** Link between docs with relative Markdown paths and verify the targets exist.
- **Defaults for generated artifacts and docs:** technical documentation, code comments, identifiers, CLI messages, and generated UI text default to English unless the project being extended explicitly uses another language.

## Related documents

- [AGENTS.md](../../AGENTS.md) — mandatory rules for AI agents
- [CONTRIBUTING.md](../../CONTRIBUTING.md) — contribution workflow
- [testing.md](testing.md) — testing strategy
- [build-system.md](build-system.md) — Gradle conventions
- [docs/architecture.md](../architecture.md) — proposed architecture
