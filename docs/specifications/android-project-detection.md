# Android Project Detection Catalogue

> **Status: Planned (Phase 2 groundwork).** No detection logic is implemented yet. This catalogue defines the read-only knowledge base that the project inspection engine will use. It is consistent with [android-support.md](android-support.md) and [architecture.md](../architecture.md).

This catalogue lists the signals ACLI intends to read when inspecting a native Android project. Detection is strictly **read-only**: it parses well-known files and directories and never executes target project code, Gradle scripts, or builds.

## Conventions

- **Confidence levels** used below:
  - **High** — value is read directly from a well-known declaration in a standard file.
  - **Medium** — value comes from a common but non-standard location or from pattern matching (for example source directory names).
  - **Low** — value is inferred from indirect signals and must be reported as inferred, never as a detected fact.
- **Facts vs. inference:** output must distinguish detected values from inferred or unknown values (see [requirements.md](../requirements.md), FR-005).
- **Unparseable input:** when a file is missing, malformed, or uses an unsupported form (for example Groovy DSL, interpolated versions, runtime-computed values), ACLI reports the fact as unknown with the reason and the file it attempted to read. It does not guess.
- **No AGP on the ACLI classpath:** all signals are obtained by reading text files; the Android Gradle Plugin is never applied or loaded.

## Project identity

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Android project presence | Whether the directory is a Gradle-based native Android project | `settings.gradle.kts` plus an AGP plugin ID (`com.android.application`, `com.android.library`, `com.android.dynamic-feature`, `com.android.test`) in a build script or Version Catalog | High | Non-Android Gradle projects (plain Kotlin/JVM), empty directories, nested projects, Groovy-only projects |
| AGP application ID | `applicationId` declared for the application module | Module `build.gradle.kts` (`defaultConfig { applicationId = "..." }`) or `AndroidManifest.xml` `package` attribute (legacy) | High | Application ID supplied by a Version Catalog alias, flavor overrides, build-type suffixes, no application module (library-only project) |
| Namespace | Kotlin/Java package namespace | Module `build.gradle.kts` (`android { namespace = "..." }`) | High | Namespace only in manifest (older AGP), missing namespace |
| Project root | Directory treated as the project root | Directory containing `settings.gradle.kts` | High | `settings.gradle.kts` absent (single-module builds with only `build.gradle.kts`); Gradle root vs. app module confusion |

## Gradle setup

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Gradle Wrapper version | Pinned Gradle distribution version | `gradle/wrapper/gradle-wrapper.properties` (`distributionUrl`) | High | Wrapper missing; URL uses a custom distribution; non-standard property key |
| Gradle wrapper presence | Whether `gradlew` and `gradlew.bat` exist | Project root files | High | Only one script present; wrapper scripts present without properties |
| Included modules | Module paths included in the build | `settings.gradle.kts` (`include(...)`, `includeBuild(...)`) | High | Dynamic include loops, renamed build files, modules discovered by directory layout only |
| Build script style | Kotlin DSL vs. Groovy DSL | Presence of `*.gradle.kts` vs. `*.gradle` files | High | Mixed Kotlin and Groovy scripts in one project |
| Gradle properties | Relevant toolchain properties (`org.gradle.java.home`, toolchain settings, etc.) | `gradle.properties` at project root and `~/.gradle/gradle.properties` is **not** read (machine-specific) | Medium | Commented entries, whitespace variations, project property overridden by CLI |

