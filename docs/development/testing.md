# Testing Strategy

## Current state

| Item | Status |
| --- | --- |
| Test framework configuration | `testImplementation(libs.kotlin.test)` (from `gradle/libs.versions.toml`) and `tasks.test { useJUnitPlatform() }` are configured in `build.gradle.kts` |
| Test stack | JUnit 5 / Kotlin Test |
| Test sources | `acli-cli/src/test/kotlin/wendev/acli/AcliHelpTest.kt` (4), `acli-core/src/test/kotlin/wendev/acli/engines/project/ProjectInspectorTest.kt` (12), `acli-cli/src/test/kotlin/wendev/acli/cli/InspectCommandTest.kt` (2), `acli-core/src/test/kotlin/wendev/acli/engines/generator/ProjectGeneratorTest.kt` (4), `acli-core/src/test/kotlin/wendev/acli/core/application/CreateProjectServiceTest.kt` (10), `acli-cli/src/test/kotlin/wendev/acli/cli/CreateCommandTest.kt` (9), `acli-core/src/test/kotlin/wendev/acli/core/application/InitProjectServiceTest.kt` (6), `acli-cli/src/test/kotlin/wendev/acli/cli/InitCommandTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/engines/generator/WrapperBuildValidatorTest.kt` (13), `acli-core/src/test/kotlin/wendev/acli/core/configuration/AcliConfigLoaderTest.kt` (14), `acli-core/src/test/kotlin/wendev/acli/core/configuration/ConfigConsistencyCheckerTest.kt` (3), `acli-core/src/test/kotlin/wendev/acli/engines/compatibility/CompatibilityValidatorTest.kt` (8), `acli-core/src/test/kotlin/wendev/acli/core/application/ValidateProjectServiceTest.kt` (4), `acli-cli/src/test/kotlin/wendev/acli/cli/ValidateCommandTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/engines/dependency/DependencyReportBuilderTest.kt` (8), `acli-core/src/test/kotlin/wendev/acli/core/application/DependenciesReportServiceTest.kt` (2), `acli-cli/src/test/kotlin/wendev/acli/cli/DepsCommandTest.kt` (4), `acli-core/src/test/kotlin/wendev/acli/core/common/ProjectFileEditorTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/core/application/DependencyEditServiceTest.kt` (9), `acli-cli/src/test/kotlin/wendev/acli/cli/DepsEditCommandTest.kt` (6), `acli-core/src/test/kotlin/wendev/acli/core/application/DoctorServiceTest.kt` (5), `acli-cli/src/test/kotlin/wendev/acli/cli/DoctorCommandTest.kt` (12), `acli-core/src/test/kotlin/wendev/acli/engines/generator/GenerationPlanBuilderTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/core/common/GenerationPlanApplierTest.kt` (7), `acli-core/src/test/kotlin/wendev/acli/core/application/GenerateFeatureServiceTest.kt` (9), `acli-cli/src/test/kotlin/wendev/acli/cli/GenerateCommandTest.kt` (6), `acli-core/src/test/kotlin/wendev/acli/engines/generator/IntegrationPlannerTest.kt` (2), `acli-core/src/test/kotlin/wendev/acli/core/application/GenerateIntegrationServiceTest.kt` (11), `acli-cli/src/test/kotlin/wendev/acli/cli/GenerateIntegrationCommandTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/core/application/GenerationMatrixTest.kt` (4), `acli-core/src/test/kotlin/wendev/acli/engines/migration/ConfigMigrationEngineTest.kt` (8), `acli-core/src/test/kotlin/wendev/acli/core/application/MigrateProjectServiceTest.kt` (7), `acli-cli/src/test/kotlin/wendev/acli/cli/MigrateCommandTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/engines/project/MultiModuleDiagnosticsTest.kt` (5), `acli-cli/src/test/kotlin/wendev/acli/cli/AutomationContractTest.kt` (9), `acli-core/src/test/kotlin/wendev/acli/core/application/SetupServiceTest.kt` (21), `acli-cli/src/test/kotlin/wendev/acli/cli/SetupCommandTest.kt` (13), `acli-core/src/test/kotlin/wendev/acli/core/application/RemediationServiceTest.kt` (5), `acli-core/src/test/kotlin/wendev/acli/core/common/ProjectFileWriterTest.kt` (3), `acli-gradle-plugin/src/test/kotlin/wendev/acli/gradle/AcliGradlePluginFunctionalTest.kt` (9) |
| Test execution | `gradlew.bat test --rerun-tasks --console=plain` ran 284 tests in 40 suites, 0 failures (reports in `build/test-results/test/`; verified 2026-12-30 on Windows/JDK 21) |
| Verified build | `gradlew.bat build --console=plain` succeeded on 2026-12-23 |
| Existing test suite | CLI help/version, project inspection facts/dependencies/diagnostics on temporary fixtures, `inspect` command output and missing-directory failure, project template generation, create service validation/conflicts/dry-run, `create` command output/exit codes and `--validate` reporting, init service detected facts/conflicts/overrides, `init` command output/exit codes, wrapper validator NOT_RUN prerequisites, `acli.yaml` loader/validator error cases, configuration consistency comparison, compatibility rule evaluation (compatible/incompatible/unknown/uncovered/config fallback), validate service/CLI behavior, dependency report builder/service/CLI behavior, file-editor apply/restore/conflict/rollback, dependency edit service literal/catalog edits/dry-run/conflicts/rollback, deps edit CLI output/exit codes, consolidated doctor service findings, `doctor` CLI exit codes/help, generation plan builder create/update/insert/delete/preview/conflicts, generation plan applier apply/restore/preflight/rollback, generate feature service Compose/XML/Java/package-override/dry-run/conflicts/validation rollback, generate CLI output/exit codes/help, integration planner catalog/build/manifest requirements, integration service Room/DataStore/Retrofit/Ktor/Hilt/Koin happy paths/package override/dry-run/KSP sharing/conflicts/Java rejection/validation rollback, integration CLI output/exit codes/help, the cross-product generation matrix (deterministic screen/integration/combined output, clean generated projects, duplicates, unsupported combinations), configuration migrations (schema v1–v4 loading, single-step v1->v2 with backup/comments, v2->v3 structure migration, v3->v4 `config-v3-to-v4-backend` migration, multi-step injected chains including `v1 -> v2 -> v3 -> v4`, newer/unknown version refusal, conflicts, validation failure rollback, idempotent current files, CLI listing/dry-run/apply/rollback), multi-module diagnostics (clean/inconsistent/partial fixtures, cross-module namespace/SDK/JDK/plugin/dependency findings, module-scoped validation, large 40-module determinism/read-only/no-execution/performance budget), and automation contract coverage (JSON validity/determinism/single-line/no-ANSI for inspect/validate/doctor/deps/create/init/generate/migrate, stdout/stderr separation, exit codes 0/1/2/3 with Clikt usage-error normalization, non-interactive refusals, `--json` help coverage), and safe remediation coverage (`doctor --fix`/`--dry-run` all catalogue-v1 scalar fields, comments/quoting preservation, unsupported/not-auto-fixable cases, conflict refusal, byte-for-byte rollback, idempotence, blocking-finding exit `3`, additive `remediation` JSON), and guided setup/reconfiguration coverage (`acli setup` existing/new routing, interactive confirm/cancel input seam and all-five-option menu, shared-KSP add/switch removals, ViewModel add/remove, catalogue v2 extended state management `orbit`/`molecule`/`ballast` add/change/remove, shared-dependency retention/release across switches, hand-edited scaffold and catalog/accessor conflict refusals, molecule Kotlin+Compose-only restriction (exit `2`, no writes), validation rollback/cleanup, schema-v3 config + `config-v2-to-v3-structure` migration, invalid `--state` exit `2`, idempotent no-op reruns, and single-document deterministic JSON with `selections.stateManagement` ids), and backend setup coverage (`--backend firebase`/`supabase` add/switch/remove for existing and new Compose/XML projects, Ktor/serialization/desugaring/shared-dependency retention and release, zero-secret value-free guidance and sentinel checks without writing `google-services.json`/`local.properties`, schema v4 loader/migration chain `v1 -> v2 -> v3 -> v4` with `config-v3-to-v4-backend` and backup/rollback/idempotence, hand-edited scaffold/catalog/coordinate/anchor conflicts, validation rollback, idempotent no-op reruns, `--backend` valid/invalid exit codes, and JSON `selections.backend`/`currentSelections.backend`) |

