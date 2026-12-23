# ADR-005: License, Packaging, and Release Governance

## Status

**Accepted — 2026-12-23** (`ACLI-037`). ACLI is licensed under the **Apache License, Version 2.0**; releases are versioned with Semantic Versioning, built only from tagged commits through the Gradle Wrapper, distributed as reproducible `zip`/`tar` archives with `SHA256SUMS`, and published through a tag-driven GitHub Actions workflow.

## Context

ACLI is preparing for public distribution. Before this decision:

- The repository had no `LICENSE` file and no chosen license; nothing granted license rights.
- `build.gradle.kts` used a fixed `version = "1.0-SNAPSHOT"` and `acli.properties` embedded that value for `--version`.
- The Gradle `application` plugin produced `installDist`, `distZip`, and `distTar` artifacts, but archive reproducibility, checksums, packaging of license files, tag/version validation, and release publication were not defined.
- CI (`.github/workflows/ci.yml`) built and tested on Java 21 and ran CLI automation smoke, but did not verify packaged artifacts or a release workflow.
- Runtime dependencies (Clikt `5.2.1`, Mordant `3.1.1`, Kotlin stdlib) and the Kotlin Gradle plugin are Apache-2.0 licensed.
- Release requirements in `TASK.md` (`ACLI-037`) ask for a license, versioning governance, reproducible artifacts for supported platforms, cross-platform launcher/package behavior, verification steps, rollback/security guidance, and no embedded secrets.

## Decision

1. **License:** Use the **Apache License, Version 2.0** (`LICENSE`), with a `NOTICE` file carrying `Copyright 2026 WenDEVLIFE`. Apache-2.0 was chosen over MIT for its explicit patent grant and alignment with the Apache-2.0 runtime dependency ecosystem. Contributions are accepted under the same license unless explicitly stated otherwise. `LICENSE` and `NOTICE` are included in every distribution archive.
2. **Versioning governance:** Follow Semantic Versioning 2.0.0 (`MAJOR.MINOR.PATCH`, optional pre-release/build metadata). Published git tags are immutable annotated tags `v<version>` (for example `v1.0.0`) pointing at a commit whose CI is green. The default development build version stays `1.0-SNAPSHOT`; release builds pass `-PreleaseVersion=<version>`, which is validated as a semantic version, sets the Gradle project version, names archives `<name>-<version>.zip`/`.tar`, and populates `acli.properties` so `acli --version` reports the release version. Tags and `releaseVersion` must agree; the release workflow fails when the tag is not `v<semantic-version>` or when the GitHub release already exists.
3. **Packaging and reproducibility:** Build with the committed Gradle Wrapper only on Java 21. `application` distributions stay platform-independent archives containing `bin/acli` (POSIX), `bin/acli.bat` (Windows), `lib/*.jar`, `LICENSE`, and `NOTICE`; no Android SDK or AGP is required on the CLI runtime. All `AbstractArchiveTask` outputs use `preserveFileTimestamps = false` and `reproducibleFileOrder = true`. A `releaseArtifacts` Gradle task builds `distZip`, `distTar`, and `SHA256SUMS` (SHA-256 for the current version's `.tar` and `.zip`, sorted by file name).
4. **Release automation:** `.github/workflows/release.yml` triggers on `push` of tags `v*`, validates the tag/version, runs `clean build releaseArtifacts -PreleaseVersion=<version>`, verifies `SHA256SUMS`, extracts the zip, runs the POSIX launcher (`bin/acli --version` and `--help`), checks `LICENSE`/`NOTICE`, and publishes a GitHub release with the `.zip`, `.tar`, and `SHA256SUMS` using the automatic `GITHUB_TOKEN` and least-privilege `contents: write` permission.
5. **Verification:** Document a double-clean-build reproducibility check (same commit, JDK, Gradle wrapper → identical `SHA256SUMS`), checksum verification commands, extracted-artifact inspection, and launcher smoke tests per platform where feasible. CI adds a Linux release-artifact smoke (checksum, zip extraction, POSIX launcher, license files); Windows local verification exercises `bin\acli.bat`.
6. **Rollback and security:** Treat published tags/releases as immutable. Never move or reuse a published tag; if a release is defective, mark or remove the GitHub release only when safe, fix forward, and publish a new patch version from a fixed commit. Failed verification stops before publication. Builds run only from tagged commits with the wrapper and no secrets or credentials passed to Gradle; artifacts contain only distribution files (no keystores, `local.properties`, environment dumps, or credentials). Consumers verify `SHA256SUMS` before running downloaded artifacts.

## Alternatives considered

| Alternative | Why considered | Why rejected |
| --- | --- | --- |
| **MIT license** | Short, permissive, widely used | No explicit patent grant; Apache-2.0 matches the dependency ecosystem and Google/Android tooling conventions better. |
| **No license / private distribution** | Avoids licensing decisions | Blocks public distribution and contribution clarity; acceptance requires a chosen license. |
| **Manual zip / `installDist` only** | Simple | Not versioned, checksummed, or reproducible; no tag-driven verification/publication path. |
| **Fat/shadow JAR packaging** | Single-file distribution | Unnecessary dependency/plugin; the Gradle `application` distribution already provides cross-platform `bin/acli`, `bin/acli.bat`, and libraries. |

## Consequences

- `LICENSE` (Apache-2.0) and `NOTICE` are added, included in distribution archives, and referenced from README/CONTRIBUTING.
- Default local builds remain `1.0-SNAPSHOT`; the first release **v1.0.0** was published on 2026-12-23 UTC through the tag-driven workflow (https://github.com/WenDEVLIFE/acli/releases/tag/v1.0.0). Future releases require a new immutable `vX.Y.Z` tag and let the workflow verify and publish.
- Reproducible archive and checksum behavior is enforced by build configuration and verified by local double clean builds (Windows/JDK 21) and the Linux CI release smoke. The POSIX launcher is tested in Linux CI; the Windows batch launcher is tested locally; macOS uses the same POSIX launcher but was not separately executed in this environment.
- No new runtime, build, or release dependencies are introduced; build logic uses only Gradle core APIs and the existing wrapper.
- Release outputs contain no secrets by design; release workflow uses least privilege and immutable tags/releases.
