package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import wendev.acli.core.application.InspectProjectService
import wendev.acli.core.domain.AndroidSdkFacts
import wendev.acli.core.domain.CatalogSnapshot
import wendev.acli.core.domain.Confidence
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.LanguageFacts
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.UiFacts
import wendev.acli.engines.project.ProjectInspectionException
import java.nio.file.Path
import java.nio.file.Paths

/** Read-only `acli inspect` command. */
class InspectCommand(private val service: InspectProjectService) : CliktCommand(name = "inspect") {

    override fun help(context: Context): String =
        "Inspect a native Android project read-only and report detected facts."

    private val path: String by argument(
        name = "path",
        help = "Project directory to inspect (defaults to the current directory)",
    ).default(".")
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val target = Paths.get(path)
        val snapshot = try {
            service.inspect(target)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to inspect $path", statusCode = 1)
        }
        if (json) {
            renderJson(target, snapshot)
        } else {
            render(target, snapshot)
        }
    }

    private fun renderJson(target: Path, snapshot: ProjectSnapshot) {
        val payload = Json.obj(
            "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
            "command" to Json.str("inspect"),
            "target" to Json.str(AutomationJson.targetPath(target)),
            "projectName" to AutomationJson.stringFact(snapshot.projectName),
            "androidProject" to AutomationJson.boolFact(snapshot.androidProject),
            "gradleWrapperVersion" to AutomationJson.stringFact(snapshot.gradleWrapperVersion),
            "agpVersion" to AutomationJson.stringFact(snapshot.agpVersion),
            "kotlinPluginVersion" to AutomationJson.stringFact(snapshot.kotlinPluginVersion),
            "versionCatalog" to AutomationJson.catalogJson(
                snapshot.versionCatalog.present,
                snapshot.versionCatalog.versions,
                snapshot.versionCatalog.libraries,
                snapshot.versionCatalog.plugins,
            ),
            "modules" to Json.arr(snapshot.modules.map { AutomationJson.inspectModuleJson(it) }),
            "diagnostics" to Json.arr(snapshot.diagnostics.map { AutomationJson.diagnosticJson(it) }),
        )
        echo(payload.render())
    }

    private fun render(target: Path, snapshot: ProjectSnapshot) {
        echo(TerminalUi.title("ACLI project inspection"))
        echo(TerminalUi.keyValue("Target", target.toAbsolutePath().normalize().toString()))
        echo(TerminalUi.rule())
        echo(TerminalUi.keyValue("Project name", snapshot.projectName.format()))
        echo(
            TerminalUi.keyValue(
                "Android project",
                snapshot.androidProject.format { if (it) "detected" else "not detected" },
            ),
        )
        echo(TerminalUi.keyValue("Gradle wrapper", snapshot.gradleWrapperVersion.format()))
        echo(TerminalUi.keyValue("Android Gradle Plugin", snapshot.agpVersion.format()))
        echo(TerminalUi.keyValue("Kotlin plugin", snapshot.kotlinPluginVersion.format()))
        echo()
        renderCatalog(snapshot.versionCatalog)
        echo()
        if (snapshot.modules.isEmpty()) {
            echo("${TerminalUi.label("Modules:")} ${TerminalUi.muted("none detected")}")
        } else {
            echo(TerminalUi.section("Modules (${snapshot.modules.size}):"))
            snapshot.modules.forEach { module ->
                renderModule(module)
            }
        }
        echo()
        renderDiagnostics(snapshot)
    }

    private fun renderDiagnostics(snapshot: ProjectSnapshot) {
        if (snapshot.diagnostics.isEmpty()) {
            echo(TerminalUi.success("Diagnostics: none"))
            return
        }
        echo(TerminalUi.section("Diagnostics (${snapshot.diagnostics.size}):"))
        snapshot.diagnostics.forEach { diagnostic ->
            val detailSuffix = diagnostic.source.detail?.let { "; $it" }.orEmpty()
            echo(
                "  ${TerminalUi.badge(diagnostic.severity)} ${TerminalUi.accent(diagnostic.code)}: " +
                    "${diagnostic.message} (source: ${diagnostic.source.path}$detailSuffix)",
            )
            diagnostic.remediation?.let { echo("    ${TerminalUi.label("remediation:")} $it") }
        }
    }

    private fun renderCatalog(catalog: CatalogSnapshot) {
        val presence = catalog.present.format { if (it) "present" else "not present" }
        echo(
            "${TerminalUi.label("Version catalog:")} ${TerminalUi.accent(presence)} " +
                TerminalUi.muted("(libraries: ${catalog.libraries.size}, plugins: ${catalog.plugins.size})"),
        )
        catalog.libraries.sortedBy { it.alias }.forEach { library ->
            echo(
                "  ${TerminalUi.muted("library")} ${TerminalUi.accent(library.alias)}: " +
                    "${library.module ?: "unknown module"}${library.version?.let { ":$it" }.orEmpty()}",
            )
        }
        catalog.plugins.sortedBy { it.alias }.forEach { plugin ->
            echo(
                "  ${TerminalUi.muted("plugin")} ${TerminalUi.accent(plugin.alias)}: " +
                    "${plugin.id ?: "unknown id"}${plugin.version?.let { ":$it" }.orEmpty()}",
            )
        }
    }

    private fun renderModule(module: ModuleSnapshot) {
        val directorySuffix = if (module.directory.isNotEmpty() && module.directory != ".") " [${module.directory}]" else ""
        echo("  ${TerminalUi.title(module.name)}${TerminalUi.muted(directorySuffix)}")
        echo(TerminalUi.keyValue("Build script", module.buildScript.format(), indent = "    "))
        echo(
            TerminalUi.keyValue(
                "Plugins",
                if (module.pluginIds.isEmpty()) "none detected" else module.pluginIds.joinToString(),
                indent = "    ",
            ),
        )
        echo(TerminalUi.keyValue("Application ID", module.applicationId.format(), indent = "    "))
        echo(TerminalUi.keyValue("Namespace", module.namespace.format(), indent = "    "))
        echo(TerminalUi.keyValue("Source languages", renderLanguages(module.languages), indent = "    "))
        echo(TerminalUi.keyValue("UI", renderUi(module.ui), indent = "    "))
        echo(TerminalUi.keyValue("Android SDK", renderAndroidSdk(module.androidSdk), indent = "    "))
        echo(TerminalUi.keyValue("Manifest", module.manifest.format(), indent = "    "))
        echo(
            TerminalUi.keyValue(
                "Dependencies",
                if (module.dependencies.isEmpty()) "none detected" else module.dependencies.size.toString(),
                indent = "    ",
            ),
        )
        module.dependencies.forEach { dependency ->
            val detectedValue = (dependency.coordinate as? Fact.Detected)?.value
            val declarationNote = if (detectedValue == dependency.declaration.trim('"', '\'')) {
                ""
            } else {
                " [declared as ${dependency.declaration}]"
            }
            echo(
                "      ${TerminalUi.accent(dependency.configuration)}: " +
                    "${dependency.coordinate.format()}$declarationNote",
            )
        }
    }

    private fun renderLanguages(languages: LanguageFacts): String =
        "Kotlin=${languages.kotlin.format { if (it) "yes" else "no" }}, " +
            "Java=${languages.java.format { if (it) "yes" else "no" }}"

    private fun renderUi(ui: UiFacts): String =
        "Compose=${ui.compose.format { if (it) "yes" else "no" }}, " +
            "XML layouts=${ui.xmlLayoutCount.format()}"

    private fun renderAndroidSdk(sdk: AndroidSdkFacts): String =
        "compileSdk=${sdk.compileSdk.format()}, minSdk=${sdk.minSdk.format()}, targetSdk=${sdk.targetSdk.format()}"

    private fun <T> Fact<T>.format(transform: (T) -> String = { it.toString() }): String = when (this) {
        is Fact.Detected -> {
            val confidenceSuffix = if (confidence == Confidence.HIGH) {
                ""
            } else {
                ", confidence: ${confidence.name.lowercase()}"
            }
            val detailSuffix = source.detail?.let { "; $it" }.orEmpty()
            "${transform(value)} (source: ${source.path}$detailSuffix$confidenceSuffix)"
        }
        is Fact.Inferred -> "inferred ${transform(value)} (source: ${source.path}; $reason)"
        is Fact.Unknown -> "unknown ($reason)"
    }
}