### Multi-module performance expectations

`MultiModuleDiagnosticsTest` includes a representative large synthetic project: 40 modules (1 application + 39 libraries), each with a build script, manifest, and 10 Kotlin source files (400 source files total), plus root settings/build and wrapper properties. On 2026-12-23 (Windows, JDK 21, warm JVM) `ProjectInspector.inspect` completed in about **52 ms**; the test asserts a **15 s** budget to catch pathological regressions while tolerating slow CI hosts. The same test verifies deterministic output (two inspections are equal), read-only behavior (file hashes unchanged), and no target script execution (fake `gradlew`/`gradlew.bat` scripts do not run). Source-language detection short-circuits on the first matching source file as a performance safeguard. Details and diagnostic rules are in [multi-module-diagnostics.md](../specifications/multi-module-diagnostics.md).

That `MultiModuleDiagnosticsTest` fixture and timing are documented in [multi-module-diagnostics.md](../specifications/multi-module-diagnostics.md).

CI (`.github/workflows/ci.yml`) additionally runs a **CLI automation smoke** after `installDist`: `--version`, `--help`, JSON output for `create`/`init`/`inspect`/`deps`/`validate`/`doctor`/`migrate --list`, and a usage-error exit-code `2` assertion. It requires no Android SDK or network. See [cli-automation.md](../specifications/cli-automation.md). CI also runs the **interactive `setup` PTY menu smoke** (`.github/scripts/setup-menu-smoke.py`, including catalogue v2 `orbit` add and `orbit` → `molecule` switch flows, plus catalogue v3 `backend` add `firebase`, switch `firebase` -> `supabase`, and remove to `none` flows), and release verification runs the same script against the extracted release artifact.

