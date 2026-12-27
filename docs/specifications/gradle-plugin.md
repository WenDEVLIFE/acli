# ACLI Gradle Plugin and Distribution Contract

> **Status: Implemented and verified (`ACLI-051`–`ACLI-054`, 2026-12-27; plugin id renamed to `io.github.wendevlife.acli` for v1.2.1, 2026-12-28).** The `io.github.wendevlife.acli` Gradle plugin, multi-module build, publishing configuration (Gradle Plugin Portal + Maven Central via NMCP), TestKit coverage, and macOS/Linux real-build consumer verification are complete; see the [publishing runbook](../development/gradle-plugin-release.md) for usage, publishing, and verification evidence. This document defines how existing Gradle/Android Studio projects consume ACLI through a Gradle plugin, the module/publishing layout, the task and configuration surface, compatibility, and verification. It adds no code changes by itself; the CLI distribution and the Phase 7–9 contracts remain unchanged.

## Purpose and outcome

Today ACLI is consumed as a standalone CLI distribution (`bin/acli`, `bin/acli.bat`) or via `./gradlew installDist` from this repository. Phase 10 makes ACLI consumable **inside an existing Gradle/Android Studio project** through that project's own Gradle wrapper:

```kotlin
// settings.gradle.kts or root build.gradle.kts
plugins {
    id("io.github.wendevlife.acli") version "1.2.1"
}
```

```bash
./gradlew acliSetup -Pacli.backend=firebase -Pacli.networking=retrofit -Pacli.stateManagement=orbit
./gradlew acliDoctorFix
./gradlew acliValidate
./gradlew acliMigrate
```

The plugin applies the same deterministic core (`acli-core`) used by the CLI: structure setup/reconfiguration (catalogue v3: `database`, `networking`, `di`, `stateManagement`, `backend`), safe remediation, compatibility/config validation, and schema migration. It reuses the existing change-plan/apply/rollback boundary and keeps the non-interactive, zero-secret, and POSIX-permission guarantees.

## Locked decisions (2026-12-27)

