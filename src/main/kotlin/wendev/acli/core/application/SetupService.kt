package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.AcliConfiguration
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.ChangePlan
import wendev.acli.core.domain.ConfigSchema
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.GenerationChange
import wendev.acli.core.domain.GenerationChangePlan
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.GenerationCreate
import wendev.acli.core.domain.GenerationUpdate
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.PlannedFile
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.GenerationOperation
import wendev.acli.engines.generator.GenerationPlanBuilder
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.StructureSetupPlanner
import wendev.acli.engines.generator.TemplateVersions
import wendev.acli.engines.project.ProjectInspectionException
import wendev.acli.engines.project.ProjectInspector
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class SetupConflictException(message: String) : RuntimeException(message)

class SetupUnsupportedException(message: String) : RuntimeException(message)

sealed interface SetupTargetState {
    data class ExistingAndroid(
        val root: Path,
        val snapshot: ProjectSnapshot,
        val configuration: AcliConfiguration?,
        val configText: String?,
        val currentSelections: AcliStructureConfig,
        val projectName: String,
        val packageName: String,
        val namespace: String,
        val applicationId: String,
        val language: ProjectLanguage,
        val ui: UiToolkit?,
        val modulePrefix: String,
    ) : SetupTargetState

    data class NewProject(val root: Path) : SetupTargetState
}

data class SetupResult(
    val target: Path,
    val mode: String,
    val result: String,
    val dryRun: Boolean,
    val currentSelections: AcliStructureConfig,
    val selections: AcliStructureConfig,
    val changes: List<String>,
    val rolledBack: Boolean,
    val failureMessage: String? = null,
    val configFile: String = "acli.yaml",
    val buildValidation: BuildValidationResult? = null,
    val guidance: List<String> = emptyList(),
)

/**
 * Orchestrates `acli setup`: target routing, guided selection planning, combined change-plan
 * application, persistence in schema-v4 `acli.yaml`, zero-secret backend guidance, optional build
 * validation, and rollback.
 */