CI also runs a **Linux release-artifact smoke** (`ACLI-037`): `./gradlew clean releaseArtifacts "-PreleaseVersion=0.0.0-ci"`, `sha256sum -c SHA256SUMS`, zip extraction, POSIX launcher `bin/acli --version`/`--help`, and `LICENSE`/`NOTICE` presence. Local Windows verification additionally exercises `bin\acli.bat`, checksum verification, and reproducible double clean builds; see [release.md](release.md).

`ACLI-006` established this initial test infrastructure. The build succeeding means the project compiles and assembles; it does **not** mean tests ran — check the test task output or `build/test-results/test/`. Add tests for every new command, engine behavior, or bug fix.

## TDD strategy

New behavior follows **Red → Green → Refactor**:

1. **Red.** Write a small automated test that describes the desired behavior and watch it fail for the right reason.
2. **Green.** Implement the smallest change that makes the test pass.
3. **Refactor.** Improve names and structure without changing behavior, keeping tests green.

For pure logic (domain models, compatibility rules, template rendering, change planning), unit tests come first. For file-system and process behavior, write integration tests against temporary projects. Bug fixes start with a regression test that fails before the fix.

When a change cannot be driven by a test first (for example, exploratory Gradle configuration), add the test in the same change and state clearly what was verified manually.

## Test levels

The levels below are **Implemented** and active for the corresponding code.

| Level | Scope | Examples |
| --- | --- | --- |
| Unit tests | Pure functions and classes with no real filesystem, terminal, or network | Domain models, change-plan construction, compatibility rule evaluation, template parameter validation |
| Integration tests | Engines and application services with real temporary directories and fixture projects | Project inspection against fixture Gradle files and manifests; dependency plan generation; safe-write conflict detection |
| CLI tests | Command parsing, help output, exit codes, stdout/stderr separation | `acli --help`, `acli --version`, invalid options, command failures |
| Generated project tests | Output produced by ACLI for managed Android projects | Verify generated file set and contents; run the generated project's own Gradle Wrapper build/tests where feasible |
| Gradle build verification | The ACLI project itself builds through its wrapper | `gradlew.bat build --console=plain` (and `./gradlew build --console=plain`) |
| Regression tests | A previously broken behavior stays fixed | A test reproducing the reported defect, added with the fix |

### Unit tests

- Fast, deterministic, and free of external processes.
- Use fakes/stubs at engine and filesystem boundaries where appropriate.

### Integration tests

