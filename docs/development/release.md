# Release Process

> **Status: Implemented (`ACLI-037`).** ACLI is licensed under the Apache License, Version 2.0 (`LICENSE`, `NOTICE`). Releases use Semantic Versioning, immutable `v<version>` tags, Gradle Wrapper builds, reproducible `zip`/`tar` archives, and SHA-256 checksums. **Current release: v1.1.0**, published 2026-12-25 UTC at https://github.com/WenDEVLIFE/acli/releases/tag/v1.1.0 (first release: v1.0.0, 2026-12-23 UTC; patch: v1.0.1, 2026-12-24 UTC).

Governance decisions are recorded in [ADR-005](../decisions/ADR-005-release-licensing.md). Local build instructions are in [build-system.md](build-system.md) and [setup.md](setup.md).

## Versioning and tags

- Versions follow **Semantic Versioning 2.0.0**: `MAJOR.MINOR.PATCH` with optional `-prerelease` / `+build` metadata.
- Development builds use the default version `1.0-SNAPSHOT` (`build.gradle.kts`).
- Release builds pass `-PreleaseVersion=<version>`. The value is validated against a semantic-version pattern and controls:
  - the Gradle project version,
  - distribution archive names (`acli-<version>.zip` / `acli-<version>.tar`),
  - the embedded `acli.properties`, so `acli --version` prints `acli version <version>`.
- Use the shell-quoted form on Windows PowerShell (`"-PreleaseVersion=1.0.0"`) because unquoted dotted values can be split by PowerShell.
- Release tags are annotated tags named `v<version>` (for example `v1.0.0`) on a commit with green CI. **Published tags/releases are immutable.**

## Supported distribution artifacts

`releaseArtifacts` builds and checksums two platform-independent archives that both contain:

- `bin/acli` — POSIX shell launcher (Linux/macOS),
- `bin/acli.bat` — Windows batch launcher,
- `lib/*.jar` — ACLI and runtime libraries (no Android Gradle Plugin or Android SDK),
- `LICENSE` and `NOTICE`.

Both launchers require a **Java 21** runtime (`JAVA_HOME` or `java` on `PATH`). The CLI itself does not require the Android SDK; Android commands that invoke a target project's Gradle wrapper use the target project's own wrapper and prerequisites.

## Local release build and verification

Run from the repository root with a clean working tree (all commands use the wrapper):

```bash
# Linux/macOS
./gradlew clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain

# Windows PowerShell
.\gradlew.bat clean build releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain
```

`clean build` runs the 284 automated tests and assembles the project; `releaseArtifacts` builds `distZip`, `distTar`, and writes `SHA256SUMS` for the current version's archives in `build/distributions/`.

Verify checksums and the extracted artifact:

```bash
cd build/distributions
sha256sum -c SHA256SUMS
ZIP=$(ls acli-*.zip | head -n 1)
WORK="$(mktemp -d)"
unzip -q "$ZIP" -d "$WORK"
VERSION="${ZIP#acli-}"; VERSION="${VERSION%.zip}"
test -f "$WORK/acli-$VERSION/LICENSE"
test -f "$WORK/acli-$VERSION/NOTICE"
"$WORK/acli-$VERSION/bin/acli" --version   # expect: acli version $VERSION
"$WORK/acli-$VERSION/bin/acli" --help > /dev/null
```

```powershell
# Windows PowerShell
cd build\distributions
$sums = Get-Content .\SHA256SUMS
foreach ($line in $sums) {
  $hash, $name = $line -split '\s+', 2
  $actual = (Get-FileHash $name.Trim() -Algorithm SHA256).Hash.ToLower()
  if ($actual -ne $hash) { throw "Checksum mismatch: $name" }
}
Expand-Archive .\acli-1.0.0.zip -DestinationPath "$env:TEMP\acli-check" -Force
& "$env:TEMP\acli-check\acli-1.0.0\bin\acli.bat" --version   # expect: acli version 1.0.0
```

### Reproducibility check

Build the same commit twice from clean with the same JDK/Gradle wrapper and verify the hashes match:

```bash
./gradlew clean releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain
cp build/distributions/SHA256SUMS /tmp/acli-sums-1
./gradlew clean releaseArtifacts "-PreleaseVersion=1.0.0" --console=plain
diff -u /tmp/acli-sums-1 build/distributions/SHA256SUMS
```

Archive tasks set `preserveFileTimestamps = false` and `reproducibleFileOrder = true`, so identical inputs produce identical `SHA256SUMS` within the same environment. Recorded verification on 2026-12-24 (Windows, JDK 21, Gradle wrapper `9.3.0`): two clean builds of release `1.0.0` produced identical hashes:

- `acli-1.0.0.tar`: `2ed0992d9d1b84a2f93dbd9aadf832bf8b12f818c51f23a10dbaa83e4f70fac6`
- `acli-1.0.0.zip`: `9a0489d4687e836b5bdcea13dc10bdb9704e0a7e1e8760774db1910d20b10378`

The published `v1.0.0` artifacts were built on Linux CI and have different archive hashes, recorded in the release `SHA256SUMS`:

- `acli-1.0.0.tar`: `77cb4219991479eb85c16424f808d47bdc0657f188ad055a3d452d49a591f1cb`
- `acli-1.0.0.zip`: `a562a987f3bb3d99ec8e582b5f4d615222f03ceb881a2d67e8b3540517da2c9b`

The published `v1.0.1` artifacts (built on Linux CI from tag `v1.0.1`) matched the local macOS build of the same tag:

- `acli-1.0.1.tar`: `7b490d6f09d3f56eb8dd552f6233cb0f8c7313eb994edac8a9e7d38ed3612a88`
- `acli-1.0.1.zip`: `84553aafc028865f6c7a40188dfe8ef127c2a0cdc470f9b8883486f96c43ff6e`

The published `v1.1.0` artifacts (built on Linux CI from tag `v1.1.0`) were verified on macOS against the release checksums, including the interactive setup menu smoke:

- `acli-1.1.0.tar`: `4eb05532fb643d541de690ce7788226395c12c16568c3a8b8b300386a78f9ddc`
- `acli-1.1.0.zip`: `eb4f04f1a25855fb3caf65adc3297ec778c7c549843cab61ad99c929ce74fb73`

Cross-OS byte-identical archives are not guaranteed (platform archive metadata differs); verify reproducibility in the same environment and always verify downloaded artifacts against the release `SHA256SUMS`.

Rejecting invalid versions:

```bash
./gradlew "-PreleaseVersion=not-semver" help --console=plain
# fails with: releaseVersion must be a semantic version (for example 1.0.0); got 'not-semver'
```

## Published releases

