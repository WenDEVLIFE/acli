package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.InvalidProjectRequestException
import wendev.acli.core.application.TargetConflictException
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import java.nio.file.Paths

/** `acli create` — create a new native Android project from maintained templates. */
class CreateCommand(private val service: CreateProjectService) : CliktCommand(name = "create") {

    override fun help(context: Context): String =
        "Create a new native Android project from maintained templates."

    private val directory by argument(
        name = "directory",
        help = "Target directory for the new project",
    )
    private val name by option("--name", help = "Human-readable project name").required()
    private val packageName by option(
        "--package",
        help = "Base package and namespace (for example com.example.app)",
    ).required()
    private val applicationId by option(
        "--application-id",
        help = "Android application ID (defaults to --package)",
    )
    private val language by option("--language", help = "Project language: kotlin or java")
        .choice("kotlin", "java")
        .required()
    private val ui by option("--ui", help = "UI toolkit: compose or xml")
        .choice("compose", "xml")
        .required()
    private val dryRun by option("--dry-run", help = "Show planned files without writing").flag()
    private val validate by option(
        "--validate",
        help = "Build and test the generated project with its own Gradle wrapper (requires Android SDK)",
    ).flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val spec = ProjectSpec(
            projectName = name,
            packageName = packageName,
            applicationId = applicationId ?: packageName,
            language = if (language == "kotlin") ProjectLanguage.KOTLIN else ProjectLanguage.JAVA,
            ui = if (ui == "compose") UiToolkit.COMPOSE else UiToolkit.XML,
        )
        val result = try {
            service.create(CreateProjectRequest(Paths.get(directory), spec, dryRun, validate))
        } catch (error: InvalidProjectRequestException) {
            throw CliktError(error.message ?: "Invalid project request", statusCode = 2)
        } catch (error: TargetConflictException) {
            throw CliktError(error.message ?: "Target directory conflict", statusCode = 1)
        }

        if (json) {
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("create"),
                    "target" to Json.str(AutomationJson.targetPath(result.targetDirectory)),
                    "result" to Json.str(if (result.dryRun) "dry-run" else "created"),
                    "dryRun" to Json.bool(result.dryRun),
                    "files" to Json.arr(result.files.map { Json.str(it) }),
                    "buildValidation" to AutomationJson.buildValidationJson(result.buildValidation),
                ).render(),
            )
        } else {
            echo(TerminalUi.title("ACLI project creation"))
            echo(TerminalUi.rule())
            if (result.dryRun) {
                echo(
                    "${TerminalUi.warning("Dry run:")} ${result.files.size} file(s) would be created in " +
                        result.targetDirectory,
                )
            } else {
                echo("${TerminalUi.success("Created project in")} ${result.targetDirectory}")
                echo(TerminalUi.section("Files (${result.files.size}):"))
            }
            result.files.forEach { path -> echo("  ${TerminalUi.accent(path)}") }

            val validation = result.buildValidation
            if (validation != null) {
                echo()
                echo("${TerminalUi.label("Build validation:")} ${TerminalUi.status(validation.status)}")
                if (validation.command.isNotEmpty()) {
                    echo("  ${TerminalUi.label("Command:")} ${validation.command.joinToString(" ")}")
                }
                validation.exitCode?.let { echo("  ${TerminalUi.label("Exit code:")} $it") }
                validation.reason?.let { echo("  ${TerminalUi.label("Reason:")} $it") }
            }
        }
        if (result.buildValidation?.status == BuildValidationStatus.FAILED) {
            throw CliktError("Build validation failed for the generated project.", statusCode = 1)
        }
    }
}