## Plugins and versions

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| AGP version | Android Gradle Plugin version | Root `build.gradle.kts` `plugins { id("com.android.application") version "..." }`, `buildscript` classpath, Version Catalog `[plugins]`, or plugin alias resolved through the catalog | High | Version supplied by a convention plugin or settings plugin; version as a catalog `version.ref`; versionless declarations (`apply false` in root, applied in module) |
| Kotlin plugin version | Kotlin Gradle plugin version | Root/module `build.gradle.kts` plugins block, Version Catalog `[plugins]` | High | Versionless plugin declaration resolved by a platform/BOM; KMP plugin IDs (`org.jetbrains.kotlin.multiplatform`) |
| Compose compiler plugin | Presence/version of the Compose compiler plugin | Module `build.gradle.kts` plugins block, Version Catalog | High | Compose compiler configured via `composeOptions.kotlinCompilerExtensionVersion` (older AGP/Kotlin) |
| Other plugins | Plugin IDs declared with or without versions | `plugins` blocks, Version Catalog `[plugins]` | Medium | Plugins applied from a convention plugin or `buildSrc`; versionless aliases |

## Version Catalogs

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Catalog presence | Whether a Gradle Version Catalog exists | Presence of `gradle/libs.versions.toml` and `versionCatalogs { create(...) }` blocks in `settings.gradle.kts` | High | Custom catalog file names or paths; multiple catalogs; catalog declared in a convention plugin |
| Catalog entries | Versions, libraries, plugins, and bundles | `gradle/libs.versions.toml` TOML sections (`[versions]`, `[libraries]`, `[plugins]`, `[bundles]`) | High | Rich version constraints (ranges, `strictly`, `reject`), `version.ref` pointing to a missing version, aliases referenced from build scripts |
| Catalog usage | Which aliases are referenced by build scripts | `libs.<alias>` usage in `*.gradle.kts` | Medium | Aliases passed through convention plugins or `buildSrc`; dynamically computed alias names |

## Source languages and structure

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Kotlin sources | Whether Kotlin source exists | `src/main/kotlin`, `src/main/java` (Android Studio commonly stores Kotlin files under the Java source root), `src/test/kotlin`, `src/androidTest/kotlin`, custom `sourceSets` declarations | High | Generated or build-configurator-added source directories; KMP layout (`src/commonMain/kotlin`) |
| Java sources | Whether Java source exists | `src/main/java`, `src/main/kotlin`, `src/test/java`, `src/androidTest/java`, custom `sourceSets` declarations | High | Mixed Kotlin/Java modules; Java only in generated directories |
| Source sets / module layout | Module directories, build types, flavors | Module `build.gradle.kts` `android { buildTypes, productFlavors, sourceSets }` | Medium | Convention-plugin configuration; computed flavor definitions |
| Package structure | Package/namespace directories under source roots | Directory tree under `src/main/kotlin` and `src/main/java` | Medium | Non-standard source roots; packages unrelated to directory names |

## UI toolkit signals

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Jetpack Compose usage | Compose dependencies, build feature, and compiler plugin | Module `build.gradle.kts` (`buildFeatures { compose = true }`), dependencies on `androidx.compose.*`, Compose compiler plugin | High | Compose only in some modules/flavors; Compose Multiplatform; dependencies declared via Version Catalog aliases |
| XML Views usage | XML layouts, menus, and View bindings/View Binding | `res/layout/*.xml`, `res/menu/*.xml`, `buildFeatures { viewBinding = true }`, `findViewById`/binding usage in sources | Medium | Mixed Compose + XML projects; layouts present but unused; Compose interop with legacy Views |

## Toolchain and SDK

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| JDK / Java toolchain | Configured Java toolchain or source/target compatibility | `kotlin { jvmToolchain(...) }`, `java { toolchain { languageVersion = ... } }`, `compileOptions { sourceCompatibility/targetCompatibility }`, `kotlinOptions`/`compilerOptions` `jvmTarget` | High | Values set in convention plugins; `JavaVersion.VERSION_1_8` enum forms; toolchain auto-provisioned or absent |
| Android SDK levels | `compileSdk`, `minSdk`, `targetSdk` | Module `build.gradle.kts` `android { compileSdk = N; defaultConfig { minSdk = N; targetSdk = N } }` | High | Values from Version Catalog/deprecated `compileSdkVersion`/`minSdkVersion`; flavors overriding `minSdk`/`targetSdk`; preview/SDK-extension strings |
| Build Tools version | `buildToolsVersion` | Module `build.gradle.kts` | High | Usually omitted (AGP default); declared in flavors |

