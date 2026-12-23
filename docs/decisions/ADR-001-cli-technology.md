# ADR-001: CLI Technology

## Status

**Accepted** — 2026-12-21 (ACLI-014). Clikt and Mordant are approved for the ACLI CLI runtime. No dependencies have been added to the build yet; implementation starts in the CLI bootstrap task (`ACLI-003` in [TASK.md](../../TASK.md)).

## Context

ACLI is a cross-platform command-line tool that will expose multiple commands and nested subcommands (for example `create`, `init`, `inspect`, `validate`, `deps`, `generate`, and `doctor`). It needs:

- A Kotlin/JVM-native CLI framework with typed options/arguments, subcommands, generated help output, and testable parsing.
- Rich but controllable terminal output: styled messages, tables, and clear separation between human output and plain output for scripts and CI.
- A stack that fits the existing Kotlin/JVM Gradle project (JVM toolchain 21) and the proposed architecture in [docs/architecture.md](../architecture.md), where command handlers stay thin and delegate to application services.
- Cross-platform behavior on Windows, macOS, and Linux without bundling an Android runtime.

## Decision

Use **Kotlin/JVM with Clikt 5.2.1 for command-line parsing and Mordant 3.1.1 for terminal output**.

- **Clikt** provides the command hierarchy, typed options/arguments, subcommand routing, built-in help behavior, and a built-in test helper. Command classes remain thin: parse input, call an application service, render the result, and map failures to exit codes.
- **Mordant** provides terminal rendering (styled text, colors, tables) and terminal capability handling. A single terminal/output abstraction wraps it so command logic does not depend on styling details and can be tested with plain output.
- **Kotlin/JVM** remains the implementation platform; no other CLI framework, DI container, logging framework, or coroutines dependency is approved by this decision.

This decision covers the CLI presentation layer only. It does not choose the configuration, serialization, or code-generation libraries ([ADR-003](ADR-003-code-generation.md), Accepted 2026-12-23 for KotlinPoet/Mustache; configuration parsing per [ADR-004](ADR-004-configuration-parsing.md)). Approval does not add dependencies by itself: they are added in `ACLI-003` and versioned through the Version Catalog once available (`ACLI-010`).

### Approved CLI dependency list

Versions were verified against Maven Central metadata on 2026-12-21. Scope will be `implementation` when the dependencies are added in `ACLI-003`.

| Library | Coordinates | Version | Scope (once added) | License | Notes |
| --- | --- | --- | --- | --- | --- |
| Clikt | `com.github.ajalt.clikt:clikt` | `5.2.1` | `implementation` | Apache-2.0 | Full module, including `clikt-core` and `mordant` transitively; provides `CliktCommand`, built-in help, and the built-in test helper. This is the chosen Clikt artifact. |
| Mordant | `com.github.ajalt.mordant:mordant` | `3.1.1` | `implementation` | Apache-2.0 | All-in-one JVM artifact (depends on `mordant-core:3.1.1`); declared explicitly because ACLI uses its Terminal/output API directly. |

**Not approved (intentionally excluded for now):** `clikt-core` alone (would lose the built-in Mordant features), `clikt-markdown`, `mordant-coroutines`, `mordant-markdown`, the `mordant-jvm-*` interface variants, and `clikt-test` (no such artifact exists; Clikt's test helper is part of the main `clikt` module). No DI container, logging framework, or coroutines dependency is approved by this decision.

**Compatibility note (verified in ACLI-003):** Clikt `5.2.1`'s POM declares `org.jetbrains.kotlin:kotlin-stdlib:2.4.21`, while the project's Kotlin Gradle plugin declares `2.4.10` (Mordant `3.1.1` declares `2.4.10`). During `ACLI-003` verification, Gradle resolved `kotlin-stdlib` to **`2.4.21`** through dependency conflict resolution. `gradlew.bat build`, `run`, `installDist`, and the generated Windows launcher (`acli.bat` and `acli.bat --help` on Java 21) all succeeded.

## Alternatives considered

| Alternative | Why it was considered | Why Clikt + Mordant was chosen |
| --- | --- | --- |
| **picocli** | Mature Java CLI framework with strong subcommand support and Kotlin interoperability | Java-first, annotation-driven style is less idiomatic in Kotlin; terminal styling would still need a separate solution. Positioned as the main fallback if Clikt proves unsuitable. |
| **kotlinx-cli** | Official Kotlin library with minimal dependencies | Smaller command/subcommand and help-generation surface; would require more custom work for nested commands and polished output. |
| **Clikt with raw `println` output or another terminal layer** | Fewer dependencies | Loses Mordant's terminal handling and tables; output code would be hand-rolled and harder to keep consistent across platforms. |
| **Hand-written argument parsing** | No dependency footprint, full control | High maintenance cost for help, validation, error messages, nested commands, and edge cases; not a good use of project effort. |
| **Non-Kotlin/JVM stack (for example Go, Rust, Node.js, .NET)** | Single-binary distribution or different ecosystems | Would abandon the Kotlin/JVM foundation and the KotlinPoet/template ecosystem proposed for code generation, and add a second technology stack. Not aligned with the project direction. |

## Consequences

### Positive

- Idiomatic Kotlin API keeps command definitions concise and testable.
- Built-in help generation and typed parameters support a consistent `--help` experience across commands.
- Mordant covers styled terminal output and capability handling, with room for plain/non-interactive output modes.
- Both libraries are Kotlin-first, Apache-2.0 licensed, and fit the existing Kotlin/JVM build and the proposed layer boundaries.

### Tradeoffs and risks

- Adds two third-party runtime dependencies. They are approved, but must be added through `ACLI-003`, versioned (Version Catalog planned via `ACLI-010`), and kept current.
- Clikt and Mordant abstractions should not leak into application services or engines; the CLI layer needs its own output wrapper to keep tests deterministic.
- Mordant output must degrade cleanly when colors/styling are unsupported, and snapshots of styled output can be brittle — tests should favor plain, stable assertions.
- The selection is approved but not yet validated by a working prototype; if Clikt or Mordant causes problems during `ACLI-003` (including the Kotlin/stdlib compatibility note above), this ADR should be revisited with evidence.

### Follow-up actions (not started)

1. Add Clikt `5.2.1` (`com.github.ajalt.clikt:clikt`), Mordant `3.1.1` (`com.github.ajalt.mordant:mordant`), and the Gradle `application` plugin in `ACLI-003`, verifying Kotlin/stdlib compatibility and recording the resolved stdlib version.
2. Define the CLI output abstraction and error/exit-code mapping (`ACLI-009`, `ACLI-012`).

## Related documents

- [ADR-002 — Project Architecture](ADR-002-project-architecture.md)
- [ADR-003 — Code Generation](ADR-003-code-generation.md)
- [docs/specifications/cli-commands.md](../specifications/cli-commands.md)
- [docs/development/build-system.md](../development/build-system.md)
- [TASK.md](../../TASK.md)
