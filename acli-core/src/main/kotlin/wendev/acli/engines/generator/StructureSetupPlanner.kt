package wendev.acli.engines.generator

import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.BackendOption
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
        val targetAliases = targetLibraryAliases(target, ui)

        if (current.database != target.database) {
            integrationFor(current.database)?.let {
                removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, targetAliases, operations)
            }
            integrationFor(target.database)?.let { addIntegration(project, prefix, packageName, ui, it, operations) }
        }
        if (current.networking != target.networking) {
            integrationFor(current.networking)?.let {
                removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, targetAliases, operations)
            }
            integrationFor(target.networking)?.let { integration ->
                val reusable = if (
                    integration == Integration.KTOR &&
                    (current.backend == BackendOption.SUPABASE || target.backend == BackendOption.SUPABASE)
                ) {
                    setOf(KTOR_CLIENT_OKHTTP.alias)
                } else {
                    emptySet()
                }
                addIntegration(project, prefix, packageName, ui, integration, operations, reusable)
            }
        }
        if (current.di != target.di) {
            integrationFor(current.di)?.let {
                removeIntegration(project, prefix, packageName, ui, it, targetPluginIds, targetAliases, operations)
            }
            integrationFor(target.di)?.let { addIntegration(project, prefix, packageName, ui, it, operations) }
        }
        if (current.stateManagement != target.stateManagement) {
            val oldSpec = stateManagementSpec(current.stateManagement)
            val newSpec = stateManagementSpec(target.stateManagement)
            if (oldSpec != null) {
                removeStateManagement(project, prefix, packageName, oldSpec, targetAliases, operations)
            }
            if (newSpec != null) {
                addStateManagement(project, prefix, packageName, newSpec, oldSpec, targetAliases, operations)
            }
        }
        if (current.backend != target.backend) {
            if (current.backend != BackendOption.NONE) {
                removeBackend(
                    project,
                    prefix,
                    packageName,
                    current.backend,
                    targetAliases,
                    targetPluginIds,
                    operations,
                )
            }
            if (target.backend != BackendOption.NONE) {
                addBackend(project, prefix, packageName, target, operations)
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
        reusableAliases: Set<String> = emptySet(),
    ) {
        val planned = integrationPlanner.plan(
            root = project.root,
            modulePrefix = prefix,
            packageName = packageName,
            ui = ui,
            integration = integration,
            fileOverrides = project.overrides(),
            reusableAliases = reusableAliases,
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
        targetAliases: Set<String>,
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
            if (library.alias in targetAliases) {
                continue
            }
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
            if (accessor != null && accessorAlias(accessor) in targetAliases) {
                continue
            }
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

    private fun addStateManagement(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        spec: StateManagementSpec,
        oldSpec: StateManagementSpec?,
        targetAliases: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val catalogRelative = "gradle/libs.versions.toml"
        val catalogText = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        val catalog = GradleFileParser.parseCatalog(catalogText)
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val oldAliases = oldSpec?.libraries?.map { it.alias }?.toSet().orEmpty()
        val librariesToAdd = mutableListOf<CatalogLibrary>()
        val dependenciesToAdd = mutableListOf<CatalogLibrary>()
        for (library in spec.libraries) {
            val accessor = "libs.${library.accessor}"
            val dependencyLine = "    implementation($accessor)"
            val sharedRetention = library.alias in oldAliases && library.alias in targetAliases
            if (!sharedRetention) {
                val existing = catalog.libraries.firstOrNull { entry ->
                    entry.normalizedAlias == library.accessor ||
                        (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
                }
                if (existing != null) {
                    throw GenerationConflictException(
                        "State management '${spec.id}' is already present or conflicts with Version Catalog entry " +
                            "'${existing.alias}' (${existing.coordinate ?: "unknown"}).",
                    )
                }
                if (referencesAccessor(buildText, accessor)) {
                    throw GenerationConflictException(
                        "State management '${spec.id}' appears to be already present in $buildRelative " +
                            "($accessor is already referenced).",
                    )
                }
                librariesToAdd.add(library)
                dependenciesToAdd.add(library)
                continue
            }
            if (!project.containsLine(catalogRelative, library.tomlLine())) {
                val modified = catalog.libraries.firstOrNull { entry ->
                    entry.normalizedAlias == library.accessor ||
                        (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
                }
                if (modified != null) {
                    throw GenerationConflictException(
                        "Version Catalog entry '${modified.alias}' (${modified.coordinate ?: "unknown"}) was modified; " +
                            "cannot safely update state management '${spec.id}'.",
                    )
                }
                librariesToAdd.add(library)
            }
            if (!project.containsLine(buildRelative, dependencyLine)) {
                if (referencesAccessor(buildText, accessor)) {
                    throw GenerationConflictException(
                        "$buildRelative references $accessor in an unexpected form; cannot safely update state management '${spec.id}'.",
                    )
                }
                dependenciesToAdd.add(library)
            }
        }
        if (!catalogText.contains("[libraries]")) {
            throw GenerationConflictException("Version Catalog is missing a [libraries] section: $catalogRelative")
        }
        val dependenciesAnchor = findDependenciesAnchor(buildText, buildRelative)
        val sourceRelative = "${prefix}src/main/kotlin/${packageName.replace('.', '/')}/${spec.relativePathInPackage}"
        if (project.exists(sourceRelative)) {
            throw GenerationConflictException("File already exists: $sourceRelative")
        }

        if (librariesToAdd.isNotEmpty()) {
            val catalogOp = GenerationOperation.InsertAfter(
                relativePath = catalogRelative,
                anchor = "[libraries]",
                text = "\n" + librariesToAdd.joinToString("\n") { it.tomlLine() },
                description = "Add ${spec.displayName} libraries to Version Catalog",
            )
            applyAndAdd(project, catalogOp, operations)
        }
        if (dependenciesToAdd.isNotEmpty()) {
            val buildOp = GenerationOperation.InsertAfter(
                relativePath = buildRelative,
                anchor = dependenciesAnchor,
                text = "\n" + dependenciesToAdd.joinToString("\n") { "    implementation(libs.${it.accessor})" },
                description = "Add ${spec.displayName} dependencies",
            )
            applyAndAdd(project, buildOp, operations)
        }
        val sourceOp = GenerationOperation.CreateFile(
            relativePath = sourceRelative,
            content = spec.content(packageName),
            description = "Add ${spec.className} ${spec.displayName} scaffold",
        )
        applyAndAdd(project, sourceOp, operations)
    }

    private fun removeStateManagement(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        spec: StateManagementSpec,
        targetAliases: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val sourceRelative = "${prefix}src/main/kotlin/${packageName.replace('.', '/')}/${spec.relativePathInPackage}"
        val actualSource = project.read(sourceRelative)
        if (actualSource != null) {
            if (actualSource != spec.content(packageName)) {
                throw GenerationConflictException(
                    "Generated file was modified; cannot safely remove $sourceRelative. Resolve manually and rerun setup.",
                )
            }
            applyAndAdd(
                project,
                GenerationOperation.DeleteFile(sourceRelative, "Remove ${spec.className} scaffold"),
                operations,
            )
        }
        val catalogRelative = "gradle/libs.versions.toml"
        val librariesToRemove = spec.libraries.filter { it.alias !in targetAliases }
        for (library in librariesToRemove) {
            removeCatalogLibrary(
                project,
                catalogRelative,
                library,
                "Remove ${spec.displayName} library ${library.alias}",
                operations,
            )
        }
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        for (library in librariesToRemove) {
            val accessor = "libs.${library.accessor}"
            val line = "    implementation($accessor)"
            if (project.containsLine(buildRelative, line)) {
                removeLine(project, buildRelative, line, "Remove ${spec.displayName} dependency $accessor", operations)
            } else if (referencesAccessor(buildText, accessor)) {
                throw GenerationConflictException(
                    "$buildRelative references $accessor in an unexpected form; cannot safely remove state management '${spec.id}'.",
                )
            }
        }
    }

    private fun referencesAccessor(buildText: String, accessor: String): Boolean =
        Regex("""(?<![A-Za-z0-9_.])${Regex.escape(accessor)}(?![A-Za-z0-9_.])""").containsMatchIn(buildText)

    private fun accessorAlias(accessor: String): String = accessor.removePrefix("libs.").replace('.', '-')

    private fun targetLibraryAliases(target: AcliStructureConfig, ui: UiToolkit?): Set<String> {
        val integrations = listOfNotNull(
            integrationFor(target.database),
            integrationFor(target.networking),
            integrationFor(target.di),
        )
        val integrationAliases = integrations.flatMap { integrationPlanner.specFor(it, ui).libraries }.map { it.alias }
        val stateAliases = stateManagementSpec(target.stateManagement)?.libraries?.map { it.alias }.orEmpty()
        val backendAliases = when (target.backend) {
            BackendOption.NONE -> emptyList()
            BackendOption.FIREBASE -> FIREBASE_LIBRARIES.map { it.alias }
            BackendOption.SUPABASE -> SUPABASE_BASE_LIBRARIES.map { it.alias } + KTOR_CLIENT_OKHTTP.alias
        }
        return (integrationAliases + stateAliases + backendAliases).toSet()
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
        val integrationPlugins = integrations.flatMap { integrationPlanner.specFor(it, ui).plugins }.map { it.id }
        val backendPlugins = when (target.backend) {
            BackendOption.NONE -> emptyList()
            BackendOption.FIREBASE -> listOf(GOOGLE_SERVICES_PLUGIN.id)
            BackendOption.SUPABASE -> listOf(KOTLIN_SERIALIZATION_PLUGIN.id)
        }
        return (integrationPlugins + backendPlugins).toSet()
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

    private fun addBackend(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        target: AcliStructureConfig,
        operations: MutableList<GenerationOperation>,
    ) {
        when (target.backend) {
            BackendOption.NONE -> Unit
            BackendOption.FIREBASE -> addFirebase(project, prefix, packageName, operations)
            BackendOption.SUPABASE -> addSupabase(project, prefix, packageName, target, operations)
        }
    }

    private fun removeBackend(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        backend: BackendOption,
        targetAliases: Set<String>,
        targetPluginIds: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        when (backend) {
            BackendOption.NONE -> Unit
            BackendOption.FIREBASE -> removeFirebase(
                project,
                prefix,
                packageName,
                targetAliases,
                targetPluginIds,
                operations,
            )
            BackendOption.SUPABASE -> removeSupabase(
                project,
                prefix,
                packageName,
                targetAliases,
                targetPluginIds,
                operations,
            )
        }
    }

    private fun addFirebase(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        operations: MutableList<GenerationOperation>,
    ) {
        addCatalogLibraries(
            project,
            "Add Firebase libraries to Version Catalog",
            FIREBASE_LIBRARIES,
            emptySet(),
            operations,
        )
        addCatalogPlugin(
            project,
            GOOGLE_SERVICES_PLUGIN,
            "Add Google Services plugin to Version Catalog",
            operations,
        )
        addPluginApply(project, prefix, GOOGLE_SERVICES_PLUGIN, "Google Services", operations)
        addFirebaseBuildScript(project, prefix, operations)
        addDependencies(project, prefix, "Firebase", FIREBASE_DEPENDENCIES, emptySet(), operations)
        val backendDir = backendSourceDir(prefix, packageName)
        addScaffold(
            project,
            "$backendDir/FirebaseProvider.kt",
            firebaseProviderSource(packageName),
            "Add FirebaseProvider Firebase scaffold",
            operations,
        )
        addScaffold(
            project,
            "$backendDir/FirebaseSampleRepository.kt",
            firebaseSampleRepositorySource(packageName),
            "Add FirebaseSampleRepository Firebase scaffold",
            operations,
        )
    }

    private fun removeFirebase(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        targetAliases: Set<String>,
        targetPluginIds: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val backendDir = backendSourceDir(prefix, packageName)
        removeScaffold(
            project,
            "$backendDir/FirebaseProvider.kt",
            firebaseProviderSource(packageName),
            "Remove FirebaseProvider scaffold",
            operations,
        )
        removeScaffold(
            project,
            "$backendDir/FirebaseSampleRepository.kt",
            firebaseSampleRepositorySource(packageName),
            "Remove FirebaseSampleRepository scaffold",
            operations,
        )
        val buildRelative = "${prefix}build.gradle.kts"
        for (expression in FIREBASE_DEPENDENCIES) {
            removeDependencyLine(project, buildRelative, expression, "Firebase", targetAliases, operations)
        }
        if (GOOGLE_SERVICES_PLUGIN.id !in targetPluginIds) {
            removePluginApply(project, prefix, GOOGLE_SERVICES_PLUGIN, "Google Services", operations)
        }
        removeFirebaseBuildScript(project, prefix, operations)
        val catalogRelative = CATALOG_FILE
        for (library in FIREBASE_LIBRARIES) {
            if (library.alias in targetAliases) {
                continue
            }
            removeCatalogLibrary(project, catalogRelative, library, "Remove Firebase ${library.alias} library", operations)
        }
        if (GOOGLE_SERVICES_PLUGIN.id !in targetPluginIds) {
            removeCatalogPlugin(project, catalogRelative, GOOGLE_SERVICES_PLUGIN, "Remove google-services plugin", operations)
        }
    }

    private fun addSupabase(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        target: AcliStructureConfig,
        operations: MutableList<GenerationOperation>,
    ) {
        val reusableAliases = if (target.networking == NetworkingOption.KTOR) {
            setOf(KTOR_CLIENT_OKHTTP.alias)
        } else {
            emptySet()
        }
        addCatalogLibraries(
            project,
            "Add Supabase libraries to Version Catalog",
            SUPABASE_LIBRARIES,
            reusableAliases,
            operations,
        )
        addCatalogPlugin(
            project,
            KOTLIN_SERIALIZATION_PLUGIN,
            "Add Kotlin serialization plugin to Version Catalog",
            operations,
        )
        addPluginApply(project, prefix, KOTLIN_SERIALIZATION_PLUGIN, "Kotlin serialization", operations)
        addSupabaseBuildScript(project, prefix, operations)
        addDependencies(project, prefix, "Supabase", SUPABASE_DEPENDENCIES, reusableAliases, operations)
        val backendDir = backendSourceDir(prefix, packageName)
        addScaffold(
            project,
            "$backendDir/SupabaseProvider.kt",
            supabaseProviderSource(packageName),
            "Add SupabaseProvider Supabase scaffold",
            operations,
        )
        addScaffold(
            project,
            "$backendDir/SupabaseSampleRepository.kt",
            supabaseSampleRepositorySource(packageName),
            "Add SupabaseSampleRepository Supabase scaffold",
            operations,
        )
    }

    private fun removeSupabase(
        project: VirtualProject,
        prefix: String,
        packageName: String,
        targetAliases: Set<String>,
        targetPluginIds: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val backendDir = backendSourceDir(prefix, packageName)
        removeScaffold(
            project,
            "$backendDir/SupabaseProvider.kt",
            supabaseProviderSource(packageName),
            "Remove SupabaseProvider scaffold",
            operations,
        )
        removeScaffold(
            project,
            "$backendDir/SupabaseSampleRepository.kt",
            supabaseSampleRepositorySource(packageName),
            "Remove SupabaseSampleRepository scaffold",
            operations,
        )
        val buildRelative = "${prefix}build.gradle.kts"
        for (expression in SUPABASE_DEPENDENCIES) {
            removeDependencyLine(project, buildRelative, expression, "Supabase", targetAliases, operations)
        }
        if (KOTLIN_SERIALIZATION_PLUGIN.id !in targetPluginIds) {
            removePluginApply(project, prefix, KOTLIN_SERIALIZATION_PLUGIN, "Kotlin serialization", operations)
        }
        removeSupabaseBuildScript(project, prefix, operations)
        val catalogRelative = CATALOG_FILE
        for (library in SUPABASE_LIBRARIES) {
            if (library.alias in targetAliases) {
                continue
            }
            removeCatalogLibrary(project, catalogRelative, library, "Remove Supabase ${library.alias} library", operations)
        }
        if (KOTLIN_SERIALIZATION_PLUGIN.id !in targetPluginIds) {
            removeCatalogPlugin(
                project,
                catalogRelative,
                KOTLIN_SERIALIZATION_PLUGIN,
                "Remove kotlin-serialization plugin",
                operations,
            )
        }
    }

    private fun backendSourceDir(prefix: String, packageName: String): String =
        "${prefix}src/main/kotlin/${packageName.replace('.', '/')}/data/backend"

    private fun addScaffold(
        project: VirtualProject,
        relative: String,
        content: String,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        if (project.exists(relative)) {
            throw GenerationConflictException("File already exists: $relative")
        }
        applyAndAdd(project, GenerationOperation.CreateFile(relative, content, description), operations)
    }

    private fun removeScaffold(
        project: VirtualProject,
        relative: String,
        expectedContent: String,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val actual = project.read(relative) ?: return
        if (actual != expectedContent) {
            throw GenerationConflictException(
                "Generated file was modified; cannot safely remove $relative. Resolve manually and rerun setup.",
            )
        }
        applyAndAdd(project, GenerationOperation.DeleteFile(relative, description), operations)
    }

    private fun addCatalogLibraries(
        project: VirtualProject,
        description: String,
        libraries: List<CatalogLibrary>,
        reusableAliases: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val catalogRelative = CATALOG_FILE
        val catalogText = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        if (countOccurrences(catalogText, "[libraries]") != 1) {
            throw GenerationConflictException("Version Catalog is missing a unique [libraries] section: $catalogRelative")
        }
        val catalog = GradleFileParser.parseCatalog(catalogText)
        val toAdd = mutableListOf<CatalogLibrary>()
        for (library in libraries) {
            val matches = catalog.libraries.filter { entry ->
                entry.normalizedAlias == library.accessor ||
                    (!entry.coordinate.isNullOrBlank() && entry.coordinate == library.module)
            }
            if (matches.size > 1) {
                throw GenerationConflictException(
                    "Version Catalog declares multiple entries matching '${library.module}'; " +
                        "cannot configure the backend safely.",
                )
            }
            val existing = matches.firstOrNull()
            if (existing != null) {
                val exactPresent = project.containsLine(catalogRelative, library.tomlLine())
                if (library.alias in reusableAliases && exactPresent) {
                    continue
                }
                if (existing.normalizedAlias == library.accessor && existing.coordinate == library.module && library.version == null) {
                    throw GenerationConflictException(
                        "Version Catalog entry '${existing.alias}' (${existing.coordinate}) declares an unexpected version; " +
                            "expected BOM-managed entry '${library.alias}' without a version.",
                    )
                }
                throw GenerationConflictException(
                    "Version Catalog entry '${existing.alias}' (${existing.coordinate ?: "unknown"}) conflicts with " +
                        "backend library '${library.alias}' (${library.module}).",
                )
            }
            toAdd.add(library)
        }
        if (toAdd.isEmpty()) {
            return
        }
        applyAndAdd(
            project,
            GenerationOperation.InsertAfter(
                relativePath = catalogRelative,
                anchor = "[libraries]",
                text = "\n" + toAdd.joinToString("\n") { it.tomlLine() },
                description = description,
            ),
            operations,
        )
    }

    private fun addCatalogPlugin(
        project: VirtualProject,
        plugin: CatalogPlugin,
        description: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val catalogRelative = CATALOG_FILE
        val catalogText = project.read(catalogRelative)
            ?: throw GenerationConflictException("File not found: $catalogRelative")
        if (countOccurrences(catalogText, "[plugins]") != 1) {
            throw GenerationConflictException("Version Catalog is missing a unique [plugins] section: $catalogRelative")
        }
        val catalog = GradleFileParser.parseCatalog(catalogText)
        val normalizedAlias = plugin.alias.replace('-', '.')
        val byAlias = catalog.plugins.filter { it.normalizedAlias == normalizedAlias }
        val byId = catalog.plugins.filter { it.coordinate == plugin.id }
        if (byAlias.isNotEmpty() || byId.isNotEmpty()) {
            val compatible = byAlias.size == 1 &&
                byId.size == 1 &&
                byAlias.single().alias == byId.single().alias &&
                byAlias.single().coordinate == plugin.id &&
                byAlias.single().version == plugin.version &&
                project.containsLine(catalogRelative, plugin.tomlLine())
            if (compatible) {
                return
            }
            val conflict = byAlias.firstOrNull() ?: byId.first()
            throw GenerationConflictException(
                "Version Catalog plugin entry '${conflict.alias}' (${conflict.coordinate ?: "unknown"}, " +
                    "version ${conflict.version ?: "unknown"}) conflicts with '${plugin.alias}' " +
                    "(${plugin.id}:${plugin.version}).",
            )
        }
        applyAndAdd(
            project,
            GenerationOperation.InsertAfter(
                relativePath = catalogRelative,
                anchor = "[plugins]",
                text = "\n" + plugin.tomlLine(),
                description = description,
            ),
            operations,
        )
    }

    private fun addPluginApply(
        project: VirtualProject,
        prefix: String,
        plugin: CatalogPlugin,
        displayName: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val accessor = "libs.plugins.${plugin.alias.replace('-', '.')}"
        val line = "    alias($accessor)"
        if (project.containsLine(buildRelative, line)) {
            return
        }
        if (Regex("""alias\s*\(\s*${Regex.escape(accessor)}\s*\)""").containsMatchIn(buildText)) {
            throw GenerationConflictException(
                "$buildRelative declares plugin $accessor in an unexpected form; cannot apply $displayName.",
            )
        }
        if (Regex("""\bid\s*\(\s*["']${Regex.escape(plugin.id)}["']\s*\)""").containsMatchIn(buildText)) {
            throw GenerationConflictException(
                "$buildRelative applies plugin '${plugin.id}' directly in an unexpected form; cannot apply $displayName safely.",
            )
        }
        val anchorLine = findAndroidApplicationPluginLine(buildText, buildRelative)
        applyAndAdd(
            project,
            GenerationOperation.InsertAfter(
                relativePath = buildRelative,
                anchor = anchorLine,
                text = "\n    alias($accessor)",
                description = "Apply $displayName plugin",
            ),
            operations,
        )
    }

    private fun removePluginApply(
        project: VirtualProject,
        prefix: String,
        plugin: CatalogPlugin,
        displayName: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val accessor = "libs.plugins.${plugin.alias.replace('-', '.')}"
        val line = "    alias($accessor)"
        if (project.containsLine(buildRelative, line)) {
            removeLine(project, buildRelative, line, "Remove $displayName plugin ${plugin.alias}", operations)
        } else if (
            Regex("""alias\s*\(\s*${Regex.escape(accessor)}\s*\)""").containsMatchIn(buildText) ||
            Regex("""\bid\s*\(\s*["']${Regex.escape(plugin.id)}["']\s*\)""").containsMatchIn(buildText)
        ) {
            throw GenerationConflictException(
                "$buildRelative declares plugin ${plugin.alias} in an unexpected form; cannot safely remove $displayName.",
            )
        }
    }

    private fun addDependencies(
        project: VirtualProject,
        prefix: String,
        displayName: String,
        expressions: List<String>,
        reusableAliases: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val linesToAdd = mutableListOf<String>()
        for (expression in expressions) {
            val accessor = Regex("""libs\.[A-Za-z0-9_.]+""").find(expression)?.value
                ?: error("Dependency expression has no library accessor: $expression")
            val line = "    $expression"
            if (project.containsLine(buildRelative, line)) {
                if (accessorAlias(accessor) in reusableAliases) {
                    continue
                }
                throw GenerationConflictException(
                    "$buildRelative already declares '$line'; cannot add $displayName safely.",
                )
            }
            if (referencesAccessor(buildText, accessor)) {
                throw GenerationConflictException(
                    "$buildRelative references $accessor in an unexpected form; cannot add $displayName safely.",
                )
            }
            linesToAdd.add(expression)
        }
        if (linesToAdd.isEmpty()) {
            return
        }
        val anchor = findDependenciesAnchor(buildText, buildRelative)
        applyAndAdd(
            project,
            GenerationOperation.InsertAfter(
                relativePath = buildRelative,
                anchor = anchor,
                text = "\n" + linesToAdd.joinToString("\n") { "    $it" },
                description = "Add $displayName dependencies",
            ),
            operations,
        )
    }

    private fun removeDependencyLine(
        project: VirtualProject,
        buildRelative: String,
        expression: String,
        displayName: String,
        targetAliases: Set<String>,
        operations: MutableList<GenerationOperation>,
    ) {
        val accessor = Regex("""libs\.[A-Za-z0-9_.]+""").find(expression)?.value
        if (accessor != null && accessorAlias(accessor) in targetAliases) {
            return
        }
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val line = "    $expression"
        if (project.containsLine(buildRelative, line)) {
            removeLine(project, buildRelative, line, "Remove $displayName dependency $expression", operations)
        } else if (accessor != null && referencesAccessor(buildText, accessor)) {
            throw GenerationConflictException(
                "$buildRelative references $accessor in an unexpected form; cannot safely remove $displayName.",
            )
        }
    }

    private fun addFirebaseBuildScript(
        project: VirtualProject,
        prefix: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val buildText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        if (
            buildText.contains("MissingGoogleServicesStrategy") ||
            Regex("""\bgoogleServices\s*\{""").containsMatchIn(buildText)
        ) {
            throw GenerationConflictException(
                "$buildRelative already contains Google Services configuration in an unexpected form; " +
                    "cannot add Firebase safely.",
            )
        }
        requireUniqueLine(buildText, "plugins {", buildRelative)
        requireUniqueAnchor(buildText, "plugins {", buildRelative)
        requireUniqueLine(buildText, "android {", buildRelative)
        requireUniqueAnchor(buildText, "android {", buildRelative)
        applyAndAdd(
            project,
            GenerationOperation.InsertBefore(
                relativePath = buildRelative,
                anchor = "plugins {",
                text = GOOGLE_SERVICES_IMPORT + "\n\n",
                description = "Add Google Services import",
            ),
            operations,
        )
        applyAndAdd(
            project,
            GenerationOperation.InsertBefore(
                relativePath = buildRelative,
                anchor = "android {",
                text = GOOGLE_SERVICES_BLOCK + "\n\n",
                description = "Configure Google Services missing-file strategy",
            ),
            operations,
        )
    }

    private fun removeFirebaseBuildScript(
        project: VirtualProject,
        prefix: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val initialText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val googleServicesBlock = withFileNewlines(GOOGLE_SERVICES_BLOCK + "\n\n", initialText)
        if (countOccurrences(initialText, googleServicesBlock) == 1) {
            replaceUnique(
                project,
                buildRelative,
                googleServicesBlock,
                "",
                "Remove Google Services configuration",
                operations,
            )
        } else if (
            initialText.contains("googleServices") ||
            initialText.contains("MissingGoogleServicesStrategy")
        ) {
            throw GenerationConflictException(
                "$buildRelative Google Services configuration was modified; cannot safely remove Firebase.",
            )
        }
        val text = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val importBlock = withFileNewlines(GOOGLE_SERVICES_IMPORT + "\n\n", text)
        if (countOccurrences(text, importBlock) == 1) {
            replaceUnique(project, buildRelative, importBlock, "", "Remove Google Services import", operations)
        } else if (text.contains("MissingGoogleServicesStrategy")) {
            throw GenerationConflictException(
                "$buildRelative Google Services import was modified; cannot safely remove Firebase.",
            )
        }
    }

    private fun addSupabaseBuildScript(
        project: VirtualProject,
        prefix: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        val initialText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        for (token in SUPABASE_RESERVED_TOKENS) {
            if (initialText.contains(token)) {
                throw GenerationConflictException(
                    "$buildRelative already contains '$token'; cannot add Supabase configuration safely.",
                )
            }
        }
        requireUniqueLine(initialText, "plugins {", buildRelative)
        requireUniqueAnchor(initialText, "plugins {", buildRelative)
        requireUniqueLine(initialText, "android {", buildRelative)
        requireUniqueAnchor(initialText, "android {", buildRelative)
        applyAndAdd(
            project,
            GenerationOperation.InsertBefore(
                relativePath = buildRelative,
                anchor = "plugins {",
                text = SUPABASE_PROPERTIES_IMPORT + "\n\n",
                description = "Add Properties import for local.properties helper",
            ),
            operations,
        )
        applyAndAdd(
            project,
            GenerationOperation.InsertBefore(
                relativePath = buildRelative,
                anchor = "android {",
                text = SUPABASE_LOCAL_PROPERTY_HELPER + "\n\n",
                description = "Add local.properties BuildConfig helper",
            ),
            operations,
        )

        val fieldsText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val newline = newlineOf(fieldsText)
        val (defaultStart, defaultEnd) = findBlockLines(fieldsText, "defaultConfig {", buildRelative, "defaultConfig")
        val fieldLines = fieldsText.split(newline)
        val defaultBlock = fieldLines.subList(defaultStart, defaultEnd + 1).joinToString(newline)
        if (countOccurrences(fieldsText, defaultBlock) != 1) {
            throw GenerationConflictException("Ambiguous defaultConfig block in $buildRelative.")
        }
        val defaultReplacement = (
            fieldLines.subList(defaultStart, defaultEnd) +
                SUPABASE_BUILD_CONFIG_FIELDS +
                fieldLines[defaultEnd]
            ).joinToString(newline)
        applyAndAdd(
            project,
            GenerationOperation.ReplaceText(
                relativePath = buildRelative,
                anchor = defaultBlock,
                replacement = defaultReplacement,
                description = "Add Supabase BuildConfig fields",
            ),
            operations,
        )

        val featuresText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        if (featuresText.lines().any { it.contains("buildFeatures") }) {
            val composeBlock = withFileNewlines(COMPOSE_BUILD_FEATURES_BLOCK, featuresText)
            if (countOccurrences(featuresText, composeBlock) != 1) {
                throw GenerationConflictException(
                    "$buildRelative buildFeatures block has an unexpected form; cannot enable BuildConfig safely.",
                )
            }
            applyAndAdd(
                project,
                GenerationOperation.ReplaceText(
                    relativePath = buildRelative,
                    anchor = composeBlock,
                    replacement = withFileNewlines(MERGED_BUILD_FEATURES_BLOCK, featuresText),
                    description = "Enable BuildConfig in buildFeatures",
                ),
                operations,
            )
        } else {
            val compileBlock = withFileNewlines(COMPILE_OPTIONS_BLOCK, featuresText)
            if (countOccurrences(featuresText, compileBlock) != 1) {
                throw GenerationConflictException(
                    "Could not find the expected compileOptions block in $buildRelative; " +
                        "cannot create a buildFeatures block safely.",
                )
            }
            applyAndAdd(
                project,
                GenerationOperation.ReplaceText(
                    relativePath = buildRelative,
                    anchor = compileBlock,
                    replacement = compileBlock + withFileNewlines(XML_BUILD_FEATURES_BLOCK, featuresText),
                    description = "Create buildFeatures block with buildConfig enabled",
                ),
                operations,
            )
        }

        val desugarText = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val compileBlock = withFileNewlines(COMPILE_OPTIONS_BLOCK, desugarText)
        if (countOccurrences(desugarText, compileBlock) != 1) {
            throw GenerationConflictException(
                "Could not find the expected compileOptions block in $buildRelative; " +
                    "cannot enable core library desugaring safely.",
            )
        }
        val desugarBlock = listOf(
            "    compileOptions {",
            "        sourceCompatibility = JavaVersion.VERSION_17",
            "        targetCompatibility = JavaVersion.VERSION_17",
            "        isCoreLibraryDesugaringEnabled = true",
            "    }",
        ).joinToString(newlineOf(desugarText))
        applyAndAdd(
            project,
            GenerationOperation.ReplaceText(
                relativePath = buildRelative,
                anchor = compileBlock,
                replacement = desugarBlock,
                description = "Enable core library desugaring",
            ),
            operations,
        )
    }

    private fun removeSupabaseBuildScript(
        project: VirtualProject,
        prefix: String,
        operations: MutableList<GenerationOperation>,
    ) {
        val buildRelative = "${prefix}build.gradle.kts"
        var text = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val desugarLine = "        isCoreLibraryDesugaringEnabled = true"
        if (project.containsLine(buildRelative, desugarLine)) {
            removeLine(project, buildRelative, desugarLine, "Remove core library desugaring", operations)
        } else if (text.contains("isCoreLibraryDesugaringEnabled")) {
            throw GenerationConflictException(
                "$buildRelative core library desugaring was modified; cannot safely remove Supabase.",
            )
        }
        for (fieldLine in SUPABASE_BUILD_CONFIG_FIELDS) {
            text = project.read(buildRelative)
                ?: throw GenerationConflictException("File not found: $buildRelative")
            if (project.containsLine(buildRelative, fieldLine)) {
                removeLine(project, buildRelative, fieldLine, "Remove Supabase BuildConfig field", operations)
            } else if (text.contains("SUPABASE_URL") || text.contains("SUPABASE_ANON_KEY")) {
                throw GenerationConflictException(
                    "$buildRelative Supabase BuildConfig fields were modified; cannot safely remove Supabase.",
                )
            }
        }
        text = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val helperBlock = withFileNewlines(SUPABASE_LOCAL_PROPERTY_HELPER + "\n\n", text)
        if (countOccurrences(text, helperBlock) == 1) {
            replaceUnique(project, buildRelative, helperBlock, "", "Remove local.properties helper", operations)
        } else if (text.contains("localProperty")) {
            throw GenerationConflictException(
                "$buildRelative local.properties helper was modified; cannot safely remove Supabase.",
            )
        }
        text = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val importBlock = withFileNewlines(SUPABASE_PROPERTIES_IMPORT + "\n\n", text)
        if (countOccurrences(text, importBlock) == 1) {
            replaceUnique(
                project,
                buildRelative,
                importBlock,
                "",
                "Remove Properties import for local.properties helper",
                operations,
            )
        } else if (text.contains("java.util.Properties")) {
            throw GenerationConflictException(
                "$buildRelative Properties import was modified; cannot safely remove Supabase.",
            )
        }
        text = project.read(buildRelative)
            ?: throw GenerationConflictException("File not found: $buildRelative")
        val merged = withFileNewlines(MERGED_BUILD_FEATURES_BLOCK, text)
        val compose = withFileNewlines(COMPOSE_BUILD_FEATURES_BLOCK, text)
        val xml = withFileNewlines(XML_BUILD_FEATURES_BLOCK, text)
        when {
            countOccurrences(text, merged) == 1 -> replaceUnique(
                project,
                buildRelative,
                merged,
                compose,
                "Remove buildConfig from buildFeatures",
                operations,
            )
            countOccurrences(text, xml) == 1 -> replaceUnique(
                project,
                buildRelative,
                xml,
                "",
                "Remove buildFeatures block",
                operations,
            )
            text.contains("buildConfig = true") -> throw GenerationConflictException(
                "$buildRelative buildFeatures block was modified; cannot safely remove Supabase.",
            )
        }
    }

    private fun findAndroidApplicationPluginLine(buildText: String, buildRelative: String): String {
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
                "cannot apply backend plugins.",
        )
        if (countOccurrences(buildText, line) != 1) {
            throw GenerationConflictException(
                "Ambiguous Android application plugin declaration in $buildRelative; " +
                    "cannot apply backend plugins safely.",
            )
        }
        return line
    }

    private fun requireUniqueLine(text: String, trimmedLine: String, relative: String) {
        val matches = text.lines().count { it.trim() == trimmedLine }
        if (matches == 0) {
            throw GenerationConflictException("Could not find required '$trimmedLine' anchor in $relative.")
        }
        if (matches > 1) {
            throw GenerationConflictException("Ambiguous '$trimmedLine' anchor in $relative.")
        }
    }

    private fun requireUniqueAnchor(text: String, anchor: String, relative: String) {
        if (countOccurrences(text, anchor) != 1) {
            throw GenerationConflictException("Could not uniquely locate '$anchor' in $relative.")
        }
    }

    private fun findBlockLines(
        text: String,
        headerTrimmed: String,
        relative: String,
        label: String,
    ): Pair<Int, Int> {
        val lines = text.split(newlineOf(text))
        val headers = lines.indices.filter { lines[it].trim() == headerTrimmed }
        if (headers.size != 1) {
            throw GenerationConflictException(
                "Could not find a unique $label block in $relative; cannot edit the build script safely.",
            )
        }
        val start = headers.single()
        var depth = 0
        for (index in start until lines.size) {
            val line = lines[index]
            depth += line.count { it == '{' } - line.count { it == '}' }
            if (index == start && depth <= 0) {
                throw GenerationConflictException("$label block in $relative has an unexpected form.")
            }
            if (index > start && depth == 0) {
                return start to index
            }
            if (depth < 0) {
                break
            }
        }
        throw GenerationConflictException("Could not find the end of the $label block in $relative.")
    }

    private fun newlineOf(text: String): String = if (text.contains("\r\n")) "\r\n" else "\n"

    private fun withFileNewlines(value: String, text: String): String {
        val normalized = value.replace("\r\n", "\n")
        return if (text.contains("\r\n")) normalized.replace("\n", "\r\n") else normalized
    }

    private fun firebaseProviderSource(packageName: String): String =
        """
        package $packageName.data.backend

        import com.google.firebase.auth.FirebaseAuth
        import com.google.firebase.firestore.FirebaseFirestore

        object FirebaseProvider {
            fun auth(): FirebaseAuth = FirebaseAuth.getInstance()

            fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance()
        }
        """.trimIndent() + "\n"

    private fun firebaseSampleRepositorySource(packageName: String): String =
        """
        package $packageName.data.backend

        import com.google.firebase.auth.FirebaseAuth
        import com.google.firebase.firestore.DocumentSnapshot
        import com.google.firebase.firestore.FirebaseFirestore
        import com.google.firebase.firestore.snapshots
        import kotlinx.coroutines.flow.Flow

        class FirebaseSampleRepository(
            private val auth: FirebaseAuth,
            private val firestore: FirebaseFirestore,
        ) {
            fun observeSample(id: String): Flow<DocumentSnapshot> =
                firestore.collection("sample_items").document(id).snapshots()

            fun currentUserId(): String? = auth.currentUser?.uid
        }
        """.trimIndent() + "\n"

    private fun supabaseProviderSource(packageName: String): String =
        """
        package $packageName.data.backend

        import $packageName.BuildConfig
        import io.github.jan.supabase.SupabaseClient
        import io.github.jan.supabase.auth.Auth
        import io.github.jan.supabase.createSupabaseClient
        import io.github.jan.supabase.postgrest.Postgrest

        class SupabaseProvider(
            url: String = BuildConfig.SUPABASE_URL,
            key: String = BuildConfig.SUPABASE_ANON_KEY,
        ) {
            val client: SupabaseClient = createSupabaseClient(url, key) {
                install(Auth)
                install(Postgrest)
            }
        }
        """.trimIndent() + "\n"

    private fun supabaseSampleRepositorySource(packageName: String): String =
        """
        package $packageName.data.backend

        import io.github.jan.supabase.SupabaseClient
        import io.github.jan.supabase.postgrest.from
        import io.github.jan.supabase.postgrest.postgrest
        import kotlinx.serialization.Serializable

        @Serializable
        data class SampleItem(
            val id: Long? = null,
            val name: String = "",
        )

        class SupabaseSampleRepository(private val client: SupabaseClient) {
            suspend fun listSampleItems(): List<SampleItem> =
                client.postgrest.from("sample_items").select().decodeList<SampleItem>()
        }
        """.trimIndent() + "\n"

    private fun stateManagementSpec(option: StateManagementOption): StateManagementSpec? = when (option) {
        StateManagementOption.NONE -> null
        StateManagementOption.VIEWMODEL -> StateManagementSpec(
            id = "viewmodel",
            displayName = "ViewModel/StateFlow",
            className = "AppViewModel",
            libraries = VIEWMODEL_LIBRARIES,
            relativePathInPackage = "presentation/AppViewModel.kt",
            content = ::viewModelSource,
        )
        StateManagementOption.ORBIT -> StateManagementSpec(
            id = "orbit",
            displayName = "Orbit MVI",
            className = "AppOrbitViewModel",
            libraries = listOf(
                CatalogLibrary("orbit-viewmodel", "org.orbit-mvi:orbit-viewmodel", "12.0.1"),
                CatalogLibrary("orbit-compose", "org.orbit-mvi:orbit-compose", "12.0.1"),
                LIFECYCLE_VIEWMODEL_KTX,
                KOTLINX_COROUTINES_ANDROID,
            ),
            relativePathInPackage = "presentation/AppOrbitViewModel.kt",
            content = ::orbitViewModelSource,
        )
        StateManagementOption.MOLECULE -> StateManagementSpec(
            id = "molecule",
            displayName = "Molecule",
            className = "AppPresenter",
            libraries = listOf(
                CatalogLibrary("molecule-runtime", "app.cash.molecule:molecule-runtime", "2.3.0"),
                KOTLINX_COROUTINES_ANDROID,
            ),
            relativePathInPackage = "presentation/AppPresenter.kt",
            content = ::moleculePresenterSource,
        )
        StateManagementOption.BALLAST -> StateManagementSpec(
            id = "ballast",
            displayName = "Ballast",
            className = "AppBallastViewModel",
            libraries = listOf(
                CatalogLibrary("ballast-core", "io.github.copper-leaf:ballast-core", "5.1.0"),
                LIFECYCLE_VIEWMODEL_KTX,
                KOTLINX_COROUTINES_ANDROID,
            ),
            relativePathInPackage = "presentation/AppBallastViewModel.kt",
            content = ::ballastViewModelSource,
        )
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

    private fun orbitViewModelSource(packageName: String): String =
        """
        package $packageName.presentation

        import androidx.lifecycle.ViewModel
        import kotlinx.coroutines.flow.StateFlow
        import org.orbitmvi.orbit.OrbitContainer
        import org.orbitmvi.orbit.OrbitContainerHost
        import org.orbitmvi.orbit.viewmodel.orbitContainer

        data class AppState(
            val message: String = "Ready",
        )

        class AppOrbitViewModel : ViewModel(), OrbitContainerHost<AppState, AppState, Nothing> {
            override val container: OrbitContainer<AppState, AppState, Nothing> = orbitContainer(AppState())

            val uiState: StateFlow<AppState> get() = container.stateFlow

            fun updateMessage(message: String) = intent {
                reduce { state.copy(message = message) }
            }
        }
        """.trimIndent() + "\n"

    private fun moleculePresenterSource(packageName: String): String =
        """
        package $packageName.presentation

        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.getValue
        import androidx.compose.runtime.mutableStateOf
        import androidx.compose.runtime.remember
        import androidx.compose.runtime.setValue
        import app.cash.molecule.RecompositionMode
        import app.cash.molecule.launchMolecule
        import kotlinx.coroutines.CoroutineScope
        import kotlinx.coroutines.flow.StateFlow

        data class AppUiState(
            val message: String = "Ready",
        )

        @Composable
        fun AppPresenter(): AppUiState {
            var message by remember { mutableStateOf("Ready") }
            return AppUiState(message = message)
        }

        fun CoroutineScope.launchAppPresenter(): StateFlow<AppUiState> =
            launchMolecule(mode = RecompositionMode.Immediate) {
                AppPresenter()
            }
        """.trimIndent() + "\n"

    private fun ballastViewModelSource(packageName: String): String =
        """
        package $packageName.presentation

        import com.copperleaf.ballast.BallastViewModelConfiguration
        import com.copperleaf.ballast.InputHandler
        import com.copperleaf.ballast.InputHandlerScope
        import com.copperleaf.ballast.build
        import com.copperleaf.ballast.core.AndroidViewModel
        import com.copperleaf.ballast.core.FifoInputStrategy
        import com.copperleaf.ballast.withViewModel
        import kotlinx.coroutines.flow.StateFlow

        data class AppUiState(
            val message: String = "Ready",
        )

        sealed interface AppInput {
            data class UpdateMessage(val message: String) : AppInput
        }

        class AppBallastViewModel : AndroidViewModel<AppInput, Nothing, AppUiState>(
            BallastViewModelConfiguration.Builder()
                .apply { inputStrategy = FifoInputStrategy.typed<AppInput, Nothing, AppUiState>() }
                .withViewModel(
                    initialState = AppUiState(),
                    inputHandler = AppBallastInputHandler(),
                    name = "AppBallastViewModel",
                )
                .build(),
        ) {
            val uiState: StateFlow<AppUiState> = observeStates()

            fun updateMessage(message: String) {
                trySend(AppInput.UpdateMessage(message))
            }
        }

        private class AppBallastInputHandler : InputHandler<AppInput, Nothing, AppUiState> {
            override suspend fun InputHandlerScope<AppInput, Nothing, AppUiState>.handleInput(input: AppInput) {
                when (input) {
                    is AppInput.UpdateMessage -> updateState { it.copy(message = input.message) }
                }
            }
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

    private data class StateManagementSpec(
        val id: String,
        val displayName: String,
        val className: String,
        val libraries: List<CatalogLibrary>,
        val relativePathInPackage: String,
        val content: (String) -> String,
    )

    private companion object {
        const val CATALOG_FILE = "gradle/libs.versions.toml"
        const val GOOGLE_SERVICES_IMPORT =
            "import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy"
        const val COMPILE_OPTIONS_BLOCK =
            "    compileOptions {\n" +
                "        sourceCompatibility = JavaVersion.VERSION_17\n" +
                "        targetCompatibility = JavaVersion.VERSION_17\n" +
                "    }"
        const val COMPOSE_BUILD_FEATURES_BLOCK =
            "    buildFeatures {\n" +
                "        compose = true\n" +
                "    }"
        const val MERGED_BUILD_FEATURES_BLOCK =
            "    buildFeatures {\n" +
                "        compose = true\n" +
                "        buildConfig = true\n" +
                "    }"
        const val XML_BUILD_FEATURES_BLOCK =
            "\n    buildFeatures {\n" +
                "        buildConfig = true\n" +
                "    }"

        val FIREBASE_BOM = CatalogLibrary("firebase-bom", "com.google.firebase:firebase-bom", "35.3.0")
        val FIREBASE_AUTH = CatalogLibrary("firebase-auth", "com.google.firebase:firebase-auth")
        val FIREBASE_FIRESTORE = CatalogLibrary("firebase-firestore", "com.google.firebase:firebase-firestore")
        val FIREBASE_LIBRARIES = listOf(FIREBASE_BOM, FIREBASE_AUTH, FIREBASE_FIRESTORE)
        val FIREBASE_DEPENDENCIES = listOf(
            "implementation(platform(libs.firebase.bom))",
            "implementation(libs.firebase.auth)",
            "implementation(libs.firebase.firestore)",
        )
        val GOOGLE_SERVICES_PLUGIN = CatalogPlugin("google-services", "com.google.gms.google-services", "4.6.0")

        val SUPABASE_BOM = CatalogLibrary("supabase-bom", "io.github.jan-tennert.supabase:bom", "3.8.0")
        val SUPABASE_AUTH = CatalogLibrary("supabase-auth", "io.github.jan-tennert.supabase:auth-kt")
        val SUPABASE_POSTGREST = CatalogLibrary("supabase-postgrest", "io.github.jan-tennert.supabase:postgrest-kt")
        val DESUGAR_JDK_LIBS = CatalogLibrary("desugar-jdk-libs", "com.android.tools:desugar_jdk_libs", "2.1.5")
        val KTOR_CLIENT_OKHTTP = CatalogLibrary("ktor-client-okhttp", "io.ktor:ktor-client-okhttp", "3.5.4")
        val SUPABASE_BASE_LIBRARIES = listOf(SUPABASE_BOM, SUPABASE_AUTH, SUPABASE_POSTGREST, DESUGAR_JDK_LIBS)
        val SUPABASE_LIBRARIES = SUPABASE_BASE_LIBRARIES + KTOR_CLIENT_OKHTTP
        val SUPABASE_DEPENDENCIES = listOf(
            "implementation(platform(libs.supabase.bom))",
            "implementation(libs.supabase.auth)",
            "implementation(libs.supabase.postgrest)",
            "implementation(libs.ktor.client.okhttp)",
            "coreLibraryDesugaring(libs.desugar.jdk.libs)",
        )
        val KOTLIN_SERIALIZATION_PLUGIN = CatalogPlugin(
            "kotlin-serialization",
            "org.jetbrains.kotlin.plugin.serialization",
            "2.4.10",
        )
        val GOOGLE_SERVICES_BLOCK =
            "googleServices {\n" +
                "    missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN\n" +
                "}"
        const val SUPABASE_PROPERTIES_IMPORT = "import java.util.Properties"
        val SUPABASE_LOCAL_PROPERTY_HELPER =
            "fun localProperty(name: String): String {\n" +
                "    val file = rootProject.file(\"local.properties\")\n" +
                "    if (!file.exists()) return \"\"\n" +
                "    val properties = Properties()\n" +
                "    file.inputStream().use { properties.load(it) }\n" +
                "    return properties.getProperty(name).orEmpty().trim()\n" +
                "}"
        val SUPABASE_BUILD_CONFIG_FIELDS = listOf(
            "        buildConfigField(\"String\", \"SUPABASE_URL\", \"\\\"\${localProperty(\"supabase.url\")}\\\"\")",
            "        buildConfigField(\"String\", \"SUPABASE_ANON_KEY\", \"\\\"\${localProperty(\"supabase.anonKey\")}\\\"\")",
        )
        val SUPABASE_RESERVED_TOKENS = listOf(
            "localProperty",
            "java.util.Properties",
            "SUPABASE_URL",
            "SUPABASE_ANON_KEY",
            "buildConfig = true",
            "isCoreLibraryDesugaringEnabled",
        )

        val LIFECYCLE_VIEWMODEL_KTX = CatalogLibrary(
            "lifecycle-viewmodel-ktx",
            "androidx.lifecycle:lifecycle-viewmodel-ktx",
            "2.9.4",
        )
        val KOTLINX_COROUTINES_ANDROID = CatalogLibrary(
            "kotlinx-coroutines-android",
            "org.jetbrains.kotlinx:kotlinx-coroutines-android",
            "1.10.2",
        )
        val VIEWMODEL_LIBRARIES = listOf(LIFECYCLE_VIEWMODEL_KTX, KOTLINX_COROUTINES_ANDROID)
    }
}
