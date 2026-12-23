# Contributing to ACLI

ACLI is an Android Project Engineering CLI. Contributions are welcome: code, tests, documentation, specifications, and review.

ACLI has completed Phases 1–6 of the roadmap and published **v1.0.0** (https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0). Read [README.md](README.md) for the verified project status, [docs/project.md](docs/project.md) for the product direction, [docs/development/release.md](docs/development/release.md) for the release process, and [LICENSE](LICENSE) for the license before picking up work.

## Before you start

1. Read [README.md](README.md), [AGENTS.md](AGENTS.md), and [TASK.md](TASK.md).
2. Review the proposed design in [docs/architecture.md](docs/architecture.md), [docs/requirements.md](docs/requirements.md), and the [specifications](docs/specifications/cli-commands.md).
3. Pick an unchecked task from [TASK.md](TASK.md) or open an issue to discuss a proposal first. Do not start large features without agreement on scope.
4. Set up your environment using [docs/development/setup.md](docs/development/setup.md).

## Development workflow

1. **Fork or branch.** Create a topic branch from the latest `master` (see [Branch and commit recommendations](#branch-and-commit-recommendations)).
2. **Inspect before changing.** Read the existing code, build files, and docs that relate to the task.
3. **Keep the change focused.** One logical change per branch and pull request. Do not mix unrelated refactoring, formatting, or dependency updates.
4. **Write tests with the behavior.** Follow the Red → Green → Refactor cycle described in [docs/development/testing.md](docs/development/testing.md). Current test infrastructure is still being established (ACLI-006), so check the task state first.
5. **Verify with the Gradle Wrapper.** Run the build and tests relevant to your change from the repository root.
6. **Update documentation.** Keep README, specs, ADRs, development docs, and `TASK.md` consistent with the change.
7. **Open a pull request** that describes the what, the why, and how it was verified.

## Branch and commit recommendations

Suggested branch naming (use the task ID when one exists):

- `feat/ACLI-004-help-command`
- `fix/ACLI-012-exit-code-mapping`
- `docs/ACLI-008-engineering-docs`
- `test/ACLI-006-test-infrastructure`
- `refactor/<short-description>`
- `chore/<short-description>`

Commit messages:

- Use conventional commit style: `feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `build:`, `chore:`.
- Write an imperative, descriptive summary (for example `docs: add initial engineering documentation baseline`).
- Keep commits reviewable; group related edits together and avoid noisy commits.
- Do not add AI attribution trailers or `Co-Authored-By` lines.
- Reference the task ID in the commit body or subject when applicable.

## Testing requirements

- Use the Gradle Wrapper only: `gradlew.bat` on Windows, `./gradlew` on macOS and Linux.
- Run the wrapper build before opening a pull request:

  ```bat
  gradlew.bat build --console=plain
  ```

  ```bash
  ./gradlew build --console=plain
  ```

- Add automated tests for new behavior and for bug fixes (a regression test that fails before the fix). Follow [docs/development/testing.md](docs/development/testing.md).
- **Never claim tests passed unless you actually executed them.** The repository currently has 194 automated tests (CLI, automation contract/JSON, inspection, multi-module diagnostics, generator, creation/initialization services, validation reporting, configuration/migrations, compatibility, dependency report/edit, doctor diagnostics, generation planning/screen/integration generation, generation matrix) that execute with `gradlew.bat test --console=plain`; a successful build alone is not a passing test run. State clearly what ran and what did not.
- If a check cannot run in your environment (missing SDK, no network, Android toolchain), say so in the pull request instead of implying success.
- Do not disable, skip, or delete existing tests to make a change pass.

## Pull request expectations

A pull request should be small enough to review in one sitting. Include:

- **Summary:** what changed and why, linked to a task ID or issue.
- **Scope:** what is intentionally out of scope.
- **Verification:** exact commands run and their outcomes, including whether tests executed or were `NO-SOURCE`.
- **Documentation impact:** which docs/ADRs/specs/`TASK.md` entries were updated, or why none were needed.
- **Dependencies or build changes:** explicitly called out and justified. Do not add dependencies or change build configuration without approval through a task.
- **Safety notes:** any effect on user files, generated projects, or configuration.

Keep pull requests free of:

- Build output, IDE metadata, `.atl/` local state, or other ignored files.
- Secrets, tokens, credentials, keystores, or personal environment details.
- Unrelated refactoring or reformatting.
- Unsupported claims (for example, claiming commands exist before they are implemented).

Draft pull requests are fine while verification is in progress. Mark a pull request ready for review only when the verification section is complete.

## Code review expectations

Reviewers check:

- **Correctness:** the change does what the task and specification say.
- **Architecture boundaries:** CLI vs. application services vs. engines; no Android Gradle Plugin on the ACLI runtime; no generated-project concerns leaking into the CLI.
- **Safety:** no silent overwrites of user files; explicit errors; validated input; no secrets in logs or configuration.
- **Tests:** behavior is covered; tests are deterministic and pass when run; no unsupported claims.
- **Dependencies and build:** new dependencies are necessary, justified, and approved; build files stay minimal.
- **Documentation:** README, specs, ADRs, development docs, and `TASK.md` are synchronized with the change.
- **Scope:** the pull request stays focused and does not include unrelated changes.

Reviewers should be specific, kind, and evidence-based. Authors should respond to every comment, push follow-up commits where needed, and re-request review after addressing feedback.

## Documentation update requirements

Documentation is part of the change, not an afterthought. Update the following when relevant:

| Change type | Documents to update |
| --- | --- |
| New or changed CLI behavior | [docs/specifications/cli-commands.md](docs/specifications/cli-commands.md), [README.md](README.md) if status or usage changes |
| Configuration format or schema | [docs/specifications/project-configuration.md](docs/specifications/project-configuration.md), [ADR-003](docs/decisions/ADR-003-code-generation.md) if generation approach changes |
| Architecture, module boundaries, or technology choice | [docs/architecture.md](docs/architecture.md), relevant ADR in [docs/decisions](docs/decisions/ADR-001-cli-technology.md), [docs/development/build-system.md](docs/development/build-system.md) |
| Android support scope | [docs/specifications/android-support.md](docs/specifications/android-support.md) |
| Development workflow, standards, testing, or build | Files under [docs/development](docs/development/setup.md), including [release.md](docs/development/release.md) for packaging/release changes |
| Requirements or roadmap | [docs/requirements.md](docs/requirements.md), [docs/roadmap.md](docs/roadmap.md) |
| License or release governance | [LICENSE](LICENSE), [NOTICE](NOTICE), [ADR-005](docs/decisions/ADR-005-release-licensing.md), [docs/development/release.md](docs/development/release.md) |
| Any task progress | [TASK.md](TASK.md) — mark complete only with evidence |

Documentation rules:

- Keep status labels accurate: **Implemented**, **Planned**, **Proposed**.
- Architecture and specifications are **Proposed** unless explicitly marked **Implemented**. Do not present proposed designs as current behavior.
- Use relative Markdown links and verify link targets exist.
- Do not duplicate full content across documents; link instead.

## License and release contributions

- ACLI is licensed under the **Apache License, Version 2.0** (`LICENSE`, `NOTICE`). By contributing, you agree that your contributions are licensed under Apache-2.0 unless you explicitly state otherwise.
- Do not add dependencies incompatible with Apache-2.0 or without license metadata; check license compatibility before proposing a dependency.
- Releases are versioned with Semantic Versioning, built only from tagged commits with the Gradle Wrapper, packaged as reproducible `zip`/`tar` archives with `SHA256SUMS`, and published through the tag-driven release workflow. See [docs/development/release.md](docs/development/release.md) and [ADR-005](docs/decisions/ADR-005-release-licensing.md).
- Never commit or embed secrets, credentials, keystores, `local.properties`, or environment dumps in source, tests, fixtures, docs, or release artifacts. Never move or reuse a published version tag.

## Keeping changes focused

- One concern per pull request. If you notice unrelated issues, open a task or issue instead of fixing them in the same change.
- Avoid speculative modules, abstractions, or dependencies. Add structure when code requires it.
- Preserve existing behavior unless the task explicitly changes it.
- Do not modify `.agents/skills/` or `.atl/` unless the task explicitly requires it.

## Secrets and security

- Never commit secrets: passwords, tokens, API keys, keystore credentials, private keys, or personal configuration.
- Never include secret values in logs, error messages, test fixtures, or documentation.
- Follow the security guidelines in [AGENTS.md](AGENTS.md). ACLI's proposed `acli.yaml` configuration must never store secrets.
- Do not open a public issue containing exploit details. Contact the repository owner privately through GitHub first so a fix can be coordinated.

## License

ACLI is licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

By contributing (for example through a pull request, patch, or issue attachment), you agree that your contributions are licensed under the Apache License, Version 2.0 unless you explicitly state otherwise. Do not contribute code or assets that you cannot license under these terms. Licensing and release governance are recorded in [ADR-005](docs/decisions/ADR-005-release-licensing.md); release process, checksum verification, rollback, and security guidance are in [docs/development/release.md](docs/development/release.md).