## Dependencies

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Declared dependencies | Dependency coordinates and configuration names | `dependencies { implementation(...), testImplementation(...), ... }` in module build scripts; Version Catalog aliases resolved to coordinates | High | BOM/platform-managed versions (`version` absent); string-notation coordinates; dynamic versions; dependencies added by convention plugins |
| Dependency versions | Literal or catalog-referenced versions | Build script strings and Version Catalog entries | High | Version ranges/rich constraints, `platform(...)` and enforced platforms, conflict resolution is not evaluated statically |
| Test dependencies and runner | Test libraries and instrumentation runner | `testImplementation`, `androidTestImplementation`, `defaultConfig { testInstrumentationRunner = "..." }` | Medium | Test fixtures (`testFixtures`), custom test configurations |

## Tests and manifests

| Fact | What is detected | Where it is read from | Confidence | Edge cases |
| --- | --- | --- | --- | --- |
| Test source presence | Whether unit/instrumented test sources exist | `src/test`, `src/androidTest` directories and custom source sets | High | Empty directories; tests only in generated source sets |
| Manifest presence and package | Android manifest files and package attributes | `src/main/AndroidManifest.xml` (per module and build variant), `res`/manifest overlay directories | High | Missing manifest; feature-module manifests; manifest placeholders (`${applicationId}`) |
| Manifest components | Activities, services, providers, receivers, permissions | `AndroidManifest.xml` elements | Medium | Manifest merging is not performed statically; components only declared in flavor manifests |
| ACLI configuration | Whether `acli.yaml` exists | Project root `acli.yaml` (see [project-configuration.md](project-configuration.md)) | High | Written by `acli init` (schema version 4 with `backend: none`, `ACLI-022`/`ACLI-043`/`ACLI-049`); loaded/validated by the schema v1–v4 loader (`ACLI-024`/`ACLI-043`/`ACLI-049`); migrated by `acli migrate` (`ACLI-034`/`ACLI-043`/`ACLI-049`); read by `validate`/`doctor`/`setup` |

## Edge cases and failure handling

- **Multi-module projects:** facts are collected per module and at the root; conflicting declarations across modules are reported as inconsistencies, not silently merged. Cross-module `version.ref` resolution must know which catalog is in scope.
- **Missing files:** a missing `settings.gradle.kts`, wrapper properties, manifest, or catalog yields an explicit "not found" result; detection does not crash and does not report a false negative as an error.
- **Malformed files:** parse failures produce an "unreadable" result with the file path and reason. Detection never applies a partial parse as if it were complete.
- **Non-Android projects:** a Gradle project without AGP plugin IDs is reported as "not detected as an Android project" with the evidence used; ACLI does not attempt Android-specific inspection beyond what is safe to read.
- **Groovy DSL:** files using Groovy DSL are detected but only best-effort parsed (planned to be limited to presence/version signals); results are marked low confidence unless a later task adds support.
- **Values computed at runtime:** Gradle scripts can compute values dynamically; static inspection cannot evaluate them. Such values are reported as unknown, not guessed.
- **No execution:** detection assumes target directories are untrusted. It reads files only, refuses path traversal outside the requested project root, and never invokes the target project's Gradle wrapper during inspection.

## Out of scope for this catalogue

- Exact output schemas and `acli inspect` options (see [cli-commands.md](cli-commands.md)).
- Compatibility rules and version matrices (see [android-support.md](android-support.md)).
- Change planning, safe writes, and generation (later phases).

## Related documents

- [docs/specifications/android-support.md](android-support.md) — Android support matrix and detection groundwork
- [docs/specifications/cli-commands.md](cli-commands.md) — `inspect` / `doctor` command surface
- [docs/specifications/project-configuration.md](project-configuration.md) — `acli.yaml` format
- [docs/architecture.md](../architecture.md) — Project Inspection engine
- [TASK.md](../../TASK.md) — `ACLI-013`
