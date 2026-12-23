package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import org.example.acli.core.application.CreateProjectRequest
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.application.InvalidProjectRequestException
import org.example.acli.core.application.TargetConflictException
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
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
            if (result.dryRun) {
                echo("Dry run: ${result.files.size} file(s) would be created in ${result.targetDirectory}")
            } else {
                echo("Created project in ${result.targetDirectory}")
                echo("Files (${result.files.size}):")
            }
            result.files.forEach { path -> echo("  $path") }

            val validation = result.buildValidation
            if (validation != null) {
                val statusLabel = when (validation.status) {
                    BuildValidationStatus.PASSED -> "PASSED"
                    BuildValidationStatus.FAILED -> "FAILED"
                    BuildValidationStatus.NOT_RUN -> "NOT RUN"
                }
                echo("Build validation: $statusLabel")
                if (validation.command.isNotEmpty()) {
                    echo("  Command: ${validation.command.joinToString(" ")}")
                }
                validation.exitCode?.let { echo("  Exit code: $it") }
                validation.reason?.let { echo("  Reason: $it") }
            }
        }
        if (result.buildValidation?.status == BuildValidationStatus.FAILED) {
            throw CliktError("Build validation failed for the generated project.", statusCode = 1)
        }
    }
}
