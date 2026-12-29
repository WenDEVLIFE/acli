# AGENTS.md — Engineering Instructions for AI Coding Agents

This file defines how AI coding agents must work in the ACLI repository. It applies to every agent and tool operating on this codebase. Human contributors should also follow [CONTRIBUTING.md](CONTRIBUTING.md); the rules here and there are intentionally aligned.

## Project identity

- **Name:** ACLI — Android Command Line Interface
- **Positioning:** Android Project Engineering CLI
- **Tagline:** Create. Configure. Engineer. Maintain.
- **Purpose:** a CLI to create, configure, inspect, validate, generate, and maintain native Android projects.
- **Current state:** Phases 1–10 complete (all planned tasks `ACLI-001`–`ACLI-054`); Phase 10 Gradle Plugin and Distribution complete (`ACLI-051`–`ACLI-054`, 2026-12-27: Gradle plugin `io.github.wendevlife.acli`, multi-module build, publishing config/runbook, macOS/Linux consumer verification; v1.2.1 plugin id aligned to `io.github.wendevlife.acli`; Maven Central artifacts published; Gradle Plugin Portal approval pending); Phase 8 Extended State Management Options complete 2026-12-25 (`ACLI-045`–`ACLI-047`: catalogue v2 `orbit`/`molecule`/`ballast` state management); Phase 9 Firebase, Supabase, and Backend Support complete 2026-12-27 (`ACLI-048` contract complete 2026-12-25; `ACLI-049` implementation; `ACLI-050` tests/docs/verification — [docs/specifications/backend-options.md](docs/specifications/backend-options.md): catalogue v3 `backend` group `none|firebase|supabase`, schema v4 + `config-v3-to-v4-backend`, zero-secret configuration, Firebase/Supabase client + sample repository scaffolds, Windows real builds verified, macOS backend real builds not executed); **v1.2.1** is published at https://github.com/WenDEVLIFE/acli/releases/tag/v1.2.1 (first release **v1.0.0**: https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0). ACLI is licensed under the **Apache License 2.0** (`LICENSE`, `NOTICE`). The repository contains the Kotlin/JVM Gradle scaffold with the `application` plugin, Gradle Wrapper `9.3.0`, JVM toolchain 21, the Version Catalog (`gradle/libs.versions.toml`), Clikt `5.2.1` and Mordant `3.1.1`, the root CLI entry point (`src/main/kotlin/wendev/acli/Main.kt` with `AcliCommand`, `--help`, `-h`, `--version`), read-only `acli inspect [path]`, `acli validate [path]` compatibility rules (`ACLI-025`), `acli deps [path]` report (`ACLI-026`) plus safe `deps add/remove/update` and `deps catalog add/update/remove` edits (`ACLI-027`), `acli doctor [path]` consolidated diagnostics (`ACLI-028`), `acli create` (with optional `--validate`), `acli init [path]` generating `acli.yaml`, the `acli.yaml` schema v1/v2/v3/v4 loader/validator (`ACLI-024`, `ACLI-043`, `ACLI-049`), the generation change-plan/safe-edit boundary (`ACLI-030`), `acli generate screen <Name>` (`ACLI-031`), and `acli generate integration <name>` for Room, DataStore, Retrofit, Ktor, Hilt, and Koin (`ACLI-032`; ADR-003 accepted for KotlinPoet/Mustache, not yet added; templates use deterministic string builders), plus `acli migrate [path]` for versioned, previewable `acli.yaml` schema migrations (`ACLI-034`, `ACLI-043`, `ACLI-049`; schema v2 adds `project.namespace`, schema v3 adds required `structure`, schema v4 adds required `structure.backend`; loader accepts versions 1–4; migrations `v1 -> v2 -> v3 -> v4`; backup/validation/rollback), guided `acli setup [path]` structure selection/reconfiguration (`ACLI-042`–`ACLI-050`; catalogue v2 extended state management `none|viewmodel|orbit|molecule|ballast`, Orbit MVI/Molecule/Ballast scaffolds; catalogue v3 `backend` `none|firebase|supabase`, Firebase/Supabase scaffolds, `--backend`, zero-secret configuration; schema-v4 persistence, TTY prompts or explicit flags), read-only multi-module diagnostics in `inspect`/`doctor`/`deps` (`ACLI-035`; namespaces, SDK/JDK/plugin/dependency consistency), the CI/automation contract (`ACLI-036`; `--json` on every command, normalized exit codes `0`/`1`/`2`/`3`/`4`, non-interactive stream separation, CI smoke step), and release engineering (`ACLI-037`; Apache-2.0 `LICENSE`/`NOTICE`, SemVer release version via `-PreleaseVersion`, reproducible `zip`/`tar` archives with `SHA256SUMS`, tag-driven `.github/workflows/release.yml`). The generated project template pins Kotlin `2.4.10` (lowered from `2.5.0` for Hilt `2.61` metadata compatibility). 284 automated tests exist. The generation catalogue and real-build validation matrix are documented in `docs/specifications/generation-matrix.md` (`ACLI-033`); multi-module rules and performance expectations in `docs/specifications/multi-module-diagnostics.md` (`ACLI-035`); automation/JSON contract in `docs/specifications/cli-automation.md` (`ACLI-036`); release/licensing governance in `docs/development/release.md` and `docs/decisions/ADR-005-release-licensing.md` (`ACLI-037`). All Phases 1–9 are complete (`ACLI-001`–`ACLI-050`); Phase 9 (Firebase, Supabase, and Backend Support) is complete and verified (`ACLI-048`–`ACLI-050`, 2026-12-27 — see [docs/specifications/backend-options.md](docs/specifications/backend-options.md)); v1.2.1 is published (2026-12-27 UTC; first release v1.0.0, 2026-12-23 UTC) and future releases require new immutable `v<semantic-version>` tags.

