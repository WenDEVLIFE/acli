# Development Environment Setup

This guide prepares a local environment for building and contributing to ACLI. ACLI is currently a Kotlin/JVM Gradle scaffold with no working CLI commands; setup is limited to cloning the repository, verifying the Gradle Wrapper, and running the build.

## Prerequisites

| Tool | Requirement | Notes |
| --- | --- | --- |
| Git | Any recent version | Used to clone the repository at `https://github.com/WenDEVLIFE/acli.git` |
| JDK | A JDK able to launch Gradle, plus the project's JVM toolchain 21 | The project configures `kotlin { jvmToolchain(21) }`. Install JDK 21 or let the Foojay toolchain resolver (`org.gradle.toolchains.foojay-resolver-convention` `1.0.0` in `settings.gradle.kts`) provision it. |
| Network access | Required for the first wrapper run and dependency resolution | The wrapper downloads Gradle `9.3.0`; Maven Central is the configured repository. |
| Gradle | **None separately — use the Gradle Wrapper** | The wrapper is pinned to Gradle `9.3.0`. Do not rely on a globally installed Gradle. |
| IntelliJ IDEA | Optional | Open the repository root as a Gradle project. |
| OpenCode | Optional AI agent | Must be opened from the repository root (see [AI agent setup](#ai-agent-setup-opencode)). |

### JDK and toolchain notes

- The project's configured **toolchain target is JVM 21** (`build.gradle.kts`). Compilation and test compilation use that toolchain.
- The **Gradle launcher** itself can run on another compatible JDK. In the recorded verification (2026-12-21), `gradlew.bat --version` and the build ran on **JDK 17.0.20 (Eclipse Adoptium 17.0.20+8)** on Windows 11 while the project kept `jvmToolchain(21)` configured.
- If JDK 21 is not installed locally, the Foojay resolver can download a toolchain when needed. That requires network access and may take time on the first build. If your environment forbids downloads, install JDK 21 manually.
- These are the only version facts configured or verified in this repository. No other JDK or Gradle version requirements are claimed.

## Clone the repository

```bash
git clone https://github.com/WenDEVLIFE/acli.git
cd acli
```

The repository default branch is `master`, and `origin` points to `https://github.com/WenDEVLIFE/acli.git`.

## Verify the Gradle Wrapper

Always use the wrapper scripts committed in the repository:

- Windows: `gradlew.bat`
- macOS / Linux: `./gradlew`

Verify the wrapper:

```bat
:: Windows
gradlew.bat --version
```

```bash
# macOS / Linux
./gradlew --version
```

The wrapper is pinned in `gradle/wrapper/gradle-wrapper.properties` to `gradle-9.3.0-bin.zip`, and `gradlew.bat --version` reported **Gradle 9.3.0** when verified on Windows (2026-12-21). The Unix `gradlew` script is present in the repository but was not exercised in that verification.

## Build

Run the build from the repository root:

```bat
:: Windows
gradlew.bat build --console=plain
```

```bash
# macOS / Linux
./gradlew build --console=plain
```

The build was verified on 2026-12-21 on Windows: `gradlew.bat build --console=plain` finished with `BUILD SUCCESSFUL`. Because there are no test sources, the output includes `:test NO-SOURCE`. **This is a successful build, not a passing test run.**

## Test

```bat
:: Windows
gradlew.bat test --console=plain
```

```bash
# macOS / Linux
./gradlew test --console=plain
```

Current expectation: the `test` task reports `NO-SOURCE` because `src/test/` contains no test files. `testImplementation(kotlin("test"))` and `tasks.test { useJUnitPlatform() }` are already configured, so tests added under `src/test/kotlin/` will be picked up. There are zero tests today; see [testing.md](testing.md) and task `ACLI-006` in [TASK.md](../../TASK.md).

## What does not work yet

- **`gradlew run` is not available.** The Gradle `application` plugin is not applied, so no `run` task exists and no runnable CLI is produced.
- `src/main/kotlin/Main.kt` is the default IntelliJ Kotlin template (`package org.example`). It is not an ACLI CLI and should not be used as evidence that commands exist.
- There are no CLI dependencies, commands, CI workflows, or releases.

Optionally, you can confirm that no `run` task exists:

```bat
gradlew.bat tasks --all --console=plain
```

Do not open issues claiming `gradlew run` is broken; CLI runtime bootstrap is tracked as `ACLI-003` in [TASK.md](../../TASK.md).

## IDE setup (IntelliJ IDEA, optional)

1. Open the repository root directory as a project; IntelliJ can import it as a Gradle project from `build.gradle.kts` and `settings.gradle.kts`.
2. Use the Gradle Wrapper (`gradle-wrapper.properties`) rather than a local Gradle distribution.
3. Ensure the project SDK/toolchain resolves to JVM 21 (or allow the Foojay resolver to provide it).
4. Do not commit IDE local state. `.idea/` mostly contains ignored files; keep local configuration out of commits.
5. Use the run configurations only after `ACLI-003` adds a real application entry point.

## AI agent setup (OpenCode)

OpenCode is optional. If you use it:

- **Open from the repository root:** open the directory that contains `.agents/skills/` (the repository root) as the OpenCode working location. The repository-local AI skills live in `.agents/skills/`, and they are only discovered when OpenCode's working location is the repository root. Do not start OpenCode from a parent directory, and do not assume a global OpenCode started elsewhere sees them.
- `.agents/skills/` contains repository-local engineering skills for AI agents. Treat it as project tooling content and **do not modify it unless a task explicitly asks**.
- `.atl/` is gitignored local AI runtime state. Do not commit it, and do not modify it unless explicitly requested.
- Ask the agent to follow [AGENTS.md](../../AGENTS.md) and use [TASK.md](../../TASK.md) for work items.

## Working tree hygiene

Ignored by Git (do not commit): `build/`, `.gradle/`, `.kotlin/`, `.atl/`, most of `.idea/`, and editor/OS files listed in `.gitignore`. The Gradle Wrapper JAR (`gradle/wrapper/gradle-wrapper.jar`) is intentionally tracked.

## Troubleshooting

| Symptom | Likely cause and action |
| --- | --- |
| Wrapper download fails | Network or proxy problem while fetching Gradle `9.3.0`. Check connectivity; only then review proxy settings. |
| Toolchain provisioning error | JDK 21 is missing and Foojay cannot download it. Install JDK 21 or allow network access. |
| `:test NO-SOURCE` | Expected today: there are no test files. Add tests once `ACLI-006` establishes the test suite. |
| `run` task not found | Expected: the `application` plugin is not applied yet (`ACLI-003`). |
| AI skills not discovered | OpenCode was started outside the repository root. Reopen it from the repository root. |

## Next steps

- Read [coding-standards.md](coding-standards.md), [testing.md](testing.md), and [build-system.md](build-system.md).
- Read [CONTRIBUTING.md](../../CONTRIBUTING.md) and [AGENTS.md](../../AGENTS.md).
- Pick an unchecked task from [TASK.md](../../TASK.md).
