package wendev.acli.engines.generator

import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.project.GradleFileParser
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Plans deterministic add/change/remove operations for `acli setup` selections.
 *
 * Additions reuse [IntegrationPlanner] over an in-memory overlay of files so multiple selections
 * share KSP/plugin entries; removals only touch unmodified generated files/lines and refuse
 * hand-edited output.
 */
class StructureSetupPlanner(
    private val integrationPlanner: IntegrationPlanner = IntegrationPlanner(),
) {

    fun plan(
        root: Path,
        modulePrefix: String,
        packageName: String,
        ui: UiToolkit?,
        current: AcliStructureConfig,
        target: AcliStructureConfig,
    ): List<GenerationOperation> {
        val normalizedRoot = root.toAbsolutePath().normalize()
        val project = VirtualProject(normalizedRoot)
        val operations = mutableListOf<GenerationOperation>()
        val prefix = normalizeModulePrefix(modulePrefix)
        val targetPluginIds = targetPluginIds(target, ui)

        if (current.database != target.database) {
            integrationFor(current.database)?.let { removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, operations) }
            integrationFor(target.database)?.let { addIntegration(project, prefix, packageName, ui, it, operations) }
        }
        if (current.networking != target.networking) {
            integrationFor(current.networking)?.let { removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, operations) }
            integrationFor(target.networking)?.let { addIntegration(project, prefix, packageName, ui, it, operations) }
        }
        if (current.di != target.di) {
            integrationFor(current.di)?.let { removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, operations) }
            integrationFor(target.di)?.let { addIntegration(project, prefix, packageName, ui, it, operations) }
        }
        if (current.stateManagement != target.stateManagement) {
            if (current.stateManagement == StateManagementOption.VIEWMODEL) {
                removeViewModel(project, prefix, packageName, operations)
            }
            if (target.stateManagement == StateManagementOption.VIEWMODEL) {
                addViewModel(project, prefix, packageName, operations)
            }
        }
        return operations
    }

    private fun addIntegration(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        ui: UiToolkit?,
        integration: Integration,
        operations: MutableList<GenerationOperation>,
    ) {
        val planned = integrationPlanner.plan(
            root = project.root,
            modulePrefix = prefix,
            packageName = packageName,
            ui = ui,
            integration = integration,
            fileOverrides = project.overrides(),
        )
        for (operation in planned) {
            project.apply(operation)
            operations.add(operation)
        }
    }

    private fun removeIntegration(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        ui: UiToolkit?,
        integration: Integration,
        targetPluginIds: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val spec = integrationPlanner.specFor(integration, ui)
        val display = integration.displayName
        val packagePath = packageName.replace('.', '/')
        spec.source?.let { source ->
            val relative = "${prefix}src/main/kotlin/$packagePath/${source.relativePathInPackage}"
            val actual = project.read(relative)
            if (actual != null) {
                val expected = source.content(packageName)
                if (actual != expected) {
                    throw GenerationConflictException(
                        "Generated file was modified; cannot safely remove $relative. Resolve manually and rerun setup.",
                    )
                }
                applyAndAdd(
                    project,
                    GenerationOperation.DeleteFile(relative, "Remove $display ${source.className}"),
                    operations,
                )
            }
        }
        spec.applicationClass?.let { className ->
            val manifestRelative = "${prefix}src/main/AndroidManifest.xml"
            val manifest = project.read(manifestRelative)
                ?: throw GenerationConflictException("File not found: $manifestRelative")
            val expectedName = "$packageName.$className"
            if (Regex("""<application\b[^>]*\bandroid:name""").containsMatchIn(manifest)) {
                val snippet = "\n        android:name=\"$expectedName\""
                if (!manifest.contains(snippet)) {
                    throw GenerationConflictException(
                        "AndroidManifest.xml declares a different application class; cannot safely remove $expectedName.",
                    )
                }
                replaceUnique(
                    project,
                    manifestRelative,
                    snippet,
                    "",
                    "Remove $display manifest registration",
                    operations,
                )
            }
        }
        val catalogRelative = "gradle/libs.versions.toml"
        for (library in spec.libraries) {
            removeCatalogLibrary(project, catalogRelative, library, "Remove $display ${library.alias} library", operations)
        }
        for (plugin in spec.plugins) {
            if (plugin.id !in targetPluginIds) {
                removeCatalogPlugin(project, catalogRelative, plugin, "Remove $display ${plugin.alias} plugin", operations)
            }
        }
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        for (expression in spec.dependencyExpressions) {
            val line = "    $expression"
            val accessor = Regex("""libs\.[A-Za-z0-9_.]+""").find(expression)?.value
            if (project.containsLine(buildRelative, line)) {
                removeLine(project, buildRelative, line, "Remove $display dependency $expression", operations)
            } else if (accessor != null && Regex("""(?<![A-Za-z0-9_.])${Regex.escape(accessor)}(?![A-Za-z0-9_.])""").containsMatchIn(buildText)) {
                throw GenerationConflictException(
                    "$buildRelative references $accessor in an unexpected form; cannot safely remove $display.",
                )
            }
        }
        for (plugin in spec.plugins) {
            if (plugin.id !in targetPluginIds) {
                val line = "    alias(libs.plugins.${plugin.alias})"
                val accessor = "libs.plugins.${plugin.alias.replace('-', '.')}"
                if (project.containsLine(buildRelative, line)) {
                    removeLine(project, buildRelative, line, "Remove ${display} plugin ${plugin.alias}", operations)
                } else if (Regex("""alias\s*\(\s*${Regex.escape(accessor)}\s*\)""").containsMatchIn(buildText)) {
                    throw GenerationConflictException(
                        "$buildRelative declares plugin $accessor in an unexpected form; cannot safely remove $display.",
                    )
                }
            }
        }
    }

    private fun addViewModel(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val catalogRelative = "gradle/libs.versions.toml"
        val catalogText = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        val catalog = GradleFileParser.parseCatalog(catalogText)
        for (library in VIEWMODEL_LIBRARIES) {
            val existing = catalog.libraries.firstOrNull { entry ->
                entry.normalizedAlias == library.accessor ||
                    (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
            }
            if (existing != null) {
                throw GenerationConflictException(
                    "State management 'viewmodel' is already present or conflicts with Version Catalog entry " +
                        "'${existing.alias}' (${existing.coordinate ?: "unknown"}).",
                )
            }
        }
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        for (library in VIEWMODEL_LIBRARIES) {
            val accessor = "libs.${library.accessor}"
            if (Regex("""(?<![A-Za-z0-9_.])${Regex.escape(accessor)}(?![A-Za-z0-9_.])""").containsMatchIn(buildText)) {
                throw GenerationConflictException(
                    "State management 'viewmodel' appears to be already present in $buildRelative ($accessor is already referenced).",
                )
            }
        }
        if (!catalogText.contains("[libraries]")) {
            throw GenerationConflictException("Version Catalog is missing a [libraries] section: $catalogRelative")
        }
        val dependenciesAnchor = findDependenciesAnchor(buildText, buildRelative)
        val sourceRelative = "${prefix}src/main/kotlin/${packageName.replace('.', '/')}/presentation/AppViewModel.kt"
        if (project.exists(sourceRelative)) {
            throw GenerationConflictException("File already exists: $sourceRelative")
        }

        val catalogOp = GenerationOperation.InsertAfter(
            relativePath = catalogRelative,
            anchor = "[libraries]",
            text = "\n" + VIEWMODEL_LIBRARIES.joinToString("\n") { it.tomlLine() },
            description = "Add ViewModel/StateFlow libraries to Version Catalog",
        )
        applyAndAdd(project, catalogOp, operations)
        val buildOp = GenerationOperation.InsertAfter(
            relativePath = buildRelative,
            anchor = dependenciesAnchor,
            text = "\n" + VIEWMODEL_DEPENDENCIES.joinToString("\n") { "    $it" },
            description = "Add ViewModel/StateFlow dependencies",
        )
        applyAndAdd(project, buildOp, operations)
        val sourceOp = GenerationOperation.CreateFile(
            relativePath = sourceRelative,
            content = viewModelSource(packageName),
            description = "Add AppViewModel StateFlow scaffold",
        )
        applyAndAdd(project, sourceOp, operations)
    }

    private fun removeViewModel(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val sourceRelative = "${prefix}src/main/kotlin/${packageName.replace('.', '/')}/presentation/AppViewModel.kt"
        val actualSource = project.read(sourceRelative)
        if (actualSource != null) {
            if (actualSource != viewModelSource(packageName)) {
                throw GenerationConflictException(
                    "Generated file was modified; cannot safely remove $sourceRelative. Resolve manually and rerun setup.",
                )
            }
            applyAndAdd(
                project,
                GenerationOperation.DeleteFile(sourceRelative, "Remove ViewModel/StateFlow scaffold"),
                operations,
            )
        }
        val catalogRelative = "gradle/libs.versions.toml"
        for (library in VIEWMODEL_LIBRARIES) {
            removeCatalogLibrary(project, catalogRelative, library, "Remove ViewModel library ${library.alias}", operations)
        }
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        for (expression in VIEWMODEL_DEPENDENCIES) {
            val line = "    $expression"
            val accessor = Regex("""libs\.[A-Za-z0-9_.]+""").find(expression)?.value
            if (project.containsLine(buildRelative, line)) {
                removeLine(project, buildRelative, line, "Remove ViewModel dependency $expression", operations)
            } else if (accessor != null && Regex("""(?<![A-Za-z0-9_.])${Regex.escape(accessor)}(?![A-Za-z0-9_.])""").containsMatchIn(buildText)) {
                throw GenerationConflictException(
                    "$buildRelative references $accessor in an unexpected form; cannot safely remove ViewModel state management.",
                )
            }
        }
    }

    private fun removeCatalogLibrary(
        project: VirtualProject,
        catalogRelative: String,
        library: CatalogLibrary,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val text = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        val line = library.tomlLine()
        if (project.containsLine(catalogRelative, line)) {
            removeLine(project, catalogRelative, line, description, operations)
        } else {
            val catalog = GradleFileParser.parseCatalog(text)
            val conflict = catalog.libraries.firstOrNull { entry ->
                entry.normalizedAlias == library.accessor ||
                    (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
            }
            if (conflict != null) {
                throw GenerationConflictException(
                    "Version Catalog entry '${conflict.alias}' (${conflict.coordinate ?: "unknown"}) was modified; " +
                        "cannot safely remove ${library.alias}.",
                )
            }
        }
    }

    private fun removeCatalogPlugin(
        project: VirtualProject,
        catalogRelative: String,
        plugin: CatalogPlugin,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val text = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        val line = plugin.tomlLine()
        if (project.containsLine(catalogRelative, line)) {
            removeLine(project, catalogRelative, line, description, operations)
        } else {
            val catalog = GradleFileParser.parseCatalog(text)
            val conflict = catalog.plugins.firstOrNull { entry ->
                entry.normalizedAlias == plugin.alias.replace('-', '.') || entry.coordinate == plugin.id
            }
            if (conflict != null) {
                throw GenerationConflictException(
                    "Version Catalog plugin '${conflict.alias}' (${conflict.coordinate ?: "unknown"}) was modified; " +
                        "cannot safely remove plugin ${plugin.alias}.",
                )
            }
        }
    }

    private fun removeLine(
        project: VirtualProject,
        relativePath: String,
        line: String,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val text = project.read(relativePath)
            ?: throw GenerationConflictException("File not found: $relativePath")
        val newline = if (text.contains("\r\n")) "\r\n" else "\n"
        val anchor = if (text.contains(line + newline)) line + newline else line
        replaceUnique(project, relativePath, anchor, "", description, operations)
    }

    private fun replaceUnique(
        project: VirtualProject,
        relativePath: String,
        anchor: String,
        replacement: String,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        applyAndAdd(
            project,
            GenerationOperation.ReplaceText(relativePath, anchor, replacement, description),
            operations,
        )
    }

    private fun applyAndAdd(
        project: VirtualProject,
        operation: GenerationOperation,
        operations: MutableList<GenerationOperation>,
    ) {
        project.apply(operation)
        operations.add(operation)
    }

    private fun targetPluginIds(target: AcliStructureConfig, ui: UiToolkit?): Set<String> {
        val integrations = listOfNotNull(
            integrationFor(target.database),
            integrationFor(target.networking),
            integrationFor(target.di),
        )
        return integrations.flatMap { integrationPlanner.specFor(it, ui).plugins }
            .map { it.id }
            .toSet()
    }

    private fun integrationFor(database: DatabaseOption): Integration? = when (database) {
        DatabaseOption.NONE -> null
        DatabaseOption.ROOM -> Integration.ROOM
        DatabaseOption.DATASTORE -> Integration.DATASTORE
    }

    private fun integrationFor(networking: NetworkingOption): Integration? = when (networking) {
        NetworkingOption.NONE -> null
        NetworkingOption.RETROFIT -> Integration.RETROFIT
        NetworkingOption.KTOR -> Integration.KTOR
    }

    private fun integrationFor(di: DiOption): Integration? = when (di) {
        DiOption.NONE -> null
        DiOption.HILT -> Integration.HILT
        DiOption.KOIN -> Integration.KOIN
    }

    private fun findDependenciesAnchor(buildText: String, buildRelative: String): String {
        val line = buildText.lines().firstOrNull { it.trim() == "dependencies {" }
            ?: throw GenerationConflictException("Could not find a dependencies block in $buildRelative.")
        if (countOccurrences(buildText, line) != 1) {
            throw GenerationConflictException("Ambiguous dependencies block in $buildRelative.")
        }
        return line
    }

    private fun normalizeModulePrefix(modulePrefix: String): String {
        val trimmed = modulePrefix.replace('\\', '/').trim('/')
        return if (trimmed.isEmpty() || trimmed == ".") "" else "$trimmed/"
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

    private fun viewModelSource(packageName: String): String =
        """
        package $packageName.presentation

        import androidx.lifecycle.ViewModel
        import kotlinx.coroutines.flow.MutableStateFlow
        import kotlinx.coroutines.flow.StateFlow
        import kotlinx.coroutines.flow.asStateFlow

        data class AppUiState(
            val message: String = "Ready",
        )

        class AppViewModel : ViewModel() {
            private val _uiState = MutableStateFlow(AppUiState())
            val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()
        }
        """.trimIndent() + "\n"

    private class VirtualProject(val root: Path) {
        private val contents = linkedMapOf<String, String>()

        fun read(relativePath: String): String? {
            if (contents.containsKey(relativePath)) {
                return contents[relativePath]
            }
            val target = resolve(relativePath)
            if (!Files.isRegularFile(target)) {
                return null
            }
            return try {
                Files.readString(target)
            } catch (error: IOException) {
                throw GenerationConflictException("Target file is not readable UTF-8 text: $relativePath (${error.message})")
            }
        }

        fun exists(relativePath: String): Boolean = read(relativePath) != null

        fun containsLine(relativePath: String, line: String): Boolean =
            read(relativePath)?.lines()?.any { it.removeSuffix("\r") == line } == true

        fun overrides(): Map<String, String> = contents.toMap()

        fun apply(operation: GenerationOperation) {
            when (operation) {
                is GenerationOperation.CreateFile -> {
                    if (exists(operation.relativePath)) {
                        throw GenerationConflictException("File already exists: ${operation.relativePath}")
                    }
                    contents[operation.relativePath] = operation.content
                }
                is GenerationOperation.DeleteFile -> {
                    val current = read(operation.relativePath)
                        ?: throw GenerationConflictException("File not found: ${operation.relativePath}")
                    contents.remove(operation.relativePath)
                    // Keep a tombstone marker so later planning does not fall back to disk.
                    contents[operation.relativePath] = ""
                }
                is GenerationOperation.ReplaceText -> {
                    val text = read(operation.relativePath)
                        ?: throw GenerationConflictException("File not found: ${operation.relativePath}")
                    val anchor = operation.anchor
                    if (count(anchor, text) != 1) {
                        throw GenerationConflictException(
                            "Anchor is missing or ambiguous in ${operation.relativePath}: '${anchor.take(60)}'.",
                        )
                    }
                    if (operation.replacement == anchor) {
                        throw GenerationConflictException(
                            "Replacement is identical to the anchor in ${operation.relativePath}.",
                        )
                    }
                    val newline = if (text.contains("\r\n")) "\r\n" else "\n"
                    val replacement = normalizeNewlines(operation.replacement, newline)
                    contents[operation.relativePath] = text.replaceFirst(anchor, replacement)
                }
                is GenerationOperation.InsertBefore -> {
                    val text = read(operation.relativePath)
                        ?: throw GenerationConflictException("File not found: ${operation.relativePath}")
                    val anchor = operation.anchor
                    if (count(anchor, text) != 1) {
                        throw GenerationConflictException(
                            "Anchor is missing or ambiguous in ${operation.relativePath}: '${anchor.take(60)}'.",
                        )
                    }
                    val newline = if (text.contains("\r\n")) "\r\n" else "\n"
                    contents[operation.relativePath] = text.replaceFirst(
                        anchor,
                        normalizeNewlines(operation.text, newline) + anchor,
                    )
                }
                is GenerationOperation.InsertAfter -> {
                    val text = read(operation.relativePath)
                        ?: throw GenerationConflictException("File not found: ${operation.relativePath}")
                    val anchor = operation.anchor
                    if (count(anchor, text) != 1) {
                        throw GenerationConflictException(
                            "Anchor is missing or ambiguous in ${operation.relativePath}: '${anchor.take(60)}'.",
                        )
                    }
                    val newline = if (text.contains("\r\n")) "\r\n" else "\n"
                    contents[operation.relativePath] = text.replaceFirst(
                        anchor,
                        anchor + normalizeNewlines(operation.text, newline),
                    )
                }
            }
        }

        private fun normalizeNewlines(value: String, newline: String): String {
            val normalized = value.replace("\r\n", "\n")
            return if (newline == "\r\n") normalized.replace("\n", "\r\n") else normalized
        }

        private fun count(anchor: String, text: String): Int {
            if (anchor.isEmpty()) {
                return 0
            }
            var count = 0
            var index = text.indexOf(anchor)
            while (index >= 0) {
                count++
                index = text.indexOf(anchor, index + anchor.length)
            }
            return count
        }

        private fun resolve(relativePath: String): Path {
            val relative = Paths.get(relativePath)
            if (relative.isAbsolute || relative.any { it.toString() == ".." }) {
                throw GenerationConflictException("Planned path escapes the project root: $relativePath")
            }
            val target = root.resolve(relative).normalize()
            if (!target.startsWith(root)) {
                throw GenerationConflictException("Planned path escapes the project root: $relativePath")
            }
            return target
        }
    }

    private companion object {
        val VIEWMODEL_LIBRARIES = listOf(
            CatalogLibrary("lifecycle-viewmodel-ktx", "androidx.lifecycle:lifecycle-viewmodel-ktx", "2.9.4"),
            CatalogLibrary("kotlinx-coroutines-android", "org.jetbrains.kotlinx:kotlinx-coroutines-android", "1.10.2"),
        )
        val VIEWMODEL_DEPENDENCIES = listOf(
            "implementation(libs.lifecycle.viewmodel.ktx)",
            "implementation(libs.kotlinx.coroutines.android)",
        )
    }
}