| Decision | Value |
| --- | --- |
| Module layout | `acli-core` (domain/engines/application/common/configuration), `acli-cli` (Clikt/Mordant commands + `Main`), `acli-gradle-plugin` (Gradle plugin) |
| Plugin id | `io.github.wendevlife.acli` (implementation class `wendev.acli.gradle.AcliPlugin`; extension name `acli`) |
| Maven group / artifacts | group `io.github.wendevlife`; artifacts `acli-core`, `acli-cli`, `acli-gradle-plugin`; plugin marker `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin:<version>` |
| Versioning | aligned with `-PreleaseVersion` / release tags (`v<semver>`); development default `1.0-SNAPSHOT`; snapshots are never published |
| Plugin task slice (v1) | `acliSetup` (reconfigure existing project), `acliDoctorFix`, `acliValidate`, `acliMigrate` |
| Selection surface | extension DSL `acli { structure { ... } }` plus Gradle properties `-Pacli.database`, `-Pacli.networking`, `-Pacli.di`, `-Pacli.stateManagement`, `-Pacli.backend`; `-Pacli.dryRun=true` previews |
| Non-interactive | Gradle tasks never prompt; interactive `acli setup` stays CLI-only. Unspecified groups preserve the existing `acli.yaml` selection (catalogue defaults `none` when no config exists) |
| Gradle/AGP coupling | plugin compiles against the Gradle API and `acli-core` only; no compile/runtime dependency on AGP or the Android SDK; it inspects and edits project files statically like the CLI |
| Validation semantics | plugin tasks never spawn `./gradlew`; validation is the project's own Gradle build (`assembleDebug`, `testDebugUnitTest`, etc.) or an explicitly documented follow-up task; there is no `--validate` flag equivalent in v1 |
| Task execution model | tasks are configuration-cache compatible and always-run (`@DisableCachingByDefault`, no up-to-date skipping); idempotent no-ops report `No changes needed` |
| Dry-run | `-Pacli.dryRun=true` prints the deterministic plan and writes nothing; conflicts follow CLI dry-run semantics |
| Output contract | human-readable Gradle lifecycle logging; no `--json` contract on Gradle tasks in v1 (Gradle exit status is the automation contract) |
| Publishing channels | Gradle Plugin Portal (plugin marker + plugin artifact) and Maven Central (`acli-core`, `acli-cli`, plugin artifact) with owner-provided secrets; GitHub Packages rejected as a public consumer channel |
| Compatibility | Gradle `9.6.0`–`9.9.x`, AGP `9.3.0`–`9.5.3`, Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`), Kotlin `2.4.10` baseline, JDK 17+ Gradle daemon for the plugin (JDK 21 tested; CLI launcher keeps its Java 21 requirement), macOS / Windows / Linux |
| CLI distribution | unchanged (`bin/acli`, `bin/acli.bat`, `lib/*.jar`, LICENSE/NOTICE, reproducible zip/tar, `SHA256SUMS`, `releaseArtifacts`) |

## Implementation status (`ACLI-053`–`ACLI-054`, 2026-12-27)

- `acli-gradle-plugin/src/main/kotlin/wendev/acli/gradle/`: `AcliPlugin` (extension + task registration), `AcliExtension`/`AcliStructureExtension`, `AcliTask` base (`projectRoot` DirectoryProperty, `dryRun` input, config-cache-safe), `AcliSetupTask`, `AcliDoctorFixTask`, `AcliValidateTask`, `AcliMigrateTask`.
- Tasks are annotated `@DisableCachingByDefault`, always run, never spawn Gradle, and map one-to-one to the core services (`SetupService`, `RemediationService`, `ValidateProjectService`, `MigrateProjectService`).
- Functional coverage: `AcliGradlePluginFunctionalTest` (8 Gradle TestKit tests) covers setup apply/no-op/configuration cache, extension DSL + property override + dry-run, hand-edited conflict refusal, invalid options, non-Android refusal, `acliDoctorFix` preview/apply/rerun, `acliMigrate` preview/apply/backup/rerun, and `acliValidate` clean/blocking.
- Real-project smoke (2026-12-27, macOS, Android Studio project copy AGP `9.3.0`/Gradle `9.9.3`, plugin from `mavenLocal`): `acliSetup -Pacli.stateManagement=orbit --dry-run` (dry-run preview, config cache stored), apply (configuration cache reused), no-op rerun, `acliValidate` clean, `acliMigrate` current no-op, `acliDoctorFix` preview/apply/no-op, and `assembleDebug testDebugUnitTest` → `BUILD SUCCESSFUL`.
- Publishing (`ACLI-054`): `com.gradle.plugin-publish` `2.2.1` (Portal) and `com.gradleup.nmcp.settings` `1.6.2` (Maven Central aggregation) configured; POM metadata (Apache-2.0, developer, SCM), sources jars, javadoc jars, and in-memory PGP signing (when `SIGNING_KEY`/`SIGNING_PASSWORD` present) configured for `acli-core`, `acli-cli`, and `acli-gradle-plugin`; local `publishToMavenLocal` + plugin marker and `nmcpCheckAggregationFiles` verified; `gradle-plugin-consumer-smoke.sh` runs on macOS locally and in CI (Ubuntu + Android SDK 36); plugin declaration removal is covered by TestKit and consumer smoke. Release workflow publishes only when all six secrets are configured. Actual Portal/Central upload was not executed (no credentials) and Windows real builds were not run; see the [publishing runbook](../development/gradle-plugin-release.md#verification-evidence-2026-12-27).

## Module layout and coordinates

| Module | Content (packages) | Dependencies | JVM target | Published artifact |
| --- | --- | --- | --- | --- |
| `acli-core` | `wendev.acli.core.*` (domain, common, configuration, application), `wendev.acli.engines.*` (project, compatibility, dependency, generator, migration, remediation) | Kotlin stdlib only (no Clikt/Mordant) | JVM 17 bytecode (built with toolchain 21) | `io.github.wendevlife:acli-core:<version>` (Maven Central) |
| `acli-cli` | `wendev.acli.cli.*`, `Main.kt`, `AcliVersion.kt`, `src/main/resources/acli.properties`, `templates/**` | `acli-core`; Clikt `5.2.1`; Mordant `3.1.1` | JVM 21 (existing application requirement) | `io.github.wendevlife:acli-cli:<version>` (Maven Central; optional library use) |
| `acli-gradle-plugin` | `wendev.acli.gradle.*` (`AcliPlugin`, `AcliExtension`, `AcliStructureExtension`, task classes) | `acli-core`; `java-gradle-plugin` (Gradle API provided at runtime); test: `gradleTestKit()` | JVM 17 bytecode (built with toolchain 21) | `io.github.wendevlife:acli-gradle-plugin:<version>` + marker `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin:<version>` (Gradle Plugin Portal) |

Notes:

- **Package names stay unchanged** (`wendev.acli.*`) during the module split to avoid behavior/import churn. `acli-core` exposes the service classes the plugin needs (`SetupService`, `RemediationService`, `ValidateProjectService`, `MigrateProjectService`, plus the planner/applier/loader/inspector types) as public Kotlin API; internal helpers (`ProjectPaths`, `AtomicFileWrites`, parser internals) remain internal to `acli-core`.
- **JVM target rationale:** `acli-core` and `acli-gradle-plugin` target JVM 17 bytecode so the plugin can load in any Gradle 9 daemon on JDK 17+ (AGP 9 projects commonly run Gradle on JDK 17/21/25). The CLI launcher keeps the documented Java 21 runtime requirement; CI runs all tests on JDK 21. If Kotlin/Java 17 compilation proves impossible for a core API, the fallback is JVM 21 + an explicit Gradle-daemon-JDK-21+ requirement documented in the plugin error message (decided in `ACLI-052` with evidence).
- **`acli.properties` version expansion** stays in `acli-cli`; the plugin reports its version through Gradle's plugin metadata, not `AcliVersion`.
- **Version Catalog:** `gradle/libs.versions.toml` remains the single source of dependency/plugin versions across modules; add the Gradle plugin publishing/signing plugins there.
- The root `acli` distribution (`gradlew installDist`, `releaseArtifacts`) keeps producing `build/install/acli/bin/acli` and `build/distributions/acli-<version>.zip|tar` + `SHA256SUMS` with the same layout.

## Plugin identity and consumer setup

- **Plugin id:** `io.github.wendevlife.acli`.
- **Application point:** root project `build.gradle.kts` (or `settings.gradle.kts` with the plugin applied there; `acli` extension lives on the project where the plugin is applied). `acliSetup` operates on that project root directory.
- **Consumption:**
  ```kotlin
  // settings.gradle.kts (recommended so the plugin can be resolved before the build script)
  plugins {
      id("io.github.wendevlife.acli") version "1.2.1"
  }
  ```
  or
  ```kotlin
  // root build.gradle.kts
  plugins {
      id("io.github.wendevlife.acli") version "1.2.1"
  }
  ```
  Gradle resolves the plugin from the Gradle Plugin Portal; its `acli-core` dependency resolves from Maven Central (both repositories are standard Gradle plugin dependency repositories).
- **Version alignment:** plugin version == CLI version == release tag (`-PreleaseVersion`). Plugin and `acli-core` versions are locked in the same release; cross-version mixing is not supported or tested. The plugin artifact declares an exact `acli-core` dependency on the same version, so Gradle resolves the matching core transitively.

## Configuration surface

### Extension DSL

```kotlin
acli {
    structure {
        database.set("room")           // none | room | datastore
        networking.set("retrofit")     // none | retrofit | ktor
        di.set("hilt")                 // none | hilt | koin
        stateManagement.set("orbit")   // none | viewmodel | orbit | molecule | ballast
        backend.set("firebase")        // none | firebase | supabase
    }
    dryRun.set(false)
}
```

- All extension properties are Gradle `Property<String>`/`Property<Boolean>` (Provider API, configuration-cache friendly). Values use the same ids as `acli.yaml` schema v4 (`none|room|datastore`, `none|retrofit|ktor`, `none|hilt|koin`, `none|viewmodel|orbit|molecule|ballast`, `none|firebase|supabase`).
- Unset properties mean **preserve the current `acli.yaml` selection** for `acliSetup` (catalogue defaults `none` when no `acli.yaml` exists). An explicit `none` clears the selection.
- Invalid ids fail the task with a clear message matching CLI usage semantics (CLI exit `2` family).

### Project properties (automation parity)

| Property | Maps to | Notes |
| --- | --- | --- |
| `-Pacli.database=<id>` | `acliSetup` database selection | overrides extension value |
| `-Pacli.networking=<id>` | networking selection | overrides extension value |
| `-Pacli.di=<id>` | DI selection | overrides extension value |
| `-Pacli.stateManagement=<id>` | state-management selection | CLI `--state` maps to this name |
| `-Pacli.backend=<id>` | backend selection | overrides extension value |
| `-Pacli.dryRun=true` | dry-run preview for all plugin tasks | strict `true`/`false`; invalid value fails the task |

Precedence: project property > extension DSL value > existing `acli.yaml` selection (preserve). No prompts are ever shown; missing selections keep the current structure. `acliSetup` with no changed selections is a successful no-op (`No changes needed`, zero writes).

### Tasks (v1 slice)

| Task | CLI equivalent | Writes | Behavior / failure |
| --- | --- | --- | --- |
| `acliSetup` | `acli setup [path]` non-interactive (existing project) | `acli.yaml`, Version Catalog, app module build script, generated scaffolds | Uses `SetupService` with existing-project routing; applies add/change/remove for the five structure groups; same deterministic output as the CLI; conflicts refuse with no writes; `--validate` family is not invoked. Fails on non-Android/non-Kotlin/Java/unsupported project or conflict (see failure semantics). |
| `acliDoctorFix` | `acli doctor [path] --fix` (catalogue v1) | `acli.yaml` scalar fields only (supported `config-mismatch` findings) | Uses `RemediationService`; only catalogue-v1 deterministic fixes; unsupported/ambiguous findings stay advisory; `-Pacli.dryRun=true` previews; re-diagnosis after apply; rollback on failure. |
| `acliValidate` | `acli validate [path]` (read-only) | none | Uses `ValidateProjectService`; prints findings; fails the Gradle build when blocking (`ERROR`) findings exist; succeeds on WARNING/INFO only or clean. No `--json` output in v1. |
| `acliMigrate` | `acli migrate [path]` | `acli.yaml` + `acli.yaml.v<from>.bak` | Uses `MigrateProjectService`; runs the contiguous chain (`v1 -> v2 -> v3 -> v4`); backup/validation/rollback preserved; `-Pacli.dryRun=true` previews; already-current is a successful no-op. |

**Later additive tasks (not v1):** `acliInspect`, `acliDeps*` edits/report, `acliGenerateScreen`/`acliGenerateIntegration`, create-new-project (`acli create`/`acli setup` create mode), interactive prompts, `--json` task output. These remain CLI-only until a later decision/task adds them with the same parity rules.

**Explicit non-task:** there is no `acliCreate` / create-new-project task in v1 — a Gradle plugin requires an existing Gradle project. Creating projects stays `acli create` / `acli setup <new-dir>` in the CLI.

### Validation semantics (no nested Gradle)

- Plugin tasks **never invoke `./gradlew`** or any external Gradle/JDK process (avoids nested builds, daemon conflicts, and configuration-cache violations).
- After `acliSetup`, users verify with the project's own Gradle build: `./gradlew acliSetup ... assembleDebug testDebugUnitTest` (Gradle automatically reconfigures when build scripts/catalog change; the ACLI task itself does not wire build tasks as dependencies/finalizers).
- `acliValidate` performs ACLI's static compatibility/config/dependency validation (read-only), not a wrapper build. Real compilation/testing is always the project's Gradle build.
- Documentation for `ACLI-054` shows the exact recommended invocation (`./gradlew acliSetup ...` followed by `./gradlew assembleDebug testDebugUnitTest`).

### Failure, logging, and exit semantics

- **Gradle failure** (non-zero task outcome) for: conflicts/hand-edited generated files/unmodified-removal conflicts, unsupported project (non-Android, Java, Groovy DSL/missing Version Catalog, multi-module generation limits), invalid option ids/properties, apply/rollback failure, blocking `acliValidate` findings.
- Messages reuse the CLI wording/context (relative file paths, reasons, guidance) via Gradle's task failure/exception output and lifecycle logging; the build fails fast with no partial writes (preflight conflicts before writes; byte-for-byte rollback on apply/validation failure, matching the CLI).
- **Success** for: applied changes, deterministic no-ops (`No changes needed`), dry-run previews, and `acliValidate` with only WARNING/INFO findings.
- **Logging:** deterministic change lines (analogous to CLI preview/apply output) at Gradle `lifecycle` level; value-free zero-secret guidance (for example Firebase `app/google-services.json`, Supabase `local.properties` keys) is logged in the same shape as the CLI; never print or write credential values.
- **No JSON/machine-readable task contract in v1:** Gradle task outcome and process exit status are the automation contract; adding JSON is a later decision (would need a documented Gradle-friendly shape, not the CLI `--json` stdout contract).

### Safety, parity, and zero-secret guarantees

- All mutations go through the same `acli-core` code as the CLI: `GenerationChangePlan`/`GenerationPlanApplier`, `ProjectFileWriter`/`AtomicFileWrites` (POSIX permission preservation, executable `gradlew`), preflight conflict checks, atomic replacement, byte-for-byte restore on failure, unmodified-output-only removals, hand-edit conflict refusal, and idempotent reruns.
- Structure semantics match the CLI: single-select groups, catalogue v3 ids/order, shared dependency/KSP/Ktor reuse, schema v4 `acli.yaml` persistence, `molecule` Kotlin+Compose-only restriction, Java/support refusals, no toolchain/Gradle/AGP/SDK version rewrites.
- **Zero-secret:** the plugin never writes or prints credentials; Firebase (`app/google-services.json`) and Supabase (`local.properties` keys) guidance is value-free; local properties remain gitignored; no environment/credential inspection beyond what the CLI already does.
- **Project scope:** operates only on the target root project directory passed to the tasks; no writes outside the project root, symlink-escape checks preserved (`ProjectPaths`); no network access beyond normal Gradle dependency resolution (the ACLI tasks themselves do not download anything or call services).

### Configuration cache, up-to-date checks, concurrency

- **Configuration cache compatible:** all task inputs captured as Gradle Providers/Properties at configuration time; no `Project`/`Task.project` access at execution; no `System.getenv` reads at execution; tasks use the project directory via a captured `DirectoryProperty`/`File` input. CI/test verification runs with `--configuration-cache` and `--configuration-cache-problems=fail`.
- **Always-run tasks:** plugin tasks are `@DisableCachingByDefault` and declare no tracked outputs (project files are mutated in place); Gradle always executes them, so up-to-date state can never mask an external edit. Idempotent no-op reruns are fast and report no changes.
- **No parallelism within ACLI tasks:** tasks operate sequentially on the same project; the plugin does not enable parallel execution of ACLI tasks on the same directory. Gradle's normal task graph may still run other tasks around them; ACLI tasks are not wired to build tasks.
- Gradle reconfiguration: after `acliSetup`/`acliMigrate` changes build scripts/catalog, the next Gradle invocation picks them up (standard Gradle behavior); within the same invocation the already-configured model is unchanged.

## Publishing plan

### Channels and coordinates

| Artifact | Channel | Coordinates | Notes |
| --- | --- | --- | --- |
| `acli-gradle-plugin` + marker | **Gradle Plugin Portal** (`publishPlugins`) | marker `io.github.wendevlife.acli:io.github.wendevlife.acli.gradle.plugin:<version>`; implementation artifact published by the Portal (`io.github.wendevlife:acli-gradle-plugin:<version>`) | Consumers use `plugins { id("io.github.wendevlife.acli") version "<version>" }`; Portal resolves the marker and plugin artifact; `acli-core` resolves from Maven Central. |
| `acli-core` (and `acli-cli`) | **Maven Central** (Central Portal) | `io.github.wendevlife:acli-core:<version>`, `io.github.wendevlife:acli-cli:<version>` | Required transitively for the plugin and available as libraries; Maven Central artifacts are signed (PGP) with sources/javadoc jars. |
| GitHub Packages | rejected as public channel | — | Consumers need authentication tokens; not suitable for public `plugins { }` resolution. |
| Snapshots (`1.0-SNAPSHOT`) | not published | — | Local `publishToMavenLocal` only. |

- **Group ownership:** `io.github.wendevlife` is the target Maven Central group (GitHub namespace verification via the `WenDEVLIFE` account). The Gradle Plugin Portal requires a plugin id and its Maven group to share the same top-level namespace, so the plugin id is `io.github.wendevlife.acli` — a child namespace of `io.github.wendevlife`, which the Central parent namespace covers once verified — and its marker will publish under group `io.github.wendevlife.acli` once the Portal publish succeeds. The Kotlin package (`wendev.acli.gradle`) is intentionally unchanged.
- **Release versioning:** `v<semver>` tags on green `master` commits; `-PreleaseVersion=<version>` applied uniformly to all modules; published versions are immutable; no snapshot/unreleased artifact is pushed automatically.

### Credentials and CI publishing

| Secret | Used by | Scope |
| --- | --- | --- |
| `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` | `com.gradle.plugin-publish` (`publishPlugins`) | Gradle Plugin Portal API key/secret for the `WenDEVLIFE` account |
| `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` | Maven Central (Central Portal token) | Publishing `acli-core`/`acli-cli`/plugin artifacts |
| `SIGNING_KEY`, `SIGNING_PASSWORD` (optional `SIGNING_KEY_ID`) | Gradle `signing` plugin (in-memory PGP key) | Detached signatures required by Maven Central |

- Secrets are **repository secrets only** (never committed, never echoed); the publish workflow is gated: tag push + explicit publish job, with a **dry-run/local-repository mode** (`-PpublishRepositoryDir=<path>` or `publishToMavenLocal`) exercised in CI without secrets.
- **Local verification path (always available):** `./gradlew publishToMavenLocal -PreleaseVersion=<version>` (or `-PpublishRepositoryDir=...` local file repo), then a consuming Android Studio-project smoke applies the plugin from `mavenLocal()`/the local repo and runs `acliSetup`/`acliValidate` with the project's own wrapper.
- Publishing failure leaves the release tag/artifacts untouched for GitHub Releases (existing workflow independent); Maven Central/Portal requires a new version after a partial publish — never reuse a published version.
- Maven Central metadata: POM name/description/URL, SCM (`https://github.com/WenDEVLIFE/acli`), developer (`WenDEVLIFE`), Apache-2.0 license, `LICENSE`/`NOTICE` packaged; Plugin Portal metadata: name, description, website, vcs, tags (accurate, no Google/Android Studio endorsement claims; nominative references only, no third-party logos).

### License and trademark notes

- ACLI is Apache-2.0; published artifacts include `LICENSE`/`NOTICE`; generated projects remain independent from ACLI's license.
- "Android", "Android Studio", "Google Play", "Firebase", "Supabase" are trademarks of their respective owners; plugin/docs/portal listing use plain-text nominative references only (no logos, no implied partnership/endorsement). No third-party trademarks/logos are shipped.

## Compatibility matrix

| Component | Supported / tested | Notes |
| --- | --- | --- |
| Gradle | `9.6.0`–`9.9.3` (baseline wrapper `9.6.0`; Android Studio Quail 3 projects use `9.9.3`) | Gradle 9 API; minimum supported wrapper `9.6.0` for ACLI plugin tasks (projects on older Gradle are out of scope; plugin fails clearly) |
| Android Gradle Plugin | `9.3.0`–`9.5.3` (real-build verified range) | Plugin has no AGP API dependency; static inspection/edits match the CLI; untested AGP versions are not claimed |
| Project shape | Existing **Kotlin** Android project, Gradle **Kotlin DSL**, `app` module, `gradle/libs.versions.toml` | Same structural limits as the CLI (`molecule` requires Kotlin+Compose; Java projects refused; Groovy DSL/custom catalogs/multi-module generation unsupported) |
| Kotlin baseline | `2.4.10` generated/validated baseline; generated projects may carry other Kotlin versions | ACLI does not rewrite toolchain versions |
| JVM | Gradle daemon JDK 17+ (plugin/core bytecode 17); JDK 21 tested; CLI launcher requires Java 21 | JDK 25 daemon compatible where Gradle/AGP support it |
| Android Studio | Quail 3 (2026.1.3) project flows, including AGP `9.3.0` / Gradle `9.9.3` | Plugin does not require an IDE plugin |
| OS | macOS, Windows, Linux | Windows launcher (`acli.bat`) and POSIX launcher (`acli`) unchanged; plugin tests run cross-platform where feasible |
| Configuration cache | required compatible (`--configuration-cache`); up-to-date/build cache disabled for ACLI tasks; always-run, idempotent no-op | Verified in `ACLI-053`/`ACLI-054` TestKit tests and consumer smokes (`--configuration-cache-problems=fail`) |

## Verification plan (ACLI-052–ACLI-054)

1. **ACLI-052:** multi-module refactor; `./gradlew build`/`test` across modules; CLI distribution smoke (`--version`, `--help`, create/JSON/exit codes) and `releaseArtifacts` checksum/launcher smoke unchanged; `publishToMavenLocal` produces core/CLI artifacts; plugin marker/extension skeleton builds.
2. **ACLI-053:** Gradle TestKit functional tests: plugin applied to Kotlin DSL fixture projects; `acliSetup` dry-run/apply/reconfigure add-switch-remove/conflict/rollback/no-op; `acliDoctorFix` dry-run/apply; `acliValidate` clean/blocking; `acliMigrate` v1–v4/preview/backup; invalid ids/properties; Java/non-Android/missing catalog refusal; configuration cache `--configuration-cache-problems=fail`; no nested Gradle invocation (assert no wrapper execution).
3. **ACLI-054:** publish locally/from test repository; consume the plugin in a real Android Studio-created project (AGP `9.3.0`–`9.5.3`, Gradle `9.6.0`/`9.9.3`) on macOS, Windows, and Linux where feasible: `./gradlew acliSetup -Pacli.backend=firebase ...` and `-Pacli.backend=supabase ...`, then `assembleDebug testDebugUnitTest`; verify clean `doctor`/`validate`, zero-secret guidance/no credential files, idempotent rerun; `acliDoctorFix`/`acliValidate`/`acliMigrate` tasks; plugin removal/upgrade behavior; CI publish dry-run and secret-gated publish workflow; docs + TASK evidence.

## Non-goals and rejected alternatives

**Non-goals (v1):**

- No Android Studio IDE plugin or project wizard (CLI `acli setup` remains the interactive UI).
- No interactive prompts in Gradle tasks.
- No create-new-project task (`acliCreate`) in Gradle; creating projects remains CLI-only.
- No `acliInspect`/`acliDeps*`/`acliGenerate*` tasks in the v1 slice (later additive tasks).
- No `--json`/machine-readable task output or `--validate` flag in v1.
- No automatic publishing; snapshots and untagged builds are never published.
- No multi-module/feature-module generation changes; no Groovy DSL/custom Catalog support; no rewrites of Gradle/AGP/Kotlin/SDK/toolchain versions.
- No dependency on AGP or the Android SDK at plugin compile/runtime; no network calls from ACLI tasks beyond normal dependency resolution.
- No Homebrew/other package-manager distribution in Phase 10 (possible later).

**Rejected alternatives:**

| Alternative | Why rejected |
| --- | --- |
| Thin Gradle task that shells out to the CLI jar/binary (`JavaExec`) | Duplicates distribution/classpath, adds nested process/daemon risk, gives no typed Gradle extension/properties, and bypasses configuration-cache-friendly inputs. |
| Publish only the CLI to Maven Central/Homebrew | Does not provide `./gradlew acliSetup` for existing Studio projects; kept as a possible later distribution for the CLI itself. |
| GitHub Packages as the public consumer channel | Requires auth tokens for consumers; unsuitable for `plugins { }` resolution. |
| Plugin depending on AGP APIs at compile/runtime | Couples releases to AGP versions; the static inspection/edit model already works across AGP 9.3–9.5 without AGP APIs. |
| Nested `./gradlew` invocation from `acliSetup --validate` | Nested builds/daemon conflicts and configuration-cache issues; validation belongs to the project's Gradle build. |
| Interactive prompts in Gradle tasks | Gradle tasks are non-interactive and CI-driven; prompts belong to the CLI (`acli setup`). |
| Configuration-cache-incompatible tasks or cached/up-to-date project mutators | Unsafe stale-state risk; tasks are configuration-cache compatible, always-run, and idempotent. |
| Plugin operating in `settings.gradle.kts` only / applying to every module | ACLI edits the root project's structure (`acli.yaml`, catalog, app module); a single root extension/tasks keeps scope deterministic. |

## Owner actions and open prerequisites (not code blockers)

- Confirm/create publishing accounts and secrets in repository settings before `ACLI-054` publish: Gradle Plugin Portal API key/secret (`WenDEVLIFE` account), Maven Central Central Portal token for group `io.github.wendevlife`, PGP signing key + passphrase (`SIGNING_KEY`, `SIGNING_PASSWORD`).
- ~~Confirm the final Maven group preference (`io.github.wendevlife` recommended vs `wendev.acli` if domain ownership is available) before the first publish; coordinates are config-only.~~ Resolved: `io.github.wendevlife` is the chosen Central group (GitHub `WenDEVLIFE` namespace); the plugin id was renamed to `io.github.wendevlife.acli` for v1.2.1 to satisfy the Gradle Plugin Portal namespace rule.
- Confirm Plugin Portal listing metadata (name, description, tags, links) and trademark wording; no Google/Android branding is used.

## Related documents

- [guided-setup.md](guided-setup.md) — guided setup/reconfiguration catalogue, schema v4, safety and automation contracts (`ACLI-042`–`ACLI-050`)
- [backend-options.md](backend-options.md) — catalogue v3 `backend` group and zero-secret contract
- [state-management-options.md](state-management-options.md) — catalogue v2 state-management options
- [cli-commands.md](cli-commands.md) — CLI syntax, options, and behavior
- [cli-automation.md](cli-automation.md) — non-interactive/JSON/exit-code contract (CLI)
- [docs/development/release.md](../development/release.md) — existing CLI release engineering and tag workflow
- [TASK.md](../../TASK.md) — Phase 10 tasks (`ACLI-051`–`ACLI-054`)
- [docs/roadmap.md](../roadmap.md) — Phase 10 outcome and exit criteria