class SetupService(
    private val inspector: ProjectInspector = ProjectInspector(),
    private val configLoader: AcliConfigLoader = AcliConfigLoader(),
    private val projectGenerator: ProjectGenerator = ProjectGenerator(),
    private val fileWriter: ProjectFileWriter = ProjectFileWriter(),
    private val planBuilder: GenerationPlanBuilder = GenerationPlanBuilder(),
    private val applier: GenerationPlanApplier = GenerationPlanApplier(),
    private val structurePlanner: StructureSetupPlanner = StructureSetupPlanner(),
    private val buildValidator: BuildValidator,
) {

    fun inspectTarget(target: Path): SetupTargetState {
        val root = target.toAbsolutePath().normalize()
        if (Files.exists(root)) {
            if (!Files.isDirectory(root)) {
                throw SetupConflictException("Target exists and is not a directory: $root")
            }
            val entries = Files.list(root).use { stream -> stream.toList() }
            if (entries.isEmpty()) {
                return SetupTargetState.NewProject(root)
            }
            val snapshot = try {
                inspector.inspect(root)
            } catch (error: ProjectInspectionException) {
                throw SetupConflictException(error.message ?: "Unable to inspect target: $root")
            }
            val android = snapshot.androidProject
            if (android !is Fact.Detected || !android.value) {
                throw SetupConflictException(
                    "Target directory is not a native Android project and is not empty: $root",
                )
            }
            return buildExistingState(root, snapshot)
        }
        return SetupTargetState.NewProject(root)
    }

    fun execute(
        target: Path,
        selections: AcliStructureConfig,
        createSpec: ProjectSpec? = null,
        dryRun: Boolean = false,
        validate: Boolean = false,
    ): SetupResult {
        var modulePrefix = NEW_PROJECT_MODULE_PREFIX
        val result = when (val state = inspectTarget(target)) {
            is SetupTargetState.ExistingAndroid -> {
                if (state.language != ProjectLanguage.KOTLIN) {
                    throw SetupUnsupportedException(
                        "Guided structure setup requires a Kotlin project; Java projects are not supported.",
                    )
                }
                if (selections.stateManagement == StateManagementOption.MOLECULE && state.ui != UiToolkit.COMPOSE) {
                    throw SetupUnsupportedException(
                        "State management 'molecule' requires a Kotlin+Compose project (Compose compiler plugin). " +
                            "Select a different state management option or migrate the project to Compose.",
                    )
                }
                modulePrefix = state.modulePrefix
                executeExisting(state, selections, dryRun, validate)
            }
            is SetupTargetState.NewProject -> executeNewProject(state, selections, createSpec, dryRun, validate)
        }
        if (result.rolledBack) {
            return result
        }
        val root = target.toAbsolutePath().normalize()
        return result.copy(guidance = backendGuidance(root, modulePrefix, selections))
    }

    private fun backendGuidance(root: Path, modulePrefix: String, selections: AcliStructureConfig): List<String> =
        when (selections.backend) {
            BackendOption.NONE -> emptyList()
            BackendOption.FIREBASE -> {
                val path = "${modulePrefix}google-services.json"
                if (Files.isRegularFile(root.resolve(path))) {
                    emptyList()
                } else {
                    listOf(
                        "Firebase selected: add your Firebase console google-services.json to $path. " +
                            "The build compiles without it via the WARN strategy, but Firebase services need it at runtime.",
                    )
                }
            }
            BackendOption.SUPABASE -> {
                val missing = missingSupabaseProperties(root.resolve("local.properties"))
                if (missing.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        "Supabase selected: add ${missing.joinToString(" and ")} to gitignored local.properties. " +
                            "Empty BuildConfig values compile, but Supabase fails at runtime until both keys are set.",
                    )
                }
            }
        }

    private fun missingSupabaseProperties(file: Path): List<String> {
        val keys = listOf("supabase.url", "supabase.anonKey")
        if (!Files.isRegularFile(file)) {
            return keys
        }
        val properties = try {
            java.util.Properties().also { loaded ->
                Files.newInputStream(file).use { loaded.load(it) }
            }
        } catch (error: IOException) {
            return keys
        }
        return keys.filter { properties.getProperty(it).isNullOrBlank() }
    }

    private fun buildExistingState(root: Path, snapshot: ProjectSnapshot): SetupTargetState.ExistingAndroid {
        val configuration: AcliConfiguration?
        val configText: String?
        when (val loaded = configLoader.loadFile(root.resolve(CONFIG_FILE_NAME))) {
            is ConfigLoadResult.Missing -> {
                configuration = null
                configText = null
            }
            is ConfigLoadResult.Invalid -> throw SetupConflictException(
                "acli.yaml is invalid and cannot be used for setup: " +
                    loaded.errors.joinToString("; ") { it.message } + ".",
            )
            is ConfigLoadResult.Valid -> {
                if (loaded.configuration.version < ConfigSchema.CURRENT_VERSION) {
                    throw SetupConflictException(
                        "acli.yaml schema version ${loaded.configuration.version} must be migrated to version " +
                            "${ConfigSchema.CURRENT_VERSION} before setup; run `acli migrate $root`.",
                    )
                }
                configuration = loaded.configuration
                configText = try {
                    Files.readString(root.resolve(CONFIG_FILE_NAME))
                } catch (error: IOException) {
                    throw SetupConflictException("Could not read acli.yaml: ${error.message}")
                }
            }
        }
        val primaryModule = primaryModule(snapshot)
            ?: throw SetupConflictException("No module was detected in the target project.")
        val packageName = (primaryModule.namespace as? Fact.Detected)?.value
            ?: (primaryModule.applicationId as? Fact.Detected)?.value
            ?: configuration?.project?.packageName
            ?: throw SetupConflictException("Could not determine project package/namespace.")
        val namespace = (primaryModule.namespace as? Fact.Detected)?.value
            ?: configuration?.project?.namespace
            ?: packageName
        val applicationId = (primaryModule.applicationId as? Fact.Detected)?.value
            ?: configuration?.project?.applicationId
            ?: packageName
        val projectName = (snapshot.projectName as? Fact.Detected)?.value
            ?: configuration?.project?.name
            ?: throw SetupConflictException("Could not determine project name.")
        val language = resolveLanguage(snapshot, configuration)
        val ui = resolveUiOrNull(snapshot, configuration)
        val modulePrefix = if (primaryModule.directory.isEmpty() || primaryModule.directory == ".") {
            ""
        } else {
            "${primaryModule.directory}/"
        }
        return SetupTargetState.ExistingAndroid(
            root = root,
            snapshot = snapshot,
            configuration = configuration,
            configText = configText,
            currentSelections = configuration?.structure ?: AcliStructureConfig(),
            projectName = projectName,
            packageName = packageName,
            namespace = namespace,
            applicationId = applicationId,
            language = language,
            ui = ui,
            modulePrefix = modulePrefix,
        )
    }

    private fun executeExisting(
        state: SetupTargetState.ExistingAndroid,
        selections: AcliStructureConfig,
        dryRun: Boolean,
        validate: Boolean,
    ): SetupResult {
        val operations = mutableListOf<GenerationOperation>()
        operations.addAll(
            structurePlanner.plan(
                root = state.root,
                modulePrefix = state.modulePrefix,
                packageName = state.packageName,
                ui = state.ui,
                current = state.currentSelections,
                target = selections,
            ),
        )
        val configText = state.configText
        if (configText == null) {
            operations.add(
                GenerationOperation.CreateFile(
                    relativePath = CONFIG_FILE_NAME,
                    content = renderConfiguration(state, selections),
                    description = "Create acli.yaml with schema version ${ConfigSchema.CURRENT_VERSION}",
                ),
            )
        } else {
            operations.addAll(
                structureConfigUpdateOperations(configText, state.currentSelections, selections),
            )
        }
        val plan = planBuilder.build(state.root, operations)
        return executeExistingPlan(state, selections, plan, dryRun, validate)
    }

    private fun executeExistingPlan(
        state: SetupTargetState.ExistingAndroid,
        selections: AcliStructureConfig,
        plan: GenerationChangePlan,
        dryRun: Boolean,
        validate: Boolean,
    ): SetupResult {
        val changes = plan.preview()
        if (plan.changes.isEmpty()) {
            return SetupResult(
                target = state.root,
                mode = MODE_RECONFIGURE,
                result = RESULT_NO_OP,
                dryRun = dryRun,
                currentSelections = state.currentSelections,
                selections = selections,
                changes = emptyList(),
                rolledBack = false,
                buildValidation = if (validate) {
                    BuildValidationResult.notRun("No changes were applied; build validation was skipped.")
                } else {
                    null
                },
            )
        }
        if (dryRun) {
            return SetupResult(
                target = state.root,
                mode = MODE_RECONFIGURE,
                result = RESULT_DRY_RUN,
                dryRun = true,
                currentSelections = state.currentSelections,
                selections = selections,
                changes = changes,
                rolledBack = false,
                buildValidation = if (validate) {
                    BuildValidationResult.notRun("Dry run: no files were written, so build validation was skipped.")
                } else {
                    null
                },
            )
        }
        try {
            applier.apply(state.root, plan)
        } catch (error: IOException) {
            throw SetupConflictException("Could not apply setup changes: ${error.message}")
        }
        if (!validate) {
            return SetupResult(
                target = state.root,
                mode = MODE_RECONFIGURE,
                result = RESULT_APPLIED,
                dryRun = false,
                currentSelections = state.currentSelections,
                selections = selections,
                changes = changes,
                rolledBack = false,
            )
        }
        val validation = buildValidator.validate(state.root)
        if (validation.status == BuildValidationStatus.FAILED) {
            try {
                applier.restore(state.root, plan)
            } catch (error: Exception) {
                throw SetupConflictException(
                    "Build validation failed and setup changes could not be rolled back: ${error.message}",
                )
            }
            return SetupResult(
                target = state.root,
                mode = MODE_RECONFIGURE,
                result = RESULT_ROLLED_BACK,
                dryRun = false,
                currentSelections = state.currentSelections,
                selections = selections,
                changes = changes,
                rolledBack = true,
                failureMessage = "Build validation failed; setup changes were restored.",
                buildValidation = validation,
            )
        }
        return SetupResult(
            target = state.root,
            mode = MODE_RECONFIGURE,
            result = RESULT_APPLIED,
            dryRun = false,
            currentSelections = state.currentSelections,
            selections = selections,
            changes = changes,
            rolledBack = false,
            buildValidation = validation,
        )
    }

    private fun executeNewProject(
        state: SetupTargetState.NewProject,
        selections: AcliStructureConfig,
        createSpec: ProjectSpec?,
        dryRun: Boolean,
        validate: Boolean,
    ): SetupResult {
        if (createSpec == null) {
            throw SetupUnsupportedException(
                "New project setup requires --name, --package, --language, and --ui.",
            )
        }
        val spec = validateCreateSpec(createSpec)
        if (spec.language == ProjectLanguage.JAVA) {
            if (spec.ui == UiToolkit.COMPOSE) {
                throw SetupUnsupportedException(
                    "Java with Jetpack Compose is not supported. Choose Kotlin with Compose, or use XML Views.",
                )
            }
            if (selections != AcliStructureConfig()) {
                throw SetupUnsupportedException(
                    "Structure options require a Kotlin project; Java projects support only 'none' selections.",
                )
            }
        }
        if (selections.stateManagement == StateManagementOption.MOLECULE && spec.ui != UiToolkit.COMPOSE) {
            throw SetupUnsupportedException(
                "State management 'molecule' requires a Kotlin+Compose project (Compose compiler plugin). " +
                    "Choose --ui compose or select a different state management option.",
            )
        }
        if (Files.exists(state.root)) {
            val entries = Files.list(state.root).use { stream -> stream.toList() }
            if (entries.isNotEmpty()) {
                throw SetupConflictException("Target directory is not empty: ${state.root}")
            }
        }
        val tempRoot = Files.createTempDirectory("acli-setup-plan-")
        try {
            val basePlan = projectGenerator.generate(spec)
            for (file in basePlan.files) {
                val destination = tempRoot.resolve(file.relativePath)
                Files.createDirectories(destination.parent)
                Files.write(destination, file.content)
            }
            val tempState = inspectTarget(tempRoot) as? SetupTargetState.ExistingAndroid
                ?: throw SetupConflictException("Could not inspect generated project template.")
            val operations = mutableListOf<GenerationOperation>()
            operations.addAll(
                structurePlanner.plan(
                    root = tempRoot,
                    modulePrefix = tempState.modulePrefix,
                    packageName = tempState.packageName,
                    ui = tempState.ui,
                    current = tempState.currentSelections,
                    target = selections,
                ),
            )
            operations.add(
                GenerationOperation.CreateFile(
                    relativePath = CONFIG_FILE_NAME,
                    content = renderConfiguration(tempState, selections),
                    description = "Create acli.yaml with schema version ${ConfigSchema.CURRENT_VERSION}",
                ),
            )
            val tempPlan = planBuilder.build(tempRoot, operations)
            if (tempPlan.changes.isNotEmpty()) {
                applier.apply(tempRoot, tempPlan)
            }
            val finalFiles = collectFiles(tempRoot)
            val previewPlan = GenerationChangePlan(
                finalFiles.map { file ->
                    GenerationCreate(file.relativePath, file.content, "Add generated project file")
                },
            )
            val changes = previewPlan.preview()
            if (dryRun) {
                return SetupResult(
                    target = state.root,
                    mode = MODE_CREATE,
                    result = RESULT_DRY_RUN,
                    dryRun = true,
                    currentSelections = AcliStructureConfig(),
                    selections = selections,
                    changes = changes,
                    rolledBack = false,
                    buildValidation = if (validate) {
                        BuildValidationResult.notRun("Dry run: no files were written, so build validation was skipped.")
                    } else {
                        null
                    },
                )
            }
            val target = state.root
            try {
                fileWriter.apply(target, ChangePlan(finalFiles))
            } catch (error: Exception) {
                throw SetupConflictException(error.message ?: "Could not create project: $target")
            }
            if (!validate) {
                return SetupResult(
                    target = target,
                    mode = MODE_CREATE,
                    result = RESULT_APPLIED,
                    dryRun = false,
                    currentSelections = AcliStructureConfig(),
                    selections = selections,
                    changes = changes,
                    rolledBack = false,
                )
            }
            val validation = buildValidator.validate(target)
            if (validation.status == BuildValidationStatus.FAILED) {
                deleteCreatedFiles(target, finalFiles)
                return SetupResult(
                    target = target,
                    mode = MODE_CREATE,
                    result = RESULT_ROLLED_BACK,
                    dryRun = false,
                    currentSelections = AcliStructureConfig(),
                    selections = selections,
                    changes = changes,
                    rolledBack = true,
                    failureMessage = "Build validation failed; created project files were removed.",
                    buildValidation = validation,
                )
            }
            return SetupResult(
                target = target,
                mode = MODE_CREATE,
                result = RESULT_APPLIED,
                dryRun = false,
                currentSelections = AcliStructureConfig(),
                selections = selections,
                changes = changes,
                rolledBack = false,
                buildValidation = validation,
            )
        } finally {
            deleteRecursively(tempRoot)
        }
    }

    private fun collectFiles(root: Path): List<PlannedFile> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .map { file ->
                    PlannedFile(
                        relativePath = root.relativize(file).toString().replace('\\', '/'),
                        content = Files.readAllBytes(file),
                    )
                }
                .sorted(compareBy { it.relativePath })
                .toList()
        }

    private fun deleteCreatedFiles(target: Path, files: List<PlannedFile>) {
        for (file in files) {
            runCatching { Files.deleteIfExists(target.resolve(file.relativePath)) }
        }
        // Best-effort cleanup of now-empty directories under the target, deepest first.
        runCatching {
            Files.walk(target).use { stream ->
                stream.filter { Files.isDirectory(it) }
                    .sorted(Comparator.reverseOrder())
                    .forEach { directory ->
                        if (directory != target) {
                            runCatching {
                                val empty = Files.list(directory).use { it.findAny().isEmpty }
                                if (empty) Files.deleteIfExists(directory)
                            }
                        }
                    }
            }
        }
    }

    private fun structureConfigUpdateOperations(
        configText: String,
        current: AcliStructureConfig,
        target: AcliStructureConfig,
    ): List<GenerationOperation> {
        val updates = listOf(
            Triple("database", current.database.id, target.database.id),
            Triple("networking", current.networking.id, target.networking.id),
            Triple("di", current.di.id, target.di.id),
            Triple("stateManagement", current.stateManagement.id, target.stateManagement.id),
            Triple("backend", current.backend.id, target.backend.id),
        ).filter { it.second != it.third }
        if (updates.isEmpty()) {
            return emptyList()
        }
        val operations = mutableListOf<GenerationOperation>()
        val lines = configText.split("\n")
        val sectionIndex = lines.indexOfFirst { it.removeSuffix("\r").trim() == "structure:" }
        if (sectionIndex < 0) {
            throw SetupConflictException("acli.yaml is missing the required 'structure' section.")
        }
        for ((key, oldValue, newValue) in updates) {
            var matchIndex = -1
            var index = sectionIndex + 1
            while (index < lines.size) {
                val content = lines[index].removeSuffix("\r")
                val trimmed = content.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    index++
                    continue
                }
                val indent = content.indexOfFirst { it != ' ' }.let { if (it == -1) content.length else it }
                if (indent == 0) {
                    break
                }
                val colon = content.indexOf(':')
                if (colon > 0 && content.substring(0, colon).trim() == key) {
                    if (matchIndex >= 0) {
                        throw SetupConflictException("acli.yaml structure field '$key' appears more than once.")
                    }
                    matchIndex = index
                }
                index++
            }
            if (matchIndex < 0) {
                throw SetupConflictException("acli.yaml is missing structure.$key.")
            }
            val rawLine = lines[matchIndex]
            val hasCr = rawLine.endsWith("\r")
            val content = if (hasCr) rawLine.dropLast(1) else rawLine
            val colon = content.indexOf(':')
            val commentStart = findCommentStart(content)
            val valueAreaEnd = commentStart ?: content.length
            val segment = content.substring(colon + 1, valueAreaEnd)
            val leading = segment.takeWhile { it == ' ' }.length
            val trailing = segment.takeLastWhile { it == ' ' }.length
            val valueStart = colon + 1 + leading
            val valueEnd = valueAreaEnd - trailing
            val oldLine = content
            val newLine = content.substring(0, valueStart) + newValue + content.substring(valueEnd)
            val occurrences = countOccurrences(configText, oldLine)
            if (occurrences != 1) {
                throw SetupConflictException(
                    "Could not uniquely locate structure.$key line in acli.yaml (found $occurrences matches).",
                )
            }
            operations.add(
                GenerationOperation.ReplaceText(
                    relativePath = CONFIG_FILE_NAME,
                    anchor = oldLine,
                    replacement = newLine,
                    description = "Update acli.yaml structure.$key to $newValue",
                ),
            )
        }
        return operations
    }

    private fun findCommentStart(line: String): Int? {
        var quote: Char? = null
        var index = 0
        while (index < line.length) {
            val char = line[index]
            if (quote != null) {
                if (quote == '"' && char == '\\') {
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
            } else if (char == '"' || char == '\'') {
                quote = char
            } else if (char == '#' && (index == 0 || line[index - 1].isWhitespace())) {
                return index
            }
            index++
        }
        return null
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

    private fun renderConfiguration(state: SetupTargetState.ExistingAndroid, structure: AcliStructureConfig): String = buildString {
        appendLine("# ACLI project configuration.")
        appendLine("version: ${ConfigSchema.CURRENT_VERSION}")
        appendLine()
        appendLine("project:")
        appendLine("  name: ${yamlString(state.projectName)}")
        appendLine("  package: ${yamlString(state.packageName)}")
        appendLine("  namespace: ${yamlString(state.namespace)}")
        appendLine("  applicationId: ${yamlString(state.applicationId)}")
        appendLine("  language: ${state.language.name.lowercase()}")
        appendLine("  ui: ${(state.ui ?: UiToolkit.XML).name.lowercase()}")
        val buildValues = listOfNotNull(
            detectedVersion(state.snapshot.gradleWrapperVersion)?.let { "gradle" to it },
            detectedVersion(state.snapshot.agpVersion)?.let { "agp" to it },
            detectedVersion(state.snapshot.kotlinPluginVersion)?.let { "kotlin" to it },
        )
        if (buildValues.isNotEmpty()) {
            appendLine()
            appendLine("build:")
            buildValues.forEach { (key, value) -> appendLine("  $key: ${yamlString(value)}") }
        }
        val primaryModule = primaryModule(state.snapshot)
        val androidValues = listOfNotNull(
            detectedInt(primaryModule?.androidSdk?.compileSdk)?.let { "compileSdk" to it },
            detectedInt(primaryModule?.androidSdk?.minSdk)?.let { "minSdk" to it },
            detectedInt(primaryModule?.androidSdk?.targetSdk)?.let { "targetSdk" to it },
        )
        if (androidValues.isNotEmpty()) {
            appendLine()
            appendLine("android:")
            androidValues.forEach { (key, value) -> appendLine("  $key: $value") }
        }
        appendLine()
        appendLine("structure:")
        appendLine("  database: ${structure.database.id}")
        appendLine("  networking: ${structure.networking.id}")
        appendLine("  di: ${structure.di.id}")
        appendLine("  stateManagement: ${structure.stateManagement.id}")
        appendLine("  backend: ${structure.backend.id}")
        appendLine()
        appendLine("templates:")
        appendLine("  set: default")
        appendLine()
        appendLine("generation:")
        appendLine("  tests: true")
    }

    private fun validateCreateSpec(spec: ProjectSpec): ProjectSpec {
        val projectName = ProjectValidation.requireValidProjectName(spec.projectName)
        val packageName = ProjectValidation.requireValidPackageName(spec.packageName)
        val applicationId = ProjectValidation.requireValidApplicationId(spec.applicationId)
        return spec.copy(
            projectName = projectName,
            packageName = packageName,
            applicationId = applicationId,
        )
    }

    private fun primaryModule(snapshot: ProjectSnapshot): ModuleSnapshot? =
        snapshot.modules.firstOrNull { it.applicationId is Fact.Detected }
            ?: snapshot.modules.firstOrNull { it.namespace is Fact.Detected }
            ?: snapshot.modules.firstOrNull()

    private fun resolveLanguage(snapshot: ProjectSnapshot, configuration: AcliConfiguration?): ProjectLanguage {
        if (snapshot.modules.any { it.languages.kotlin is Fact.Detected && it.languages.kotlin.value }) {
            return ProjectLanguage.KOTLIN
        }
        if (snapshot.modules.any { it.languages.java is Fact.Detected && it.languages.java.value }) {
            return ProjectLanguage.JAVA
        }
        return configuration?.project?.language
            ?: throw SetupConflictException("Could not determine project language from sources.")
    }

    private fun resolveUiOrNull(snapshot: ProjectSnapshot, configuration: AcliConfiguration?): UiToolkit? {
        if (snapshot.modules.any { it.ui.compose is Fact.Detected && it.ui.compose.value }) {
            return UiToolkit.COMPOSE
        }
        val xmlLayouts = snapshot.modules.sumOf { module ->
            ((module.ui.xmlLayoutCount as? Fact.Detected)?.value ?: 0)
        }
        if (xmlLayouts > 0) {
            return UiToolkit.XML
        }
        return configuration?.project?.ui
    }

    private fun detectedVersion(fact: Fact<String>): String? =
        (fact as? Fact.Detected)?.value?.takeIf { VERSION_REGEX.matches(it) }

    private fun detectedInt(fact: Fact<Int>?): Int? = (fact as? Fact.Detected)?.value

    private fun yamlString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) {
            return
        }
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
        const val MODE_RECONFIGURE = "reconfigure"
        const val MODE_CREATE = "create"
        const val RESULT_APPLIED = "applied"
        const val RESULT_DRY_RUN = "dry-run"
        const val RESULT_NO_OP = "no-op"
        const val RESULT_ROLLED_BACK = "rolled-back"
        const val NEW_PROJECT_MODULE_PREFIX = "app/"
        val VERSION_REGEX = Regex("""^[A-Za-z0-9][A-Za-z0-9._+-]*$""")
    }
}
