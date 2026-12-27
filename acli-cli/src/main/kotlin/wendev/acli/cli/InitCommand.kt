package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import wendev.acli.core.application.ConfigurationConflictException
import wendev.acli.core.application.InitOverrides
import wendev.acli.core.application.InitProjectRequest
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.application.InvalidProjectRequestException
import wendev.acli.core.application.UnsupportedProjectException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.UiToolkit
import java.nio.file.Paths

/** `acli init` — create `acli.yaml` in an existing native Android project. */
class InitCommand(private val service: InitProjectService) : CliktCommand(name = "init") {

    override fun help(context: Context): String =
        "Initialize ACLI project configuration (acli.yaml) in an existing Android project."

    private val path: String by argument(
        name = "path",
        help = "Project directory to initialize (defaults to the current directory)",
    ).default(".")
    private val name by option("--name", help = "Override the project name")
    private val packageName by option("--package", help = "Override the base package/namespace")
    private val applicationId by option("--application-id", help = "Override the Android application ID")
    private val language by option("--language", help = "Override the project language: kotlin or java")
        .choice("kotlin", "java")
    private val ui by option("--ui", help = "Override the UI toolkit: compose or xml")
        .choice("compose", "xml")
    private val force by option("--force", help = "Overwrite an existing acli.yaml").flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val request = InitProjectRequest(
            targetDirectory = Paths.get(path),
            overrides = InitOverrides(
                projectName = name,
                packageName = packageName,
                applicationId = applicationId,
                language = language?.let { if (it == "kotlin") ProjectLanguage.KOTLIN else ProjectLanguage.JAVA },
                ui = ui?.let { if (it == "compose") UiToolkit.COMPOSE else UiToolkit.XML },
            ),
            force = force,
        )
        val result = try {
            service.initialize(request)
        } catch (error: InvalidProjectRequestException) {
            throw CliktError(error.message ?: "Invalid project request", statusCode = 2)
        } catch (error: UnsupportedProjectException) {
            throw CliktError(error.message ?: "Unsupported project", statusCode = 1)
        } catch (error: ConfigurationConflictException) {
            throw CliktError(error.message ?: "acli.yaml already exists", statusCode = 1)
        }

        if (json) {
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("init"),
                    "target" to Json.str(AutomationJson.targetPath(result.targetDirectory)),
                    "configFile" to Json.str("acli.yaml"),
                    "overwritten" to Json.bool(result.overwritten),
                    "content" to Json.str(result.content),
                ).render(),
            )
            return
        }
        echo(TerminalUi.title("ACLI project configuration"))
        echo(TerminalUi.rule())
        if (result.overwritten) {
            echo("${TerminalUi.success("Overwrote ACLI project configuration:")} ${result.configFile}")
        } else {
            echo("${TerminalUi.success("Created ACLI project configuration:")} ${result.configFile}")
        }
        echo(result.content.trimEnd())
    }
}
