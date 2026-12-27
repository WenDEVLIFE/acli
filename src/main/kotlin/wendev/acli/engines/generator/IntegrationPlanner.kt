package wendev.acli.engines.generator

import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.InvalidGenerationInputException
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.project.GradleFileParser
import wendev.acli.engines.project.ParsedCatalog
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Android library integrations supported by `acli generate integration`. */
enum class Integration(val id: String, val displayName: String) {
    ROOM("room", "Room"),
    DATASTORE("datastore", "DataStore"),
    RETROFIT("retrofit", "Retrofit"),
    KTOR("ktor", "Ktor"),
    HILT("hilt", "Hilt"),
    KOIN("koin", "Koin");

    companion object {
        val supportedIds: String = values().joinToString(", ") { it.id }

        fun parse(raw: String): Integration {
            val normalized = raw.trim().lowercase()
            return values().firstOrNull { it.id == normalized }
                ?: throw InvalidGenerationInputException(
                    "Unsupported integration '$raw'. Supported integrations: $supportedIds.",
                )
        }
    }
}

internal data class CatalogLibrary(val alias: String, val module: String, val version: String? = null) {
    val accessor: String get() = alias.replace('-', '.')

    fun tomlLine(): String =
        if (version == null) {
            "$alias = { module = \"$module\" }"
        } else {
            "$alias = { module = \"$module\", version = \"$version\" }"
        }
}

internal data class CatalogPlugin(val alias: String, val id: String, val version: String) {
    fun tomlLine(): String = "$alias = { id = \"$id\", version = \"$version\" }"
}

internal data class IntegrationSourceTemplate(
    val relativePathInPackage: String,
    val className: String,
    val content: (String) -> String,
)

internal data class IntegrationSpec(
    val libraries: List<CatalogLibrary>,
    val plugins: List<CatalogPlugin>,
    val dependencyExpressions: List<String>,
    val source: IntegrationSourceTemplate? = null,
    val applicationClass: String? = null,
)

/**
 * Plans deterministic, conflict-checked Version Catalog, module build, source, and manifest
 * changes for supported Android library integrations.
 *
 * Projects must use a Version Catalog (`gradle/libs.versions.toml`) and a Kotlin DSL app module
 * build file. Entries that are already present are reused when they match the expected
 * coordinate/id (for example a shared KSP plugin); conflicting or duplicate integration entries
 * are refused before anything is written.
 */
class IntegrationPlanner {

    fun plan(
        root: Path,
        modulePrefix: String,
        packageName: String,
        ui: UiToolkit?,
        integration: Integration,
        fileOverrides: Map<String, String> = emptyMap(),
        reusableAliases: Set<String> = emptySet(),
    ): List<GenerationOperation> {
        val spec = specFor(integration, ui)
        val prefix = normalizeModulePrefix(modulePrefix)
        val catalogRelative = "gradle/libs.versions.toml"
        val buildRelative = "${prefix}build.gradle.kts"
        val catalogText = readProjectText(root, catalogRelative, fileOverrides)
        val buildText = readProjectText(root, buildRelative, fileOverrides)
        val catalog = GradleFileParser.parseCatalog(catalogText)

        val libraryPlan = planCatalogLibraries(integration, spec.libraries, catalog, catalogText, reusableAliases)
        val pluginPlan = planPlugins(spec.plugins, catalog, buildText)
        val dependencyLines = planDependencies(
            integration,
            spec.dependencyExpressions,
            buildText,
            buildRelative,
            libraryPlan.reusableAccessors,
        )

        val operations = mutableListOf<GenerationOperation>()

        if (libraryPlan.newLibraries.isNotEmpty()) {
            operations.add(
                GenerationOperation.InsertAfter(
                    relativePath = catalogRelative,
                    anchor = "[libraries]",
                    text = "\n" + libraryPlan.newLibraries.joinToString("\n") { it.tomlLine() },
                    description = "Add ${integration.displayName} libraries to Version Catalog",
                ),
            )
        }
        if (pluginPlan.catalogEntries.isNotEmpty()) {
            operations.add(
                GenerationOperation.InsertAfter(
                    relativePath = catalogRelative,
                    anchor = "[plugins]",
                    text = "\n" + pluginPlan.catalogEntries.joinToString("\n") { it.tomlLine() },
                    description = "Add ${pluginPlan.catalogEntries.joinToString(", ") { it.alias }} plugin to Version Catalog",
                ),
            )
        }
        if (pluginPlan.pluginsToApply.isNotEmpty()) {
            val anchor = findPluginAnchor(buildText, buildRelative)
            operations.add(
                GenerationOperation.InsertAfter(
                    relativePath = buildRelative,
                    anchor = anchor,
                    text = "\n" + pluginPlan.pluginsToApply.joinToString("\n") { "    alias(libs.plugins.${it.alias})" },
                    description = "Apply ${pluginPlan.pluginsToApply.joinToString(", ") { it.alias }} plugin(s)",
                ),
            )
        }
        if (dependencyLines.isNotEmpty()) {
            val anchor = findDependenciesAnchor(buildText, buildRelative)
            operations.add(
                GenerationOperation.InsertAfter(
                    relativePath = buildRelative,
                    anchor = anchor,
                    text = "\n" + dependencyLines.joinToString("\n") { "    $it" },
                    description = "Add ${integration.displayName} dependencies",
                ),
            )
        }
        spec.source?.let { source ->
            val packagePath = packageName.replace('.', '/')
            operations.add(
                GenerationOperation.CreateFile(
                    relativePath = "${prefix}src/main/kotlin/$packagePath/${source.relativePathInPackage}",
                    content = source.content(packageName),
                    description = "Add ${integration.displayName} ${source.className}",
                ),
            )
        }
        spec.applicationClass?.let { className ->
            val manifestRelative = "${prefix}src/main/AndroidManifest.xml"
            val manifestText = readProjectText(root, manifestRelative, fileOverrides)
            if (APPLICATION_NAME_REGEX.containsMatchIn(manifestText)) {
                throw GenerationConflictException(
                    "AndroidManifest.xml already declares an application class; cannot register $className safely.",
                )
            }
            if (countOccurrences(manifestText, "<application") != 1) {
                throw GenerationConflictException(
                    "AndroidManifest.xml must contain exactly one <application> element to register $className.",
                )
            }
            operations.add(
                GenerationOperation.ReplaceText(
                    relativePath = manifestRelative,
                    anchor = "<application",
                    replacement = "<application\n        android:name=\"$packageName.$className\"",
                    description = "Register $className in AndroidManifest.xml",
                ),
            )
        }

        return operations
    }

