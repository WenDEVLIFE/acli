package org.example.acli.engines.project

import org.example.acli.core.domain.AndroidSdkFacts
import org.example.acli.core.domain.CatalogLibrary
import org.example.acli.core.domain.CatalogPlugin
import org.example.acli.core.domain.CatalogSnapshot
import org.example.acli.core.domain.Confidence
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.FactSource
import org.example.acli.core.domain.LanguageFacts
import org.example.acli.core.domain.ModuleSnapshot
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.core.domain.UiFacts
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
class ProjectInspector {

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
                applicationId = extractStringFact(strippedText, buildRelative, "applicationId", APPLICATION_ID_REGEX),
                namespace = extractStringFact(strippedText, buildRelative, "namespace", NAMESPACE_REGEX),
                languages = detectLanguages(moduleDirectory, root),
                ui = detectUi(strippedText, buildRelative, moduleDirectory, root, catalog, modulePluginIds),
                androidSdk = detectAndroidSdk(strippedText, buildRelative),
                manifest = detectManifest(moduleDirectory, root),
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

        return ProjectSnapshot(
            androidProject = androidProject,
            modules = modules,
            gradleWrapperVersion = detectGradleWrapperVersion(root),
            agpVersion = detectPluginVersion(allDeclarations, ANDROID_PLUGIN_IDS, "Android Gradle Plugin"),
            kotlinPluginVersion = detectPluginVersion(allDeclarations, KOTLIN_PLATFORM_PLUGIN_IDS, "Kotlin"),
            versionCatalog = CatalogSnapshot(
                present = if (catalogPresent) {
                    Fact.Detected(true, FactSource(CATALOG_RELATIVE_PATH), Confidence.HIGH)
                } else {
                    Fact.Detected(false, FactSource(CATALOG_RELATIVE_PATH, "File not found"), Confidence.MEDIUM)
                },
                versions = catalog?.versions.orEmpty(),
                libraries = catalog?.libraries?.map { CatalogLibrary(it.alias, it.coordinate, it.version) }.orEmpty(),
                plugins = catalog?.plugins?.map { CatalogPlugin(it.alias, it.coordinate, it.version) }.orEmpty(),
            ),
        )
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
    ): Fact<String> {
        val relevant = declarations.filter { it.id in matchingIds }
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
            kotlin = detectSourceLanguage(moduleDirectory, root, "kotlin", ".kt"),
            java = detectSourceLanguage(moduleDirectory, root, "java", ".java"),
        )
    }

    private fun detectSourceLanguage(
        moduleDirectory: Path,
        root: Path,
        directoryName: String,
        extension: String,
    ): Fact<Boolean> {
        val sourceDirectory = moduleDirectory.resolve("src").resolve("main").resolve(directoryName)
        val relative = relativePath(root, sourceDirectory)
        if (!Files.isDirectory(sourceDirectory)) {
            return Fact.Detected(false, FactSource(relative, "Source directory not found"), Confidence.MEDIUM)
        }
        val count = try {
            Files.walk(sourceDirectory).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(extension) }.count()
            }
        } catch (_: IOException) {
            return Fact.Unknown("Could not scan $relative")
        }
        return if (count > 0) {
            Fact.Detected(true, FactSource(relative, "$count source file(s)"), Confidence.HIGH)
        } else {
            Fact.Detected(false, FactSource(relative, "No matching source files"), Confidence.MEDIUM)
        }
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
    }
}
