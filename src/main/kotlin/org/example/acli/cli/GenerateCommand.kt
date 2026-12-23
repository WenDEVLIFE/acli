package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.example.acli.core.application.GenerateFeatureService
import org.example.acli.core.application.GenerateResult
import org.example.acli.core.application.InvalidProjectRequestException
import org.example.acli.core.application.UnsupportedProjectException
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.InvalidGenerationInputException
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Paths

/** `acli generate` — generate Android features and source code into an existing project. */
class GenerateCommand(private val service: GenerateFeatureService) : CliktCommand(name = "generate") {

    init {
        subcommands(ScreenCommand(service), IntegrationCommand(service))
    }

    override val invokeWithoutSubcommand: Boolean
        get() = true

    override fun help(context: Context): String =
        "Generate Android features and source code into an existing project."

    override fun run() {
        if (currentContext.invokedSubcommand != null) {
            return
        }
        throw CliktError("Specify a generator: screen or integration.", statusCode = 2)
    }
}

/** `acli generate screen <Name>` — generate a Compose screen or XML layout + Activity. */
class ScreenCommand(private val service: GenerateFeatureService) : CliktCommand(name = "screen") {

    override fun help(context: Context): String =
        "Generate a screen (Compose composable or XML layout + Activity) in an existing Android project."

    private val name by argument("name", help = "Screen name (for example Home or HomeScreen)")
    private val path by option("--path", help = "Project directory").default(".")
    private val packageName by option("--package", help = "Override base package/namespace")
    private val dryRun by option("--dry-run", help = "Show planned changes without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val result = executeGenerate {
            service.generateScreen(Paths.get(path), name, packageName, dryRun, validate)
        }
        reportGenerateResult(result, json, "generate screen")
    }
}

/** `acli generate integration <name>` — add library dependencies, catalog entries, and source. */
class IntegrationCommand(private val service: GenerateFeatureService) : CliktCommand(name = "integration") {

    override fun help(context: Context): String =
        "Add an integration (room, datastore, retrofit, ktor, hilt, koin) with dependencies and source."

    private val integration by argument(
        "integration",
        help = "Integration name: room, datastore, retrofit, ktor, hilt, koin",
    )
    private val path by option("--path", help = "Project directory").default(".")
    private val packageName by option("--package", help = "Override base package/namespace")
    private val dryRun by option("--dry-run", help = "Show planned changes without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val result = executeGenerate {
            service.generateIntegration(Paths.get(path), integration, packageName, dryRun, validate)
        }
        reportGenerateResult(result, json, "generate integration")
    }
}

private fun CliktCommand.executeGenerate(block: () -> GenerateResult): GenerateResult =
    try {
        block()
    } catch (error: InvalidGenerationInputException) {
        throw CliktError(error.message ?: "Invalid generation input", statusCode = 2)
    } catch (error: InvalidProjectRequestException) {
        throw CliktError(error.message ?: "Invalid project request", statusCode = 2)
    } catch (error: GenerationConflictException) {
        throw CliktError(error.message ?: "Generation conflict", statusCode = 1)
    } catch (error: UnsupportedProjectException) {
        throw CliktError(error.message ?: "Unsupported project", statusCode = 1)
    } catch (error: ProjectInspectionException) {
        throw CliktError(error.message ?: "Unable to inspect target project", statusCode = 1)
    }

private fun CliktCommand.reportGenerateResult(result: GenerateResult, json: Boolean, automationCommand: String) {
    if (json) {
        echo(AutomationJson.generateResultJson(automationCommand, result).render())
        if (result.buildValidation?.status == BuildValidationStatus.FAILED) {
            throw CliktError("Build validation failed for generated feature.", statusCode = 1)
        }
        return
    }
    if (result.dryRun) {
        echo("Dry run: ${result.plan.changes.size} planned change(s):")
    } else if (result.rolledBack) {
        echo("Rolled back ${result.plan.changes.size} change(s) after failed validation:")
    } else {
        echo("Applied ${result.plan.changes.size} change(s):")
    }
    result.plan.preview().forEach { line -> echo("  $line") }

    val validation = result.buildValidation ?: return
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
    if (validation.status == BuildValidationStatus.FAILED) {
        throw CliktError("Build validation failed for generated feature.", statusCode = 1)
    }
}