    internal fun specFor(integration: Integration, ui: UiToolkit?): IntegrationSpec = when (integration) {
        Integration.ROOM -> IntegrationSpec(
            libraries = listOf(
                CatalogLibrary("room-runtime", "androidx.room:room-runtime", "2.8.5"),
                CatalogLibrary("room-ktx", "androidx.room:room-ktx", "2.8.5"),
                CatalogLibrary("room-compiler", "androidx.room:room-compiler", "2.8.5"),
            ),
            plugins = listOf(KSP_PLUGIN),
            dependencyExpressions = listOf(
                "implementation(libs.room.runtime)",
                "implementation(libs.room.ktx)",
                "ksp(libs.room.compiler)",
            ),
            source = IntegrationSourceTemplate(
                relativePathInPackage = "data/local/AppDatabase.kt",
                className = "AppDatabase",
                content = IntegrationSources::roomDatabase,
            ),
        )

        Integration.DATASTORE -> IntegrationSpec(
            libraries = listOf(
                CatalogLibrary("androidx-datastore-preferences", "androidx.datastore:datastore-preferences", "1.3.0"),
            ),
            plugins = emptyList(),
            dependencyExpressions = listOf(
                "implementation(libs.androidx.datastore.preferences)",
            ),
            source = IntegrationSourceTemplate(
                relativePathInPackage = "data/local/UserPreferences.kt",
                className = "UserPreferences",
                content = IntegrationSources::dataStorePreferences,
            ),
        )

        Integration.RETROFIT -> IntegrationSpec(
            libraries = listOf(
                CatalogLibrary("retrofit", "com.squareup.retrofit2:retrofit", "3.0.0"),
                CatalogLibrary("retrofit-converter-gson", "com.squareup.retrofit2:converter-gson", "3.0.0"),
            ),
            plugins = emptyList(),
            dependencyExpressions = listOf(
                "implementation(libs.retrofit)",
                "implementation(libs.retrofit.converter.gson)",
            ),
            source = IntegrationSourceTemplate(
                relativePathInPackage = "data/remote/ApiClient.kt",
                className = "ApiClient",
                content = IntegrationSources::retrofitClient,
            ),
        )

        // Ktor 3.6.x pulls OkHttp 5.5.x, which requires compileSdk 37; 3.5.4 stays compatible with 36.
        Integration.KTOR -> IntegrationSpec(
            libraries = listOf(
                CatalogLibrary("ktor-client-core", "io.ktor:ktor-client-core", "3.5.4"),
                CatalogLibrary("ktor-client-okhttp", "io.ktor:ktor-client-okhttp", "3.5.4"),
                CatalogLibrary("ktor-client-content-negotiation", "io.ktor:ktor-client-content-negotiation", "3.5.4"),
                CatalogLibrary("ktor-serialization-kotlinx-json", "io.ktor:ktor-serialization-kotlinx-json", "3.5.4"),
            ),
            plugins = emptyList(),
            dependencyExpressions = listOf(
                "implementation(libs.ktor.client.core)",
                "implementation(libs.ktor.client.okhttp)",
                "implementation(libs.ktor.client.content.negotiation)",
                "implementation(libs.ktor.serialization.kotlinx.json)",
            ),
            source = IntegrationSourceTemplate(
                relativePathInPackage = "data/remote/HttpClientFactory.kt",
                className = "HttpClientFactory",
                content = IntegrationSources::ktorClient,
            ),
        )

        Integration.HILT -> IntegrationSpec(
            libraries = listOf(
                CatalogLibrary("hilt-android", "com.google.dagger:hilt-android", "2.61"),
                CatalogLibrary("hilt-compiler", "com.google.dagger:hilt-compiler", "2.61"),
            ),
            plugins = listOf(
                KSP_PLUGIN,
                CatalogPlugin("hilt", "com.google.dagger.hilt.android", "2.61"),
            ),
            dependencyExpressions = listOf(
                "implementation(libs.hilt.android)",
                "ksp(libs.hilt.compiler)",
            ),
            source = IntegrationSourceTemplate(
                relativePathInPackage = "AppApplication.kt",
                className = "AppApplication",
                content = IntegrationSources::hiltApplication,
            ),
            applicationClass = "AppApplication",
        )

        Integration.KOIN -> {
            val libraries = buildList {
                add(CatalogLibrary("koin-android", "io.insert-koin:koin-android", "4.2.2"))
                if (ui == UiToolkit.COMPOSE) {
                    add(CatalogLibrary("koin-androidx-compose", "io.insert-koin:koin-androidx-compose", "4.2.2"))
                }
            }
            val dependencies = buildList {
                add("implementation(libs.koin.android)")
                if (ui == UiToolkit.COMPOSE) {
                    add("implementation(libs.koin.androidx.compose)")
                }
            }
            IntegrationSpec(
                libraries = libraries,
                plugins = emptyList(),
                dependencyExpressions = dependencies,
                source = IntegrationSourceTemplate(
                    relativePathInPackage = "di/AppModule.kt",
                    className = "AppModule",
                    content = IntegrationSources::koinModule,
                ),
            )
        }
    }