Read [TASK.md](TASK.md) for current work items and [docs/project.md](docs/project.md) for product context before proposing changes.

## Technology stack

| Area | Current | Future (not yet added) |
| --- | --- | --- |
| Language / platform | Kotlin/JVM (Kotlin JVM plugin `2.4.10`), JVM toolchain 21 | — |
| Build | Gradle Kotlin DSL, Gradle Wrapper `9.3.0`, Version Catalog (`gradle/libs.versions.toml`) | — |
| CLI framework | Clikt `5.2.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | Broader feature subcommands — **Planned** |
| Terminal output | Mordant `3.1.1` ([ADR-001](docs/decisions/ADR-001-cli-technology.md)) | Logging/output layer conventions (`ACLI-009`) — **Agreed**, not yet enforced |
| Serialization / config | Dependency-free `acli.yaml` loader ([ADR-004](docs/decisions/ADR-004-configuration-parsing.md)) | — |
| Code generation | Deterministic string-builder templates for screens and integrations (`ACLI-031`, `ACLI-032`) | KotlinPoet `2.5.0`, Mustache compiler `0.9.14` — **Planned** (approved by [ADR-003](docs/decisions/ADR-003-code-generation.md), not yet added) |
| Testing | `kotlin-test` and JUnit Platform configured; 284 tests (CLI, automation contract/JSON, inspection, multi-module diagnostics, generator, create/init services, validation, configuration/migrations, compatibility, dependency report/edit, doctor diagnostics, generation planning/screen/integration generation, generation matrix, guided setup including extended state management and Firebase/Supabase backend options) | Additional JUnit 5 / Kotlin Test suites — **Planned** |

KotlinPoet `2.5.0` and Mustache compiler `0.9.14` are approved by [ADR-003](docs/decisions/ADR-003-code-generation.md) (Accepted 2026-12-23) but not yet added to the build; current screen/integration templates use deterministic Kotlin string builders. Add them through the Version Catalog when structured generation needs them. kotlinx.serialization and a YAML library are not adopted (configuration parsing uses [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)). Clikt `5.2.1` and Mordant `3.1.1` are approved and implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md)). Planned items are accepted direction. Neither status is permission to add dependencies on sight. See [docs/development/build-system.md](docs/development/build-system.md) and the architecture decision records starting with [ADR-001](docs/decisions/ADR-001-cli-technology.md).

## Architectural boundaries

- **ACLI CLI runtime vs. managed Android projects.** ACLI is a Kotlin/JVM application, **not** an Android application. The code in this repository must never depend on the Android Gradle Plugin or the Android SDK at runtime.
- **AGP belongs only to Android projects that ACLI creates, inspects, or manages.** Never apply `com.android.application` or `com.android.library` to the ACLI build, and never add AGP to the root build as a runtime dependency. Reading or validating AGP configuration in a target project is allowed only through file inspection and, where explicitly designed, the target project's own Gradle wrapper.
- **CLI stays thin; engines do the work.** Command classes parse input and present results. Application services orchestrate. Engines perform project inspection, generation, dependency changes, compatibility checks, and migrations. Do not put engine logic in command handlers.
- **Architecture is proposed, not current.** [docs/architecture.md](docs/architecture.md) and [ADR-002](docs/decisions/ADR-002-project-architecture.md) describe a target structure. The repository is a multi-module Gradle build (`ACLI-052`): the root `acli` application/distribution aggregator (depends on `:acli-cli`), `acli-core` (domain, engines, application, configuration; no Clikt/Mordant), `acli-cli` (Clikt/Mordant commands, `Main.kt`, `AcliVersion.kt`, resources), and `acli-gradle-plugin` (Gradle plugin `io.github.wendevlife.acli` with `acliSetup`/`acliDoctorFix`/`acliValidate`/`acliMigrate`; publishable to Plugin Portal/Maven Central). Do not create additional modules or packages merely to match the drawing; add structure when real code justifies it.
- **Generated project functionality is separate from CLI functionality.** Code generated for Android projects must not leak into the CLI runtime classpath, and CLI-only concerns must not be emitted into generated projects.

## Kotlin coding standards

Follow [docs/development/coding-standards.md](docs/development/coding-standards.md). Key rules:

- `kotlin.code.style=official` is configured in `gradle.properties`; keep code consistent with official Kotlin style.
- Prefer small, focused, readable functions and explicit types at public boundaries.
- No silent failure swallowing: handle errors explicitly and preserve causes.
- Use constructor injection. No DI framework is in use; do not add one without an approved decision. Wire dependencies at the CLI entry point (composition root).
- Public API should have KDoc. Generated code standards (Kotlin and Java) are separate and planned.
- Do not introduce formatters, linters, or code-style plugins without an approved task.
- No wildcard imports in new code unless there is a documented reason; keep imports explicit.

## Gradle engineering rules

- Always use the Gradle Wrapper (`gradlew.bat` on Windows, `./gradlew` on macOS/Linux). Never instruct users to run a global `gradle` command.
- Keep the build in Kotlin DSL. Do not convert build scripts to Groovy.
- Do not change `group`, `version`, `rootProject.name`, toolchain configuration, or plugin versions without a task that requires it.
- Do not add plugins or dependencies speculatively. Every dependency needs a concrete use and justification (see dependency rules below).
- The `application` plugin and `run` task exist on the root project (`ACLI-003`, `ACLI-052`). `mainClass` is `wendev.acli.MainKt` (implemented in `acli-cli`; the root distribution depends on `:acli-cli`). Module build files: `acli-core/build.gradle.kts`, `acli-cli/build.gradle.kts`, `acli-gradle-plugin/build.gradle.kts`.
- Do not apply AGP to the ACLI build under any circumstance.
- Dependencies and plugin versions are declared in `gradle/libs.versions.toml` (`ACLI-010`). Add new ones there instead of inline strings. Settings plugins in `settings.gradle.kts` (Foojay resolver and `com.gradleup.nmcp.settings`) are documented exceptions because settings plugins cannot resolve catalog aliases.
- Multi-module builds follow [ADR-002](docs/decisions/ADR-002-project-architecture.md): create Gradle modules progressively when code exists, not as empty placeholders.
- Verify build changes with the wrapper: `gradlew.bat build --console=plain` (or `./gradlew build --console=plain`).

## Testing requirements

- Current reality: 284 tests exist (CLI, automation contract/JSON, inspection, multi-module diagnostics, generator, creation/initialization services, validation reporting, configuration/migrations, compatibility, dependency report/edit, doctor diagnostics, generation planning/screen/integration generation, generation matrix, guided setup including extended state management `orbit`/`molecule`/`ballast` and catalogue v3 backend options `firebase`/`supabase` with schema v4/migrations and zero-secret guidance) and `gradlew.bat test --console=plain` executes them. Every new behavior still needs its own automated tests; do not assume the existing suite covers new code.
- Follow TDD for new behavior where practical: Red → Green → Refactor. Write a failing test first, make it pass, then refactor.
- Every new command, engine behavior, or bug fix needs automated tests at the appropriate level: unit tests for pure logic, integration tests for file-system and engine flows, CLI tests for command parsing and output.
- Tests must be deterministic: no uncontrolled clock, network, randomness, or machine-specific paths. Use temporary directories for file-system tests and never mutate the repository during a test.
- Run tests through the Gradle Wrapper before claiming they pass. Report the exact command and result.
- Generated Android projects must be validated with real builds/tests where feasible once generation exists. Never present generated code as working without validation.
- Do not weaken, skip, or delete tests to make a change pass. If validation is infeasible in the current environment, say so explicitly.

See [docs/development/testing.md](docs/development/testing.md).

## Security considerations

- **Never store secrets** — tokens, passwords, API keys, keystore passwords, private keys — in `acli.yaml`, source files, logs, fixtures, or generated projects. Configuration formats must reject or ignore secret material by design.
- **Do not silently execute untrusted code.** Inspecting a project means parsing files, not running its build scripts. Invoking a target project's Gradle wrapper is a deliberate, explicit operation with clear user intent; treat it as executing untrusted code and design accordingly.
- **Validate all external input**: CLI arguments, paths, YAML, Gradle files, manifests, and environment values. Guard against path traversal, unsafe relative paths, symlink escapes, and shell injection. Prefer process argument lists over shell command strings.
- **Write safely**: never overwrite user files silently; detect conflicts; write atomically where possible; keep changes reversible or staged for validation.
- **Least privilege and local-first behavior**: perform analysis locally; do not upload project contents; any future network feature must be explicit and documented.
- **Redact** sensitive values in error messages and diagnostic output. Do not dump environment variables or full file contents containing credentials.
- Report security issues as described in [CONTRIBUTING.md](CONTRIBUTING.md); do not include exploit details in public issues.

## File modification rules

- Make the smallest change that satisfies the task. Do not reformat, reorganize, or refactor unrelated files.
- **Never silently overwrite user files** — not in code you write, and not at the filesystem level in this repository. Read a file before editing it; confirm exact content first; stop and ask if the target is unexpected.
- Do not modify build scripts, source files, configuration files, or generated output unless the task explicitly calls for it.
- **Do not modify `.agents/skills/`** (repository-local AI engineering skills) or **`.atl/`** (gitignored local runtime state) unless the user explicitly requests it.
- Never commit `build/`, `.gradle/`, `.kotlin/`, `.idea/` local state, `.atl/`, or other ignored artifacts.
- Do not create files outside the scope of the task. Do not create empty placeholder files.
- Preserve existing user work and uncommitted changes. If unrelated changes exist in the working tree, leave them alone.

## Dependency management rules

- **Avoid unnecessary dependencies.** Prefer Kotlin/JVM standard library and existing project facilities before adding a library.
- Adding a runtime or test dependency requires a concrete need, justification, and approval through the relevant task. Clikt `5.2.1` and Mordant `3.1.1` are approved and implemented ([ADR-001](docs/decisions/ADR-001-cli-technology.md), `ACLI-014` / `ACLI-003`). KotlinPoet `2.5.0` and Mustache compiler `0.9.14` are approved by [ADR-003](docs/decisions/ADR-003-code-generation.md) (Accepted 2026-12-23) but not yet added; add them through the Version Catalog when generation code needs them. kotlinx.serialization and a YAML library are not adopted (configuration parsing uses [ADR-004](docs/decisions/ADR-004-configuration-parsing.md)).
- Dependencies and plugin versions belong in `gradle/libs.versions.toml` (`ACLI-010`). Do not pin versions inline in build scripts.
- Keep dependency roles separated: CLI runtime dependencies must never include the Android Gradle Plugin. Template content and generated-project dependencies are a separate concern from ACLI's own classpath.
- Prefer stable releases; avoid dynamic versions (`+`, `latest.release`), snapshots, and unmaintained libraries. Check license compatibility before adding a dependency; record notable choices in an ADR or the build documentation.
- When a version catalog exists, declare dependencies there instead of inline strings. The catalog is implemented (`gradle/libs.versions.toml`).

## Documentation rules

- Treat [docs/architecture.md](docs/architecture.md), the ADRs, and [docs/specifications](docs/specifications/cli-commands.md) as **Proposed** unless a section is explicitly labeled **Implemented**. Do not describe proposed designs as current behavior.
- Keep status labels accurate: **Implemented**, **Planned**, **Proposed**. Do not invent test results, releases, licenses, dates, or history.
- **`TASK.md` must only be marked complete with evidence.** A task may be checked only when its acceptance criteria are met and the evidence (files, commands run, results) is recorded. Partial work stays unchecked with a note.
- Update the relevant documentation when behavior, configuration, commands, or architecture changes: README status, specs, ADRs, development docs, and `TASK.md`.
- Keep documentation concise and avoid duplicating content across files; link instead.

## AI collaboration rules

These ten rules are mandatory:

1. **Inspect existing code before changes.** Read the relevant files and confirm the current state; never rely on memory or assumptions about the repository.
2. **Explain implementation plans before major changes.** Describe what will change, where, and how it will be verified before editing.
3. **Prefer small focused implementations.** One coherent change per task or pull request; split unrelated work.
4. **Avoid unnecessary dependencies.** Adding a library is a design decision, not a convenience.
5. **Never silently overwrite user files.** Ask or stop when a file, conflict, or side effect is unexpected.
6. **Validate generated code through actual builds/tests.** Generated projects and code are not "working" until built or tested in a real project where feasible.
7. **Keep CLI functionality separate from generated Android project functionality.** Respect the runtime/managed-project boundary and never apply AGP to ACLI.
8. **Never claim tests passed without executing them.** If no tests exist or tests were not run, say exactly that.
9. **Avoid unrelated refactoring.** Do not mix cleanup, renames, or style changes into feature or documentation work.
10. **Report files changed and verification performed.** List created/modified files and the exact commands run with their outcomes (or state why verification was not possible).

Additional collaboration expectations:

- Do not implement features, change build/source/config files, or add dependencies unless the task requests it. Documentation tasks stay within their allowed file list.
- When a plan conflicts with repository rules, stop and surface the conflict instead of silently deviating.
- If you are unsure about scope, ask one focused question rather than guessing.
- Use [TASK.md](TASK.md) task IDs (for example `ACLI-003`) in branches, commits, plans, and reports where applicable.

## Workflow checklist

- [ ] Read `AGENTS.md`, `TASK.md`, and the files relevant to the task.
- [ ] Confirm the current implementation state and identify architectural boundaries involved.
- [ ] State a short plan for non-trivial work, including risks and verification steps.
- [ ] Implement the smallest coherent change.
- [ ] Add or update tests for behavior (once test infrastructure exists; see ACLI-006).
- [ ] Run the Gradle Wrapper build and relevant tests; record results.
- [ ] Update documentation and `TASK.md` status with evidence.
- [ ] Report files changed and verification performed.

## Related documents

- [README.md](README.md) — project overview and current status
- [CONTRIBUTING.md](CONTRIBUTING.md) — human contribution workflow
- [TASK.md](TASK.md) — operational task tracker
- [docs/project.md](docs/project.md) — product overview
- [docs/architecture.md](docs/architecture.md) — proposed architecture
- [docs/development/coding-standards.md](docs/development/coding-standards.md) — coding conventions
- [docs/development/testing.md](docs/development/testing.md) — testing strategy
- [docs/development/build-system.md](docs/development/build-system.md) — Gradle conventions