| Release | Published (UTC) | Tag commit | Workflow run | Assets verified |
| --- | --- | --- | --- | --- |
| `v1.0.0` | 2026-12-23 16:23 | `1439265` | [51380523762](https://github.com/WenDEVLIFE/acli/actions/runs/51380523762) | `SHA256SUMS` verified on downloaded assets; zip extracted; `LICENSE`/`NOTICE` present; Windows `bin\acli.bat --version` reported `acli version 1.0.0` |
| `v1.0.1` | 2026-12-24 15:35 | `2957dd5` | [51615969877](https://github.com/WenDEVLIFE/acli/actions/runs/51615969877) | `SHA256SUMS` verified on downloaded assets on macOS; tar/zip extracted; `LICENSE`/`NOTICE` present; `bin/acli --version` reported `acli version 1.0.1`; clean-env `create --validate --json` PASSED with single-line JSON stdout |
| `v1.1.0` | 2026-12-25 12:53 | `a44091b` | [51787955890](https://github.com/WenDEVLIFE/acli/actions/runs/51787955890) | `SHA256SUMS` verified on downloaded assets on macOS; tar/zip extracted; `LICENSE`/`NOTICE` present; `bin/acli --version` reported `acli version 1.1.0`; PTY interactive `setup` menu smoke passed (create + selections, reconfigure cancel/apply, non-TTY refusal); CI and release workflows run the PTY menu smoke |

Note: the first `v1.0.0` tag run failed **before publication** because `AcliHelpTest` hardcoded the `1.0-SNAPSHOT` version while the release build embeds `1.0.0`; the test now asserts the embedded `AcliVersion.current`. The unreleased tag was recreated once on the fix commit (`1439265`) and published; no release/assets existed for the failed attempt.

## Gradle plugin and Maven Central publishing

`v1.1.0` and earlier releases contain only the CLI archives. The Gradle plugin (`io.github.wendevlife.acli`), `acli-core`, and `acli-cli` artifacts are published by the `publish-gradle-plugin` job in `.github/workflows/release.yml` (requires the release job to succeed) when the publish secrets are configured:

- Gradle Plugin Portal: `./gradlew publishPlugins` (`GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`).
- Maven Central: `./gradlew nmcpPublishAggregationToCentralPortal` via `com.gradleup.nmcp.settings` (`MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`).
- Signing: `SIGNING_KEY`, `SIGNING_PASSWORD` (in-memory PGP keys; required by Maven Central).
- Always-on dry-run: the job runs `publishToMavenLocal` and verifies the core/cli/plugin artifacts and the `io.github.wendevlife.acli` plugin marker before the secret-gated upload step. If any secret is missing, the upload step prints a skip message and succeeds without contacting the Portal or Central.

Publishing coordinates and metadata: `io.github.wendevlife:acli-core`, `io.github.wendevlife:acli-cli`, `io.github.wendevlife:acli-gradle-plugin`, marker `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin`. Full consumer usage, local verification commands, secrets, consumer smoke script, and limitations are in [gradle-plugin-release.md](gradle-plugin-release.md).

## Publishing a release (tag-driven)

1. Ensure CI is green on the target commit (`master`).
2. Choose the version and confirm `LICENSE`/`NOTICE` and release docs are current.
3. Optionally perform the local build, reproducibility check, and launcher verification above.
4. Create and push an annotated tag:

   ```bash
   git tag -a v1.0.0 -m "ACLI 1.0.0"
   git push origin v1.0.0
   ```

5. `.github/workflows/release.yml` runs on the `v*` tag:
   - validates the tag is `v<semantic-version>` and derives `VERSION`,
   - runs `./gradlew clean build releaseArtifacts "-PreleaseVersion=${VERSION}" --console=plain` (tests + packaging),
   - verifies `SHA256SUMS`, extracts the zip, runs `bin/acli --version` / `--help`, and checks `LICENSE`/`NOTICE`,
   - verifies no release already exists for the tag,
   - publishes a GitHub release with `acli-<version>.zip`, `acli-<version>.tar`, and `SHA256SUMS` using the automatic `GITHUB_TOKEN` (`contents: write`).
6. After publication, download the release assets and verify `SHA256SUMS` and `acli --version` before announcing.

The CI workflow (`.github/workflows/ci.yml`) also runs a Linux release-artifact smoke (`clean releaseArtifacts -PreleaseVersion=0.0.0-ci`, checksum check, zip extraction, POSIX launcher, license files) on every push. Local Windows verification exercises `bin\acli.bat`; macOS uses the same POSIX launcher script as Linux but macOS execution was not separately performed in this environment.

## Rollback and recovery

- **Published tags/releases are immutable.** Do not move, delete, or reuse a published version tag.
- If verification fails before publication (no GitHub release or assets were published), the release workflow stops and publishes nothing; fix the issue, merge to `master`, then either publish the next version or—only for a never-released tag—delete and recreate that tag once after the fix. Never move a tag after a release has been published.
- If a published release is defective: mark the GitHub release as a pre-release or remove it if it has not been adopted, fix forward, and publish the next patch version (`X.Y.Z+1`) from a fixed commit. Consumers pin versions and verify `SHA256SUMS`; they can roll back by downloading the previous release artifact.
- Release rollback does not mutate users' Android projects. Existing project-modifying commands use preview/conflict-check/rollback boundaries; see [cli-automation.md](../specifications/cli-automation.md) and the CLI command specifications.

## Security guidance

- Build only from a tagged commit using the committed Gradle Wrapper; do not publish artifacts built from untrusted branches or local dirty trees.
- Never pass secrets, credentials, API keys, keystores, or environment dumps to Gradle or embed them in artifacts. Release artifacts contain only `bin/`, `lib/`, `LICENSE`, and `NOTICE`.
- The release workflow uses the automatic `GITHUB_TOKEN` with least-privilege `contents: write`, validates the tag/version before use, quotes/parameterizes inputs through environment variables, and refuses to overwrite an existing release.
- Users should verify downloaded artifacts with `SHA256SUMS` before execution and run the launchers with a trusted Java 21 runtime.
- No Android SDK or Android Gradle Plugin is part of the CLI distribution; target-project Gradle execution remains an explicit opt-in operation (`--validate`), as documented in the CLI specifications.
- Report suspected vulnerabilities as described in [CONTRIBUTING.md](../../CONTRIBUTING.md); do not include exploit details in public issues.

## Licensing

ACLI is licensed under the **Apache License, Version 2.0**. See [LICENSE](../../LICENSE) and [NOTICE](../../NOTICE). Runtime dependencies bundled in `lib/` (Clikt, Mordant, Kotlin stdlib) are distributed under their own compatible Apache-2.0 terms and retain their artifact metadata; no license-incompatible dependency is approved for the runtime. This repository does not yet have a signed CLA; contributions are accepted under Apache-2.0 as described in [CONTRIBUTING.md](../../CONTRIBUTING.md).

## Related documents

- [ADR-005 — License, Packaging, and Release Governance](../decisions/ADR-005-release-licensing.md)
- [build-system.md](build-system.md) — Gradle tasks, version property, reproducibility settings
- [setup.md](setup.md) — local JDK/Android SDK setup and distribution commands
- [testing.md](testing.md) — automated tests and CI smoke coverage
- [cli-automation.md](../specifications/cli-automation.md) — `--json`, exit codes, and CI usage
- [TASK.md](../../TASK.md) — task evidence (`ACLI-037`)