    private fun planCatalogLibraries(
        integration: Integration,
        libraries: List<CatalogLibrary>,
        catalog: ParsedCatalog,
        catalogText: String,
        reusableAliases: Set<String>,
    ): LibraryPlan {
        val newEntries = mutableListOf<CatalogLibrary>()
        val reusableAccessors = mutableSetOf<String>()
        for (library in libraries) {
            val matches = catalog.libraries.filter { entry ->
                entry.normalizedAlias == library.accessor ||
                    (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
            }
            if (matches.size > 1) {
                throw GenerationConflictException(
                    "Version Catalog declares multiple entries matching '${library.module}'; " +
                        "cannot plan integration '${integration.id}' safely.",
                )
            }
            val existing = matches.firstOrNull()
            if (existing != null) {
                val exactPresent = catalogText.lines().any { it.removeSuffix("\r") == library.tomlLine() }
                if (library.alias in reusableAliases && exactPresent) {
                    reusableAccessors.add("libs.${library.accessor}")
                    continue
                }
                throw GenerationConflictException(
                    "Integration '${integration.id}' is already present or conflicts with the Version Catalog entry " +
                        "'${existing.alias}' (${existing.coordinate ?: "unknown"}).",
                )
            }
            newEntries.add(library)
        }
        return LibraryPlan(newEntries, reusableAccessors)
    }

    private fun planPlugins(
        plugins: List<CatalogPlugin>,
        catalog: ParsedCatalog,
        buildText: String,
    ): PluginPlan {
        val catalogEntries = mutableListOf<CatalogPlugin>()
        val pluginsToApply = mutableListOf<CatalogPlugin>()
        for (plugin in plugins) {
            if (Regex("""\bid\s*\(\s*["']${Regex.escape(plugin.id)}["']\s*\)""").containsMatchIn(buildText)) {
                continue
            }
            val existing = catalog.plugins.firstOrNull { it.normalizedAlias == plugin.alias }
            if (existing != null) {
                if (existing.coordinate != plugin.id) {
                    throw GenerationConflictException(
                        "Version Catalog plugin alias '${existing.alias}' already exists for " +
                            "'${existing.coordinate ?: "unknown"}'; cannot add '${plugin.id}'.",
                    )
                }
            } else {
                val sameId = catalog.plugins.firstOrNull { it.coordinate == plugin.id }
                if (sameId != null) {
                    throw GenerationConflictException(
                        "Version Catalog already declares plugin '${plugin.id}' as '${sameId.alias}'; " +
                            "cannot add alias '${plugin.alias}'.",
                    )
                }
                catalogEntries.add(plugin)
            }
            val accessor = "libs.plugins.${plugin.alias.replace('-', '.')}"
            val aliasApplied = Regex("""alias\s*\(\s*${Regex.escape(accessor)}\s*\)""").containsMatchIn(buildText)
            if (!aliasApplied) {
                pluginsToApply.add(plugin)
            }
        }
        return PluginPlan(catalogEntries, pluginsToApply)
    }

    private fun planDependencies(
        integration: Integration,
        expressions: List<String>,
        buildText: String,
        buildRelative: String,
        reusableAccessors: Set<String>,
    ): List<String> {
        val newLines = mutableListOf<String>()
        for (expression in expressions) {
            val accessor = LIBRARY_ACCESSOR_REGEX.find(expression)?.value
                ?: error("Dependency expression has no library accessor: $expression")
            if (accessor in reusableAccessors) {
                val expectedLine = "    $expression"
                if (buildText.lines().any { it.removeSuffix("\r") == expectedLine }) {
                    continue
                }
                throw GenerationConflictException(
                    "Integration '${integration.id}' shares $accessor in the Version Catalog but $buildRelative " +
                        "does not declare the expected '$expectedLine' line; resolve the modified build script manually.",
                )
            }
            val alreadyReferenced = Regex(
                """(?<![A-Za-z0-9_.])${Regex.escape(accessor)}(?![A-Za-z0-9_.])""",
            ).containsMatchIn(buildText)
            if (alreadyReferenced) {
                throw GenerationConflictException(
                    "Integration '${integration.id}' appears to be already present in $buildRelative " +
                        "($accessor is already referenced).",
                )
            }
            newLines.add(expression)
        }
        return newLines
    }

    private fun normalizeModulePrefix(modulePrefix: String): String {
        val trimmed = modulePrefix.replace('\\', '/').trim('/')
        return if (trimmed.isEmpty() || trimmed == ".") "" else "$trimmed/"
    }

    private fun findPluginAnchor(buildText: String, buildRelative: String): String {
        val prefixes = listOf(
            "alias(libs.plugins.android.application)",
            "id(\"com.android.application\")",
            "id('com.android.application')",
        )
        val line = buildText.lines().firstOrNull { rawLine ->
            val trimmed = rawLine.trim()
            prefixes.any { trimmed.startsWith(it) }
        } ?: throw GenerationConflictException(
            "Could not find the Android application plugin declaration in $buildRelative; " +
                "cannot apply integration plugins.",
        )
        if (countOccurrences(buildText, line) != 1) {
            throw GenerationConflictException(
                "Ambiguous Android application plugin declaration in $buildRelative; " +
                    "cannot apply integration plugins safely.",
            )
        }
        return line
    }

    private fun findDependenciesAnchor(buildText: String, buildRelative: String): String {
        val line = buildText.lines().firstOrNull { it.trim() == "dependencies {" }
            ?: throw GenerationConflictException("Could not find a dependencies block in $buildRelative.")
        if (countOccurrences(buildText, line) != 1) {
            throw GenerationConflictException("Ambiguous dependencies block in $buildRelative.")
        }
        return line
    }

    private fun readProjectText(
        root: Path,
        relative: String,
        fileOverrides: Map<String, String> = emptyMap(),
    ): String {
        if (fileOverrides.containsKey(relative)) {
            return fileOverrides.getValue(relative)
        }
        val target = root.resolve(relative).normalize()
        if (!target.startsWith(root)) {
            throw GenerationConflictException("Planned path escapes the project root: $relative")
        }
        if (!Files.isRegularFile(target)) {
            throw GenerationConflictException("File not found: $relative")
        }
        return try {
            Files.readString(target)
        } catch (error: IOException) {
            throw GenerationConflictException("Target file is not readable UTF-8 text: $relative (${error.message})")
        }
    }

    private fun countOccurrences(text: String, needle: String): Int {
        var count = 0
        var index = text.indexOf(needle)
        while (index >= 0) {
            count++
            index = text.indexOf(needle, index + needle.length)
        }
        return count
    }

    private data class PluginPlan(
        val catalogEntries: List<CatalogPlugin>,
        val pluginsToApply: List<CatalogPlugin>,
    )

    private data class LibraryPlan(
        val newLibraries: List<CatalogLibrary>,
        val reusableAccessors: Set<String>,
    )

    private companion object {
        val KSP_PLUGIN = CatalogPlugin("ksp", "com.google.devtools.ksp", "2.3.16")
        val APPLICATION_NAME_REGEX = Regex("""<application\b[^>]*\bandroid:name""")
        val LIBRARY_ACCESSOR_REGEX = Regex("""libs\.[A-Za-z0-9_.]+""")
    }
}
