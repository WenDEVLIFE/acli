# ADR-001: CLI Technology

## Status

**Proposed** — not formally adopted. No CLI library has been added to the build, and no CLI code exists. The current repository still contains only the template `Main.kt`.

## Context

ACLI is a cross-platform command-line tool that will expose multiple commands and nested subcommands (for example `create`, `init`, `inspect`, `validate`, `deps`, `generate`, and `doctor`). It needs:

- A Kotlin/JVM-native CLI framework with typed options/arguments, subcommands, generated help output, and testable parsing.
- Rich but controllable terminal output: styled messages, tables, and clear separation between human output and plain output for scripts and CI.
- A stack that fits the existing Kotlin/JVM Gradle project (JVM toolchain 21) and the proposed architecture in [docs/architecture.md](../architecture.md), where command handlers stay thin and delegate to application services.
- Cross-platform behavior on Windows, macOS, and Linux without bundling an Android runtime.

## Decision (proposed)

Use **Kotlin/JVM with Clikt for command-line parsing and Mordant for terminal output**.

- **Clikt** provides the command hierarchy, typed options/arguments, subcommand routing, and built-in help behavior. Command classes remain thin: parse input, call an application service, render the result, and map failures to exit codes.
- **Mordant** provides terminal rendering (styled text, colors, tables) and terminal capability handling. A single terminal/output abstraction wraps it so command logic does not depend on styling details and can be tested with plain output.
- **Kotlin/JVM** remains the implementation platform; no additional CLI framework or DI container is introduced.

This decision covers the CLI presentation layer only. It does not choose the configuration, serialization, or code-generation libraries (see [ADR-003](ADR-003-code-generation.md)), and it does not authorize adding dependencies by itself: dependency additions happen through the bootstrap task (`ACLI-003` in [TASK.md](../../TASK.md)) with approval.

## Alternatives considered

| Alternative | Why it was considered | Why Clikt + Mordant is proposed instead |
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
- Both libraries are Kotlin-first and fit the existing Kotlin/JVM build and the proposed layer boundaries.

### Tradeoffs and risks

- Adds two third-party runtime dependencies that must be approved, versioned (Version Catalog planned), and kept current.
- Clikt and Mordant abstractions should not leak into application services or engines; the CLI layer needs its own output wrapper to keep tests deterministic.
- Mordant output must degrade cleanly when colors/styling are unsupported, and snapshots of styled output can be brittle — tests should favor plain, stable assertions.
- Library selection is not yet validated by a working prototype; if Clikt or Mordant causes problems during `ACLI-003`, this ADR should be revisited with evidence.

### Follow-up actions (not started)

1. Add approved Clikt and Mordant dependencies and the Gradle `application` plugin (`ACLI-003`).
2. Define the CLI output abstraction and error/exit-code mapping (`ACLI-009`, `ACLI-012`).
3. Update this ADR status only when the decision is formally adopted.

## Related documents

- [ADR-002 — Project Architecture](ADR-002-project-architecture.md)
- [ADR-003 — Code Generation](ADR-003-code-generation.md)
- [docs/specifications/cli-commands.md](../specifications/cli-commands.md)
- [docs/development/build-system.md](../development/build-system.md)
