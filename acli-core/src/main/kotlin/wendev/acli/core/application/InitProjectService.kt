package wendev.acli.core.application

import wendev.acli.core.common.FileConflictException
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ConfigSchema
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.project.ProjectInspectionException
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path

class UnsupportedProjectException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class ConfigurationConflictException(val path: String) :
    RuntimeException("acli.yaml already exists at $path; pass --force to overwrite it.")

data class InitOverrides(
    val projectName: String? = null,
    val packageName: String? = null,
    val applicationId: String? = null,
    val language: ProjectLanguage? = null,
    val ui: UiToolkit? = null,
)

data class InitProjectRequest(
    val targetDirectory: Path,
    val overrides: InitOverrides = InitOverrides(),
    val force: Boolean = false,
)

data class InitProjectResult(
    val targetDirectory: Path,
    val configFile: Path,
    val content: String,
    val overwritten: Boolean,
)

/** Creates `acli.yaml` for an existing Android project from read-only inspection facts. */
class InitProjectService(
    private val inspector: ProjectInspector,
    private val fileWriter: ProjectFileWriter,
) {

    fun initialize(request: InitProjectRequest): InitProjectResult {
        val root = request.targetDirectory.toAbsolutePath().normalize()
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw UnsupportedProjectException(
                "Target directory does not exist or is not a readable directory: ${request.targetDirectory}",
            )
        }
        val snapshot = try {
            inspector.inspect(root)
        } catch (error: ProjectInspectionException) {
            throw UnsupportedProjectException(error.message ?: "Unable to inspect target project", error)
        }

        val android = snapshot.androidProject
        if (android !is Fact.Detected || !android.value) {
            val reason = when (android) {
                is Fact.Detected -> "no Android Gradle Plugin declaration was found"
                is Fact.Unknown -> android.reason
                is Fact.Inferred -> "Android project detection is inferred only"
            }
            throw UnsupportedProjectException("Target is not a recognized native Android project: $reason")
        }

        val configFile = root.resolve(CONFIG_FILE_NAME)
        val existed = Files.exists(configFile)
        if (existed && !request.force) {
            throw ConfigurationConflictException(CONFIG_FILE_NAME)
        }

        val primaryModule = snapshot.modules.firstOrNull { it.applicationId is Fact.Detected }
            ?: snapshot.modules.firstOrNull { it.namespace is Fact.Detected }
            ?: snapshot.modules.firstOrNull()

        val projectName = resolveProjectName(snapshot, request.overrides)
        val packageName = resolvePackageName(primaryModule?.namespace, primaryModule?.applicationId, request.overrides)
        val namespace = resolveNamespace(primaryModule?.namespace, packageName)
        val applicationId = resolveApplicationId(primaryModule?.applicationId, packageName, request.overrides)
        val language = resolveLanguage(snapshot, request.overrides)
        val ui = resolveUi(snapshot, request.overrides)

        val content = renderConfiguration(
            snapshot = snapshot,
            primaryModuleSdk = primaryModule,
            projectName = projectName,
            packageName = packageName,
            namespace = namespace,
            applicationId = applicationId,
            language = language,
            ui = ui,
        )

        try {
            fileWriter.writeFile(
                targetRoot = root,
                relativePath = CONFIG_FILE_NAME,
                content = content.toByteArray(Charsets.UTF_8),
                overwrite = request.force,
            )
        } catch (error: FileConflictException) {
            throw ConfigurationConflictException(CONFIG_FILE_NAME)
        }

        return InitProjectResult(
            targetDirectory = root,
            configFile = configFile,
            content = content,
            overwritten = existed && request.force,
        )
    }

    private fun resolveProjectName(snapshot: ProjectSnapshot, overrides: InitOverrides): String {
        overrides.projectName?.let { return ProjectValidation.requireValidProjectName(it) }
        val detected = snapshot.projectName
        if (detected is Fact.Detected) {
            return ProjectValidation.requireValidProjectName(detected.value)
        }
        val reason = (detected as? Fact.Unknown)?.reason ?: "not detected"
        throw UnsupportedProjectException("Could not determine project name ($reason); pass --name <name>.")
    }

    private fun resolvePackageName(
        namespace: Fact<String>?,
        applicationId: Fact<String>?,
        overrides: InitOverrides,
    ): String {
        overrides.packageName?.let { return ProjectValidation.requireValidPackageName(it) }
        val detected = (namespace as? Fact.Detected)?.value ?: (applicationId as? Fact.Detected)?.value
        if (detected != null) {
            return ProjectValidation.requireValidPackageName(detected)
        }
        throw UnsupportedProjectException("Could not determine project package/namespace; pass --package <package>.")
    }

    private fun resolveNamespace(detectedNamespace: Fact<String>?, packageName: String): String {
        val detected = (detectedNamespace as? Fact.Detected)?.value
        if (detected != null) {
            return ProjectValidation.requireValidPackageName(detected)
        }
        return packageName
    }

    private fun resolveApplicationId(
        detectedApplicationId: Fact<String>?,
        packageName: String,
        overrides: InitOverrides,
    ): String {
        overrides.applicationId?.let { return ProjectValidation.requireValidApplicationId(it) }
        val detected = (detectedApplicationId as? Fact.Detected)?.value ?: packageName
        return ProjectValidation.requireValidApplicationId(detected)
    }

    private fun resolveLanguage(snapshot: ProjectSnapshot, overrides: InitOverrides): ProjectLanguage {
        overrides.language?.let { return it }
        if (snapshot.modules.any { it.languages.kotlin is Fact.Detected && it.languages.kotlin.value }) {
            return ProjectLanguage.KOTLIN
        }
        if (snapshot.modules.any { it.languages.java is Fact.Detected && it.languages.java.value }) {
            return ProjectLanguage.JAVA
        }
        throw UnsupportedProjectException("Could not determine project language from sources; pass --language <kotlin|java>.")
    }

    private fun resolveUi(snapshot: ProjectSnapshot, overrides: InitOverrides): UiToolkit {
        overrides.ui?.let { return it }
        if (snapshot.modules.any { it.ui.compose is Fact.Detected && it.ui.compose.value }) {
            return UiToolkit.COMPOSE
        }
        val xmlLayouts = snapshot.modules.sumOf { module ->
            ((module.ui.xmlLayoutCount as? Fact.Detected)?.value ?: 0)
        }
        if (xmlLayouts > 0) {
            return UiToolkit.XML
        }
        throw UnsupportedProjectException("Could not determine UI toolkit from Compose or XML layout signals; pass --ui <compose|xml>.")
    }

    private fun renderConfiguration(
        snapshot: ProjectSnapshot,
        primaryModuleSdk: wendev.acli.core.domain.ModuleSnapshot?,
        projectName: String,
        packageName: String,
        namespace: String,
        applicationId: String,
        language: ProjectLanguage,
        ui: UiToolkit,
    ): String = buildString {
        appendLine("# ACLI project configuration.")
        appendLine("version: ${ConfigSchema.CURRENT_VERSION}")
        appendLine()
        appendLine("project:")
        appendLine("  name: ${yamlString(projectName)}")
        appendLine("  package: ${yamlString(packageName)}")
        appendLine("  namespace: ${yamlString(namespace)}")
        appendLine("  applicationId: ${yamlString(applicationId)}")
        appendLine("  language: ${language.name.lowercase()}")
        appendLine("  ui: ${ui.name.lowercase()}")

        val buildValues = listOfNotNull(
            detectedVersion(snapshot.gradleWrapperVersion)?.let { "gradle" to it },
            detectedVersion(snapshot.agpVersion)?.let { "agp" to it },
            detectedVersion(snapshot.kotlinPluginVersion)?.let { "kotlin" to it },
        )
        if (buildValues.isNotEmpty()) {
            appendLine()
            appendLine("build:")
            buildValues.forEach { (key, value) -> appendLine("  $key: ${yamlString(value)}") }
        }

        val androidValues = listOfNotNull(
            detectedInt(primaryModuleSdk?.androidSdk?.compileSdk)?.let { "compileSdk" to it },
            detectedInt(primaryModuleSdk?.androidSdk?.minSdk)?.let { "minSdk" to it },
            detectedInt(primaryModuleSdk?.androidSdk?.targetSdk)?.let { "targetSdk" to it },
        )
        if (androidValues.isNotEmpty()) {
            appendLine()
            appendLine("android:")
            androidValues.forEach { (key, value) -> appendLine("  $key: $value") }
        }

        appendLine()
        appendLine("structure:")
        appendLine("  database: none")
        appendLine("  networking: none")
        appendLine("  di: none")
        appendLine("  stateManagement: none")
        appendLine("  backend: none")

        appendLine()
        appendLine("templates:")
        appendLine("  set: default")
        appendLine()
        appendLine("generation:")
        appendLine("  tests: true")
    }

    private fun detectedVersion(fact: Fact<String>): String? =
        (fact as? Fact.Detected)?.value?.takeIf { VERSION_REGEX.matches(it) }

    private fun detectedInt(fact: Fact<Int>?): Int? = (fact as? Fact.Detected)?.value

    private fun yamlString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
        val VERSION_REGEX = Regex("""^[A-Za-z0-9][A-Za-z0-9._+-]*$""")
    }
}
