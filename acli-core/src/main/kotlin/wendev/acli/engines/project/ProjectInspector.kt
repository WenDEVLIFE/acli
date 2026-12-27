package wendev.acli.engines.project

import wendev.acli.core.domain.AndroidSdkFacts
import wendev.acli.core.domain.CatalogLibrary
import wendev.acli.core.domain.CatalogPlugin
import wendev.acli.core.domain.CatalogSnapshot
import wendev.acli.core.domain.Confidence
import wendev.acli.core.domain.DependencyDeclaration
import wendev.acli.core.domain.Diagnostic
import wendev.acli.core.domain.DiagnosticSeverity
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.FactSource
import wendev.acli.core.domain.LanguageFacts
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.UiFacts
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Raised when the inspection target itself cannot be read (missing path, not a directory). */
class ProjectInspectionException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Read-only inspection of a Gradle-based Android project.
 *
 * The inspector only reads well-known project files and source directory listings. It never
 * executes target project code, Gradle scripts, or builds, and never writes to the target.
 */
class ProjectInspector(
    private val multiModuleDiagnostics: MultiModuleDiagnostics = MultiModuleDiagnostics(),
) {

    fun inspect(target: Path): ProjectSnapshot {
        val root = target.toAbsolutePath().normalize()
        if (!Files.exists(root)) {
            throw ProjectInspectionException("Target directory does not exist: $target")
        }
        if (!Files.isDirectory(root)) {
            throw ProjectInspectionException("Target is not a directory: $target")
        }

        val settingsFile = firstExistingFile(root, "settings.gradle.kts", "settings.gradle")
        val rootBuildFile = firstExistingFile(root, "build.gradle.kts", "build.gradle")

        val catalogPath = root.resolve(CATALOG_RELATIVE_PATH)
        val catalogPresent = Files.isRegularFile(catalogPath)
        val catalogText = if (catalogPresent) readTextOrNull(catalogPath) else null
        val catalog = catalogText?.let { GradleFileParser.parseCatalog(it) }

        val settingsText = settingsFile?.let { readTextOrNull(it) }
        val includes = settingsText?.let { GradleFileParser.parseIncludes(it) }.orEmpty()
        val moduleNames = when {
            includes.isNotEmpty() -> includes
            rootBuildFile != null || settingsFile != null -> listOf(":")
            else -> emptyList()
        }

        val moduleDirectories = moduleNames.associateWith { resolveModuleDirectory(root, it) }
        val buildFiles = linkedMapOf<String, Path>()
        if (rootBuildFile != null) {
            buildFiles[relativePath(root, rootBuildFile)] = rootBuildFile
        }
        val moduleBuildFiles = moduleNames.associateWith { moduleName ->
            moduleDirectories[moduleName]?.let { directory -> findBuildFile(directory) }
        }
        moduleBuildFiles.values.filterNotNull().forEach { buildFile ->
            val relative = relativePath(root, buildFile)
            buildFiles.putIfAbsent(relative, buildFile)
        }

        val buildTexts = buildFiles.mapValues { (_, path) -> readTextOrNull(path) }
        val declarationsByFile = buildTexts.mapValues { (relative, text) ->
            if (text == null) {
                emptyList()
            } else {
                GradleFileParser.parsePlugins(text, catalog).map { it.copy(sourcePath = relative) }
            }
        }
        val allDeclarations = declarationsByFile.values.flatten()

        val gradleWrapperVersion = detectGradleWrapperVersion(root)
        val agpVersion = detectPluginVersion(allDeclarations, ANDROID_PLUGIN_IDS, "Android Gradle Plugin")
        val kotlinPluginVersion = detectPluginVersion(
            allDeclarations,
            KOTLIN_PLATFORM_PLUGIN_IDS,
            "Kotlin",
            fallbackIdPrefix = "org.jetbrains.kotlin.",
        )
        val resolvedKotlinVersion = (kotlinPluginVersion as? Fact.Detected)?.value
        val catalogSnapshot = CatalogSnapshot(
            present = if (catalogPresent) {
                Fact.Detected(true, FactSource(CATALOG_RELATIVE_PATH), Confidence.HIGH)
            } else {
                Fact.Detected(false, FactSource(CATALOG_RELATIVE_PATH, "File not found"), Confidence.MEDIUM)
            },
            versions = catalog?.versions.orEmpty(),
            libraries = catalog?.libraries?.map { CatalogLibrary(it.alias, it.coordinate, it.version) }.orEmpty(),
            plugins = catalog?.plugins?.map { CatalogPlugin(it.alias, it.coordinate, it.version) }.orEmpty(),
        )

        val modules = moduleNames.map { moduleName ->
            val moduleDirectory = moduleDirectories[moduleName]
            val buildFile = moduleBuildFiles[moduleName]
            val buildRelative = buildFile?.let { relativePath(root, it) }
            val buildText = buildRelative?.let { buildTexts[it] }
            val strippedText = buildText?.let { GradleFileParser.stripComments(it) }
            val declarations = buildRelative?.let { declarationsByFile[it] }.orEmpty()
            val modulePluginIds = declarations.map { it.id }.distinct()

            val buildScriptFact: Fact<String> = when {
                moduleDirectory == null -> Fact.Unknown("Module directory resolves outside the project root: $moduleName")
                buildFile == null ->
                    Fact.Unknown("No build script found in module directory: ${relativeOrSelf(root, moduleDirectory)}")
                buildRelative != null -> Fact.Detected(buildRelative, FactSource(buildRelative))
                else -> Fact.Unknown("No build script found for module $moduleName")
            }

            ModuleSnapshot(
                name = moduleName,
                directory = moduleDirectory?.let { relativeOrSelf(root, it) } ?: "",
                buildScript = buildScriptFact,
                pluginIds = modulePluginIds,
                pluginVersions = declarations
                    .mapNotNull { declaration ->
                        declaration.version?.takeIf { it.isNotBlank() }?.let { declaration.id to it }
                    }
                    .toMap(),
                applicationId = extractStringFact(strippedText, buildRelative, "applicationId", APPLICATION_ID_REGEX),
                namespace = extractStringFact(strippedText, buildRelative, "namespace", NAMESPACE_REGEX),
                languages = detectLanguages(moduleDirectory, root),
                ui = detectUi(strippedText, buildRelative, moduleDirectory, root, catalog, modulePluginIds),
                androidSdk = detectAndroidSdk(strippedText, buildRelative),
                manifest = detectManifest(moduleDirectory, root),
                jdkVersion = detectJdkVersion(strippedText, buildRelative),
                dependencies = resolveDependencies(strippedText, buildRelative, catalog, resolvedKotlinVersion),
            )
        }

        val allPluginIds = allDeclarations.map { it.id }.distinct()
        val androidPluginIds = allPluginIds.filter { it in ANDROID_PLUGIN_IDS }
        val androidProject: Fact<Boolean> = when {
            buildFiles.isEmpty() ->
                Fact.Unknown("No Gradle build scripts were found in the target directory.")
            androidPluginIds.isNotEmpty() -> {
                val first = allDeclarations.first { it.id in ANDROID_PLUGIN_IDS }
                Fact.Detected(
                    value = true,
                    source = FactSource(first.sourcePath, "Android Gradle Plugin id: ${androidPluginIds.joinToString()}"),
                    confidence = Confidence.HIGH,
                )
            }
            else -> Fact.Detected(
                value = false,
                source = FactSource(
                    path = buildFiles.keys.first(),
                    detail = "Scanned build scripts: ${buildFiles.keys.joinToString()}",
                ),
                confidence = Confidence.MEDIUM,
            )
        }

        val diagnostics = (
            buildDiagnostics(
                root = root,
                settingsFile = settingsFile,
                buildFiles = buildFiles,
                androidProject = androidProject,
                gradleWrapperVersion = gradleWrapperVersion,
                agpVersion = agpVersion,
                kotlinPluginVersion = kotlinPluginVersion,
                allDeclarations = allDeclarations,
                moduleNames = moduleNames,
                moduleDirectories = moduleDirectories,
                moduleBuildFiles = moduleBuildFiles,
                modules = modules,
                catalogPresent = catalogPresent,
                catalogText = catalogText,
            ) + multiModuleDiagnostics.analyze(modules)
        ).sortedWith(DIAGNOSTIC_ORDER)

        return ProjectSnapshot(
            projectName = detectProjectName(
                settingsText = settingsText,
                settingsRelative = settingsFile?.let { relativePath(root, it) },
            ),
            androidProject = androidProject,
            modules = modules,
            gradleWrapperVersion = gradleWrapperVersion,
            agpVersion = agpVersion,
            kotlinPluginVersion = kotlinPluginVersion,
            versionCatalog = catalogSnapshot,
            diagnostics = diagnostics,
        )
    }

    private fun detectProjectName(settingsText: String?, settingsRelative: String?): Fact<String> {
        if (settingsText == null || settingsRelative == null) {
            return Fact.Unknown("No Gradle settings file could be read")
        }
        val stripped = GradleFileParser.stripComments(settingsText)
        val match = PROJECT_NAME_REGEX.find(stripped)
            ?: return Fact.Unknown("rootProject.name is not declared in $settingsRelative")
        val value = match.groupValues[1].trim()
        return when {
            value.isEmpty() -> Fact.Unknown("rootProject.name is empty in $settingsRelative")
            value.contains('$') -> Fact.Unknown("rootProject.name is not a literal value: $value")
            else -> Fact.Detected(value, FactSource(settingsRelative), Confidence.HIGH)
        }
    }

    private fun resolveDependencies(
        strippedBuildText: String?,
        buildRelative: String?,
        catalog: ParsedCatalog?,
        kotlinVersion: String?,
    ): List<DependencyDeclaration> {
        if (strippedBuildText == null || buildRelative == null) {
            return emptyList()
        }
        return GradleFileParser.parseDependencyCalls(strippedBuildText).map { raw ->
            DependencyDeclaration(
                configuration = raw.configuration,
                declaration = raw.expression,
                coordinate = resolveDependencyExpression(raw.expression, buildRelative, catalog, kotlinVersion),
            )
        }
    }

    private fun resolveDependencyExpression(
        expression: String,
        sourcePath: String,
        catalog: ParsedCatalog?,
        kotlinVersion: String?,
    ): Fact<String> {
        val source = FactSource(sourcePath)
        val trimmed = expression.trim()

        PLATFORM_WRAPPER_REGEX.matchEntire(trimmed)?.let { match ->
            return resolveDependencyExpression(match.groupValues[1].trim(), sourcePath, catalog, kotlinVersion)
        }

        PROJECT_DEPENDENCY_REGEX.matchEntire(trimmed)?.let { match ->
            return Fact.Detected("project(${match.groupValues[1]})", source)
        }

        KOTLIN_SHORTHAND_REGEX.matchEntire(trimmed)?.let { match ->
            val name = match.groupValues[1]
            val module = "org.jetbrains.kotlin:kotlin-$name"
            return if (kotlinVersion != null) {
                Fact.Detected("$module:$kotlinVersion", source)
            } else {
                Fact.Unknown("version for kotlin(\"$name\") comes from the Kotlin plugin and was not determined")
            }
        }

        LITERAL_DEPENDENCY_REGEX.matchEntire(trimmed)?.let { match ->
            val coordinate = match.groupValues[1]
            return if (coordinate.contains('$')) {
                Fact.Unknown("dynamic dependency notation: $coordinate")
            } else {
                Fact.Detected(coordinate, source)
            }
        }

        if (trimmed.startsWith("libs.versions.")) {
            return Fact.Unknown("dynamic version reference: $trimmed")
        }
        if (trimmed.startsWith("libs.bundles.")) {
            return Fact.Unknown("Version Catalog bundle is not expanded by static inspection: $trimmed")
        }
        CATALOG_ALIAS_REGEX.matchEntire(trimmed)?.let { match ->
            val accessor = match.groupValues[1]
            if (catalog == null) {
                return Fact.Unknown("Version Catalog is not present for alias: $trimmed")
            }
            val entry = catalog.libraries.firstOrNull { it.normalizedAlias == accessor }
                ?: return Fact.Unknown("Version Catalog alias not found: $trimmed")
            val module = entry.coordinate
                ?: return Fact.Unknown("Version Catalog entry has no module: $trimmed")
            val resolved = if (entry.version != null) "$module:${entry.version}" else module
            return Fact.Detected(resolved, source)
        }

        return Fact.Unknown("non-literal dependency notation: $trimmed")
    }

    @Suppress("LongParameterList")
    private fun buildDiagnostics(
        root: Path,
        settingsFile: Path?,
        buildFiles: Map<String, Path>,
        androidProject: Fact<Boolean>,
        gradleWrapperVersion: Fact<String>,
        agpVersion: Fact<String>,
        kotlinPluginVersion: Fact<String>,
        allDeclarations: List<DeclaredPlugin>,
        moduleNames: List<String>,
        moduleDirectories: Map<String, Path?>,
        moduleBuildFiles: Map<String, Path?>,
        modules: List<ModuleSnapshot>,
        catalogPresent: Boolean,
        catalogText: String?,
    ): List<Diagnostic> {
        val diagnostics = mutableListOf<Diagnostic>()
        val settingsRelative = settingsFile?.let { relativePath(root, it) } ?: "settings.gradle.kts"

        if (settingsFile == null && buildFiles.isEmpty()) {
            diagnostics.add(
                Diagnostic(
                    severity = DiagnosticSeverity.WARNING,
                    code = "no-gradle-project",
                    message = "No Gradle settings or build files were found; the target does not look like a Gradle project.",
                    source = FactSource(settingsRelative, "Not found"),
                    remediation = "Run inspect against a Gradle project root containing settings.gradle.kts or build.gradle.kts.",
                ),
            )
        } else {
            if (settingsFile == null) {
                diagnostics.add(
                    Diagnostic(
                        severity = DiagnosticSeverity.WARNING,
                        code = "missing-settings-file",
                        message = "No settings.gradle.kts or settings.gradle was found at the project root.",
                        source = FactSource(settingsRelative, "Not found"),
                        remediation = "Add a Gradle settings file, or inspect the project root that contains it.",
                    ),
                )
            }
            if (gradleWrapperVersion is Fact.Unknown) {
                diagnostics.add(
                    Diagnostic(
                        severity = DiagnosticSeverity.WARNING,
                        code = "missing-gradle-wrapper",
                        message = "Gradle wrapper version could not be determined: ${gradleWrapperVersion.reason}",
                        source = FactSource("gradle/wrapper/gradle-wrapper.properties", "Not found or unparseable"),
                        remediation = "Add or regenerate the Gradle wrapper (gradle/wrapper/gradle-wrapper.properties).",
                    ),
                )
            }
            if (catalogPresent && catalogText == null) {
                diagnostics.add(
                    Diagnostic(
                        severity = DiagnosticSeverity.WARNING,
                        code = "unreadable-version-catalog",
                        message = "Version catalog file could not be read: $CATALOG_RELATIVE_PATH.",
                        source = FactSource(CATALOG_RELATIVE_PATH),
                        remediation = "Ensure the Version Catalog file exists and is readable.",
                    ),
                )
            }

            moduleNames.forEach { moduleName ->
                val directory = moduleDirectories[moduleName]
                val buildFile = moduleBuildFiles[moduleName]
                when {
                    directory == null -> diagnostics.add(
                        Diagnostic(
                            severity = DiagnosticSeverity.ERROR,
                            code = "module-outside-root",
                            message = "Module $moduleName resolves outside the project root and was not inspected.",
                            source = FactSource(settingsRelative, "include($moduleName)"),
                            remediation = "Check include(...) entries in the settings file.",
                        ),
                    )
                    !Files.isDirectory(directory) -> diagnostics.add(
                        Diagnostic(
                            severity = DiagnosticSeverity.WARNING,
                            code = "missing-module-directory",
                            message = "Included module $moduleName directory was not found: ${relativeOrSelf(root, directory)}.",
                            source = FactSource(settingsRelative, "include($moduleName)"),
                            remediation = "Create the module directory or remove the include(...) entry.",
                        ),
                    )
                    buildFile == null -> diagnostics.add(
                        Diagnostic(
                            severity = DiagnosticSeverity.WARNING,
                            code = "missing-module-build-script",
                            message = "No build script was found for module $moduleName in ${relativeOrSelf(root, directory)}.",
                            source = FactSource("${relativeOrSelf(root, directory)}/build.gradle.kts", "Not found"),
                            remediation = "Add build.gradle.kts to the module directory or remove the include(...) entry.",
                        ),
                    )
                }
            }

            val androidDetected = androidProject is Fact.Detected && androidProject.value
            if (androidDetected) {
                modules.forEach { module ->
                    if (module.manifest is Fact.Unknown && module.directory.isNotEmpty()) {
                        val manifestPath = if (module.directory == ".") {
                            "src/main/AndroidManifest.xml"
                        } else {
                            "${module.directory}/src/main/AndroidManifest.xml"
                        }
                        diagnostics.add(
                            Diagnostic(
                                severity = DiagnosticSeverity.WARNING,
                                code = "missing-android-manifest",
                                message = "No AndroidManifest.xml was found for module ${module.name} at $manifestPath.",
                                source = FactSource(manifestPath, "Not found"),
                                remediation = "Add $manifestPath if this module is an Android module.",
                            ),
                        )
                    }
                    addConflictingConfigurationDiagnostics(module, diagnostics)
                }
            }

            addPluginVersionDiagnostics(allDeclarations, ANDROID_PLUGIN_IDS, "Android Gradle Plugin", diagnostics)
            addPluginVersionDiagnostics(allDeclarations, KOTLIN_PLATFORM_PLUGIN_IDS, "Kotlin", diagnostics)
        }

        return diagnostics.sortedWith(DIAGNOSTIC_ORDER)
    }

    private fun addPluginVersionDiagnostics(
        declarations: List<DeclaredPlugin>,
        matchingIds: Set<String>,
        label: String,
        diagnostics: MutableList<Diagnostic>,
    ) {
        val relevant = declarations.filter { it.id in matchingIds }
        if (relevant.isEmpty()) {
            return
        }
        val versions = relevant.mapNotNull { it.version?.takeIf { version -> version.isNotBlank() } }.distinct()
        when {
            versions.size > 1 -> diagnostics.add(
                Diagnostic(
                    severity = DiagnosticSeverity.ERROR,
                    code = "plugin-version-conflict",
                    message = "Conflicting $label versions declared: ${versions.sorted().joinToString()} " +
                        "(${relevant.map { it.id }.distinct().joinToString()}).",
                    source = FactSource(relevant.first().sourcePath),
                    remediation = "Declare a single $label version in the root plugins block or Version Catalog.",
                ),
            )
            versions.isEmpty() -> diagnostics.add(
                Diagnostic(
                    severity = DiagnosticSeverity.WARNING,
                    code = "plugin-version-missing",
                    message = "$label plugin (${relevant.map { it.id }.distinct().joinToString()}) " +
                        "is declared without an explicit version.",
                    source = FactSource(relevant.first().sourcePath),
                    remediation = "Declare the $label version in the plugins block or through a Version Catalog alias.",
                ),
            )
        }
    }

    private fun addConflictingConfigurationDiagnostics(
        module: ModuleSnapshot,
        diagnostics: MutableList<Diagnostic>,
    ) {
        val facts = listOf(
            "applicationId" to module.applicationId,
            "namespace" to module.namespace,
            "compileSdk" to module.androidSdk.compileSdk,
            "minSdk" to module.androidSdk.minSdk,
            "targetSdk" to module.androidSdk.targetSdk,
        )
        facts.forEach { (name, fact) ->
            if (fact is Fact.Unknown && fact.reason.startsWith("Conflicting")) {
                val sourcePath = (module.buildScript as? Fact.Detected)?.value ?: module.directory
                diagnostics.add(
                    Diagnostic(
                        severity = DiagnosticSeverity.WARNING,
                        code = "conflicting-module-configuration",
                        message = "Module ${module.name}: ${fact.reason}",
                        source = FactSource(sourcePath),
                        remediation = "Keep a single consistent $name declaration per module.",
                    ),
                )
            }
        }
    }

    private fun detectGradleWrapperVersion(root: Path): Fact<String> {
        val relative = "gradle/wrapper/gradle-wrapper.properties"
        val file = root.resolve(relative)
        if (!Files.isRegularFile(file)) {
            return Fact.Unknown("$relative not found")
        }
        val text = readTextOrNull(file) ?: return Fact.Unknown("Could not read $relative")
        val urlLine = text.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("distributionUrl") }
            ?: return Fact.Unknown("distributionUrl is not declared in $relative")
        val url = urlLine.substringAfter('=', "").trim().replace("\\:", ":")
        val match = GRADLE_DISTRIBUTION_REGEX.find(url)
            ?: return Fact.Unknown("Could not determine Gradle version from distributionUrl: $url")
        return Fact.Detected(match.groupValues[1], FactSource(relative, "distributionUrl"), Confidence.HIGH)
    }

    private fun detectPluginVersion(
        declarations: List<DeclaredPlugin>,
        matchingIds: Set<String>,
        label: String,
        fallbackIdPrefix: String? = null,
    ): Fact<String> {
        var relevant = declarations.filter { it.id in matchingIds }
        if (relevant.isEmpty() && fallbackIdPrefix != null) {
            relevant = declarations.filter { it.id.startsWith(fallbackIdPrefix) }
        }
        if (relevant.isEmpty()) {
            return Fact.Unknown("No $label plugin declaration found")
        }
        val versions = relevant.mapNotNull { it.version?.takeIf { version -> version.isNotBlank() } }.distinct()
        return when {
            versions.size == 1 -> {
                val source = relevant.first { !it.version.isNullOrBlank() }
                Fact.Detected(
                    value = versions.single(),
                    source = FactSource(source.sourcePath, "Plugin id: ${source.id}"),
                    confidence = Confidence.HIGH,
                )
            }
            versions.size > 1 ->
                Fact.Unknown("Conflicting $label versions declared: ${versions.sorted().joinToString()}")
            else ->
                Fact.Unknown(
                    "$label plugin is declared without an explicit version: " +
                        relevant.map { it.id }.distinct().joinToString(),
                )
        }
    }

    private fun detectLanguages(moduleDirectory: Path?, root: Path): LanguageFacts {
        if (moduleDirectory == null || !Files.isDirectory(moduleDirectory)) {
            return LanguageFacts(
                kotlin = Fact.Unknown("Module directory not found"),
                java = Fact.Unknown("Module directory not found"),
            )
        }
        return LanguageFacts(
            kotlin = detectSourceLanguage(moduleDirectory, root, listOf("kotlin", "java"), ".kt"),
            java = detectSourceLanguage(moduleDirectory, root, listOf("java", "kotlin"), ".java"),
        )
    }

    private fun detectSourceLanguage(
        moduleDirectory: Path,
        root: Path,
        sourceDirectoryNames: List<String>,
        extension: String,
    ): Fact<Boolean> {
        // Android Studio commonly stores Kotlin files under src/main/java, so both standard
        // source roots are scanned for each supported language.
        val sourceDirectories = sourceDirectoryNames.map { name ->
            moduleDirectory.resolve("src").resolve("main").resolve(name)
        }
        val existingDirectories = sourceDirectories.filter { Files.isDirectory(it) }
        if (existingDirectories.isEmpty()) {
            val relative = relativePath(root, sourceDirectories.first())
            return Fact.Detected(false, FactSource(relative, "Source directory not found"), Confidence.MEDIUM)
        }
        for (sourceDirectory in existingDirectories) {
            val relative = relativePath(root, sourceDirectory)
            // Only presence matters for language detection; short-circuit on the first match so
            // large source trees are not fully walked.
            val found = try {
                Files.walk(sourceDirectory).use { stream ->
                    stream.anyMatch { path ->
                        Files.isRegularFile(path) && path.fileName.toString().endsWith(extension)
                    }
                }
            } catch (_: IOException) {
                return Fact.Unknown("Could not scan $relative")
            }
            if (found) {
                return Fact.Detected(true, FactSource(relative, "Matching source file(s) found"), Confidence.HIGH)
            }
        }
        val relative = relativePath(root, existingDirectories.first())
        return Fact.Detected(false, FactSource(relative, "No matching source files"), Confidence.MEDIUM)
    }

    private fun detectUi(
        strippedBuildText: String?,
        buildRelative: String?,
        moduleDirectory: Path?,
        root: Path,
        catalog: ParsedCatalog?,
        modulePluginIds: List<String>,
    ): UiFacts {
        val compose = detectCompose(strippedBuildText, buildRelative, moduleDirectory, catalog, modulePluginIds)
        val xmlLayoutCount = detectXmlLayouts(moduleDirectory, root)
        return UiFacts(compose, xmlLayoutCount)
    }

    private fun detectCompose(
        strippedBuildText: String?,
        buildRelative: String?,
        moduleDirectory: Path?,
        catalog: ParsedCatalog?,
        modulePluginIds: List<String>,
    ): Fact<Boolean> {
        if (moduleDirectory == null || !Files.isDirectory(moduleDirectory)) {
            return Fact.Unknown("Module directory not found")
        }
        if (strippedBuildText == null || buildRelative == null) {
            return Fact.Unknown("No build script could be read")
        }
        val signals = mutableListOf<String>()
        if (COMPOSE_BUILD_FEATURE_REGEX.containsMatchIn(strippedBuildText)) {
            signals.add("buildFeatures.compose = true")
        }
        if (strippedBuildText.contains("androidx.compose")) {
            signals.add("androidx.compose dependency")
        }
        if (strippedBuildText.contains("org.jetbrains.kotlin.plugin.compose") ||
            modulePluginIds.contains("org.jetbrains.kotlin.plugin.compose")
        ) {
            signals.add("Compose compiler plugin")
        }
        catalog?.libraries?.forEach { entry ->
            val looksCompose = entry.coordinate?.contains("compose", ignoreCase = true) == true ||
                entry.alias.contains("compose", ignoreCase = true)
            if (looksCompose && referencesCatalogAlias(strippedBuildText, entry)) {
                signals.add("catalog alias ${entry.alias}")
            }
        }
        catalog?.plugins?.forEach { entry ->
            val looksCompose = entry.coordinate?.contains("compose", ignoreCase = true) == true ||
                entry.alias.contains("compose", ignoreCase = true)
            if (looksCompose && referencesCatalogAlias(strippedBuildText, entry)) {
                signals.add("catalog plugin ${entry.alias}")
            }
        }
        return if (signals.isNotEmpty()) {
            Fact.Detected(true, FactSource(buildRelative, signals.distinct().joinToString("; ")), Confidence.HIGH)
        } else {
            Fact.Detected(
                false,
                FactSource(buildRelative, "No Compose signals in build script or version catalog usage"),
                Confidence.MEDIUM,
            )
        }
    }

    private fun referencesCatalogAlias(strippedBuildText: String, entry: ParsedCatalogEntry): Boolean {
        val accessor = "libs.${entry.normalizedAlias}"
        return Regex("""\b${Regex.escape(accessor)}\b""").containsMatchIn(strippedBuildText)
    }

    private fun detectXmlLayouts(moduleDirectory: Path?, root: Path): Fact<Int> {
        if (moduleDirectory == null || !Files.isDirectory(moduleDirectory)) {
            return Fact.Unknown("Module directory not found")
        }
        val resDirectory = moduleDirectory.resolve("src").resolve("main").resolve("res")
        val relative = relativePath(root, resDirectory)
        if (!Files.isDirectory(resDirectory)) {
            return Fact.Detected(0, FactSource(relative, "res directory not found"), Confidence.MEDIUM)
        }
        val count = try {
            Files.walk(resDirectory).use { stream ->
                stream.filter { path ->
                    Files.isRegularFile(path) &&
                        path.fileName.toString().endsWith(".xml") &&
                        path.parent?.fileName?.toString()?.startsWith("layout") == true
                }.count()
            }
        } catch (_: IOException) {
            return Fact.Unknown("Could not scan $relative")
        }
        return Fact.Detected(count.toInt(), FactSource(relative, "$count XML layout file(s)"), Confidence.HIGH)
    }

    private fun detectManifest(moduleDirectory: Path?, root: Path): Fact<String> {
        if (moduleDirectory == null || !Files.isDirectory(moduleDirectory)) {
            return Fact.Unknown("Module directory not found")
        }
        val manifest = moduleDirectory.resolve("src").resolve("main").resolve("AndroidManifest.xml")
        val relative = relativePath(root, manifest)
        return if (Files.isRegularFile(manifest)) {
            Fact.Detected(relative, FactSource(relative), Confidence.HIGH)
        } else {
            Fact.Unknown("No AndroidManifest.xml found at $relative")
        }
    }

    private fun detectAndroidSdk(strippedBuildText: String?, buildRelative: String?): AndroidSdkFacts =
        AndroidSdkFacts(
            compileSdk = extractIntFact(strippedBuildText, buildRelative, "compileSdk", COMPILE_SDK_REGEX),
            minSdk = extractIntFact(strippedBuildText, buildRelative, "minSdk", MIN_SDK_REGEX),
            targetSdk = extractIntFact(strippedBuildText, buildRelative, "targetSdk", TARGET_SDK_REGEX),
        )

    private fun detectJdkVersion(strippedBuildText: String?, buildRelative: String?): Fact<Int> {
        if (strippedBuildText == null || buildRelative == null) {
            return Fact.Unknown("No build script could be read")
        }
        val values = mutableListOf<Int>()
        listOf(
            Regex("""\btargetCompatibility\s*=\s*JavaVersion\.VERSION_(\d+)"""),
            Regex("""\bsourceCompatibility\s*=\s*JavaVersion\.VERSION_(\d+)"""),
            Regex("""\bjvmTarget\s*(?:=\s*)?(?:["']|JvmTarget\.JVM_)(\d+)"""),
            Regex("""\bjvmToolchain\s*\(\s*(\d+)\s*\)"""),
        ).forEach { pattern ->
            pattern.findAll(strippedBuildText).forEach { match ->
                match.groupValues[1].toIntOrNull()?.let { values.add(it) }
            }
        }
        val distinct = values.distinct()
        return when {
            distinct.isEmpty() ->
                Fact.Unknown("No Java/JDK target version is declared in $buildRelative")
            distinct.size > 1 ->
                Fact.Unknown("Conflicting Java/JDK target declarations in $buildRelative: ${distinct.sorted().joinToString()}")
            else ->
                Fact.Detected(distinct.single(), FactSource(buildRelative, "Java/JDK target"), Confidence.HIGH)
        }
    }

    private fun extractStringFact(
        strippedBuildText: String?,
        buildRelative: String?,
        name: String,
        pattern: Regex,
    ): Fact<String> {
        if (strippedBuildText == null || buildRelative == null) {
            return Fact.Unknown("No build script could be read")
        }
        val values = pattern.findAll(strippedBuildText)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        return when {
            values.isEmpty() -> Fact.Unknown("$name is not declared as a literal in $buildRelative")
            values.size > 1 -> Fact.Unknown("Conflicting $name declarations in $buildRelative: ${values.sorted().joinToString()}")
            values.single().contains('$') -> Fact.Unknown("$name is not a literal value: ${values.single()}")
            else -> Fact.Detected(values.single(), FactSource(buildRelative), Confidence.HIGH)
        }
    }

    private fun extractIntFact(
        strippedBuildText: String?,
        buildRelative: String?,
        name: String,
        pattern: Regex,
    ): Fact<Int> {
        if (strippedBuildText == null || buildRelative == null) {
            return Fact.Unknown("No build script could be read")
        }
        val values = pattern.findAll(strippedBuildText)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .distinct()
            .toList()
        return when {
            values.isEmpty() -> Fact.Unknown("$name is not declared as a literal in $buildRelative")
            values.size > 1 -> Fact.Unknown("Conflicting $name declarations in $buildRelative: ${values.sorted().joinToString()}")
            else -> Fact.Detected(values.single(), FactSource(buildRelative), Confidence.HIGH)
        }
    }

    private fun resolveModuleDirectory(root: Path, moduleName: String): Path? {
        val segments = moduleName.removePrefix(":").split(":").filter { it.isNotEmpty() }
        var current: Path = root
        for (segment in segments) {
            if (segment == ".." || segment.contains('/') || segment.contains('\\')) {
                return null
            }
            current = current.resolve(segment)
        }
        val normalized = current.normalize()
        return if (normalized.startsWith(root)) normalized else null
    }

    private fun findBuildFile(directory: Path): Path? {
        if (!Files.isDirectory(directory)) {
            return null
        }
        return firstExistingFile(directory, "build.gradle.kts", "build.gradle")
    }

    private fun firstExistingFile(root: Path, vararg names: String): Path? =
        names.map { root.resolve(it) }.firstOrNull { Files.isRegularFile(it) }

    private fun readTextOrNull(path: Path): String? =
        try {
            Files.readString(path)
        } catch (_: IOException) {
            null
        }

    private fun relativePath(root: Path, path: Path): String {
        val relative = try {
            root.relativize(path.toAbsolutePath().normalize()).toString()
        } catch (_: IllegalArgumentException) {
            path.toString()
        }
        return relative.replace('\\', '/')
    }

    private fun relativeOrSelf(root: Path, path: Path): String =
        relativePath(root, path).ifEmpty { "." }

    private companion object {
        const val CATALOG_RELATIVE_PATH = "gradle/libs.versions.toml"

        val DIAGNOSTIC_ORDER = compareBy<Diagnostic> { it.severity.ordinal }
            .thenBy { it.code }
            .thenBy { it.source.path }
            .thenBy { it.message }

        val ANDROID_PLUGIN_IDS = setOf(
            "com.android.application",
            "com.android.library",
            "com.android.dynamic-feature",
            "com.android.test",
        )

        val KOTLIN_PLATFORM_PLUGIN_IDS = setOf(
            "org.jetbrains.kotlin.jvm",
            "org.jetbrains.kotlin.android",
            "org.jetbrains.kotlin.multiplatform",
            "org.jetbrains.kotlin.js",
            "org.jetbrains.kotlin.native",
            "org.jetbrains.kotlin.wasm",
        )

        val GRADLE_DISTRIBUTION_REGEX = Regex("""gradle-([0-9][A-Za-z0-9.+-]*)-(?:bin|all)\.zip""")
        val APPLICATION_ID_REGEX = Regex("""\bapplicationId\s*=?\s*["']([^"']+)["']""")
        val NAMESPACE_REGEX = Regex("""\bnamespace\s*=?\s*["']([^"']+)["']""")
        val COMPILE_SDK_REGEX = Regex("""\bcompileSdk(?:Version)?\s*(?:=\s*)?\(?\s*(\d+)""")
        val MIN_SDK_REGEX = Regex("""\bminSdk(?:Version)?\s*(?:=\s*)?\(?\s*(\d+)""")
        val TARGET_SDK_REGEX = Regex("""\btargetSdk(?:Version)?\s*(?:=\s*)?\(?\s*(\d+)""")
        val COMPOSE_BUILD_FEATURE_REGEX = Regex("""(?i)\bcompose\s*=\s*true\b""")
        val PLATFORM_WRAPPER_REGEX = Regex("""^(?:enforcedPlatform|platform)\s*\((.*)\)$""", RegexOption.DOT_MATCHES_ALL)
        val PROJECT_DEPENDENCY_REGEX = Regex("""^project\s*\(\s*["']([^"']+)["']\s*\)$""")
        val KOTLIN_SHORTHAND_REGEX = Regex("""^kotlin\s*\(\s*["']([^"']+)["']\s*\)$""")
        val LITERAL_DEPENDENCY_REGEX = Regex("""^["']([^"']+)["']$""")
        val CATALOG_ALIAS_REGEX = Regex("""^libs\.([A-Za-z0-9_.]+)$""")
        val PROJECT_NAME_REGEX = Regex("""\brootProject\.name\s*=\s*["']([^"']+)["']""")
    }
}