- Exercise real file parsing and safe-write behavior against a temporary directory created per test (for example JUnit's `@TempDir` or Kotlin test's temporary directory support).
- Fixture projects should be minimal and committed under `src/test/resources/` when static, or built programmatically in the temp directory when variations matter.
- Tests must clean up or isolate temporary directories; never write into the repository working tree.

### CLI tests

- Test commands through the command layer, capturing stdout, stderr, and exit codes (current example: `AcliCommand().test(...)` in `AcliHelpTest`).
- Cover help output, version output, invalid usage, successful read-only commands, conflict errors, and non-interactive behavior.
- Avoid asserting exact ANSI styling unless explicitly testing terminal behavior; assert plain, stable output where possible.

### Generated project tests

- Generated Android projects must be validated with **actual builds/tests where feasible** — never assumed to work because files were written.
- Validation is expected to use the generated project's own Gradle Wrapper and network access when dependencies are not already cached. If validation cannot run in a given environment (missing Android SDK, offline CI), the test or command must report that clearly instead of silently passing.
- Start with fast structural checks (expected files, Gradle settings, manifest, configuration) and use build validation in dedicated tests or CI jobs that can provide the required environment.

## Expectations for all tests

- **Deterministic.** No uncontrolled clock, randomness, network, or machine-specific paths. Inject or fix time/randomness where relevant. Tests must not depend on execution order.
- **Run through the Gradle Wrapper.** Use `gradlew.bat test --console=plain` on Windows or `./gradlew test --console=plain` on macOS/Linux. Do not rely on IDE-only runners as verification.
- **No false claims.** Never state or imply tests passed without actually executing them. If no tests exist or a suite could not run, say so explicitly. `:test NO-SOURCE` is not a passing test run.
- **Avoid network and external services** unless the test specifically requires them. Tests that require network access must be clearly identified and must not be the only coverage of core logic.
- **No secrets or real credentials** in tests, fixtures, or output.
- **Do not touch repository files** during a test run; all output goes to temporary directories.
- **Fail loudly.** No skipped assertions, no swallowed exceptions, no tests that always pass.
- **Don't delete or weaken tests** to make a change green.

## Naming and structure

- Test sources live under each module's `src/test/kotlin/` (`acli-core`, `acli-cli`, `acli-gradle-plugin`) and mirror the production package structure. Example (proposed): production `wendev.acli.engines.project.ProjectInspector` → test `wendev.acli.engines.project.ProjectInspectorTest`.
- Test class names use `<Subject>Test`.
- Test function names describe the behavior and expected outcome in plain language, for example `reports missing settings file`, `refuses to overwrite existing file`.
- Shared test helpers belong near the tests that use them; cross-cutting fixtures belong in `src/test/resources/` or a future dedicated test module (see [architecture.md](../architecture.md)).
- Use `src/test/resources/` for static fixture data. Do not commit large binaries or generated Gradle caches.

## Test data and temporary directories

- Prefer small, readable fixtures that represent a specific project shape (single-module Kotlin/Compose, Java/XML, multi-module, missing files, malformed files).
- Build mutable fixtures in temporary directories so tests can be run in parallel and leave no residue.
- Keep line endings and encodings explicit where they matter. Do not assume a specific OS path separator in test assertions.

## Coverage and quality bar

- Every new command, engine behavior, or bug fix has automated tests at the appropriate level.
- No coverage tool or numeric threshold is configured; do not claim coverage until a tool is added and run.
- When a behavior affects generated files or user projects, tests should assert both the resulting content/structure and failure modes (conflicts, invalid input, validation errors).
- Reviewers check that tests actually exercise the change and would fail without it.

## CI and future work

CI is configured in `.github/workflows/ci.yml` (`ACLI-011`): it runs the wrapper test and build tasks on Java 21 and fails when the test task produces no test reports (`NO-SOURCE`). First successful run: https://github.com/WenDEVLIFE/acli/actions/runs/51085100347. See [build-system.md](build-system.md) and [CONTRIBUTING.md](../../CONTRIBUTING.md).

## Related documents

- [setup.md](setup.md) — environment and wrapper commands
- [build-system.md](build-system.md) — Gradle configuration
- [coding-standards.md](coding-standards.md) — coding conventions
- [CONTRIBUTING.md](../../CONTRIBUTING.md) — pull request testing requirements
