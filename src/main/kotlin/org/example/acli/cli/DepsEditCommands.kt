package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import org.example.acli.core.application.DependencyEditResult
import org.example.acli.core.application.DependencyEditService
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.DependencyEditConflictException
import org.example.acli.core.domain.InvalidDependencyInputException
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Paths

/** Shared error mapping and output for `acli deps` modification subcommands. */
abstract class DependencyEditCommand(
    name: String,
    protected val editService: DependencyEditService,
    private val automationCommand: String,
) : CliktCommand(name = name) {

    protected val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    protected fun runEdit(block: () -> DependencyEditResult) {
        val result = try {
            block()
        } catch (error: InvalidDependencyInputException) {
            throw CliktError(error.message ?: "Invalid dependency input", statusCode = 2)
        } catch (error: DependencyEditConflictException) {
            throw CliktError(error.message ?: "Dependency edit conflict", statusCode = 1)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to inspect target project", statusCode = 1)
        }

        if (json) {
            echo(AutomationJson.dependencyEditResultJson(automationCommand, result).render())
        } else {
            if (result.dryRun) {
                echo("Dry run: ${result.plan.edits.size} planned change(s):")
                result.plan.summary().forEach { echo("  $it") }
            } else if (result.rolledBack) {
                echo("Rolled back ${result.plan.edits.size} change(s) after failed validation:")
                result.plan.summary().forEach { echo("  $it") }
            } else {
                echo("Applied ${result.plan.edits.size} change(s):")
                result.plan.summary().forEach { echo("  $it") }
            }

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
            throw CliktError("Build validation failed for dependency change.", statusCode = 1)
        }
    }
}

class AddDependencyCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("add", editService, "deps add") {

    override fun help(context: Context): String =
        "Add a literal dependency to a module's dependencies block (planned, conflict-checked)."

    private val coordinate by argument("coordinate", help = "Literal dependency coordinate group:artifact:version")
    private val module by option("--module", help = "Module selector (for example :app); optional for single-module projects")
    private val configuration by option("--configuration", help = "Dependency configuration").default("implementation")
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.addDependency(Paths.get(path), coordinate, module, configuration, dryRun, validate)
        }
    }
}

class RemoveDependencyCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("remove", editService, "deps remove") {

    override fun help(context: Context): String =
        "Remove a literal dependency from a module's dependencies block (planned, conflict-checked)."

    private val coordinate by argument("coordinate", help = "Literal dependency coordinate group:artifact:version")
    private val module by option("--module", help = "Module selector (for example :app); optional for single-module projects")
    private val configuration by option("--configuration", help = "Dependency configuration").default("implementation")
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.removeDependency(Paths.get(path), coordinate, module, configuration, dryRun, validate)
        }
    }
}

class UpdateDependencyCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("update", editService, "deps update") {

    override fun help(context: Context): String =
        "Update a literal dependency's version in a module's dependencies block (planned, conflict-checked)."

    private val artifact by argument("artifact", help = "Dependency artifact group:artifact")
    private val newVersion by option("--version", help = "New dependency version").required()
    private val module by option("--module", help = "Module selector (for example :app); optional for single-module projects")
    private val configuration by option("--configuration", help = "Dependency configuration").default("implementation")
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.updateDependency(Paths.get(path), artifact, newVersion, module, configuration, dryRun, validate)
        }
    }
}

class CatalogCommand(
    private val editService: DependencyEditService,
) : CliktCommand(name = "catalog") {

    init {
        subcommands(
            CatalogAddCommand(editService),
            CatalogUpdateCommand(editService),
            CatalogRemoveCommand(editService),
        )
    }

    override val invokeWithoutSubcommand: Boolean
        get() = true

    override fun help(context: Context): String =
        "Modify Gradle Version Catalog entries in gradle/libs.versions.toml (planned, conflict-checked)."

    override fun run() {
        if (currentContext.invokedSubcommand != null) {
            return
        }
        throw CliktError("Specify a catalog action: add, update, or remove.", statusCode = 2)
    }
}

class CatalogAddCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("add", editService, "deps catalog add") {

    override fun help(context: Context): String =
        "Add a library entry and version to the Version Catalog."

    private val coordinate by argument("coordinate", help = "Literal dependency coordinate group:artifact:version")
    private val alias by option("--alias", help = "Version Catalog alias").required()
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.addCatalogEntry(Paths.get(path), coordinate, alias, dryRun, validate)
        }
    }
}

class CatalogUpdateCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("update", editService, "deps catalog update") {

    override fun help(context: Context): String =
        "Update the version of an existing Version Catalog entry."

    private val alias by argument("alias", help = "Version Catalog alias")
    private val newVersion by option("--version", help = "New version").required()
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.updateCatalogEntry(Paths.get(path), alias, newVersion, dryRun, validate)
        }
    }
}

class CatalogRemoveCommand(
    editService: DependencyEditService,
) : DependencyEditCommand("remove", editService, "deps catalog remove") {

    override fun help(context: Context): String =
        "Remove an entry from the Version Catalog."

    private val alias by argument("alias", help = "Version Catalog alias")
    private val path by option("--path", help = "Project directory").default(".")
    private val dryRun by option("--dry-run", help = "Show planned edit without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()

    override fun run() {
        runEdit {
            editService.removeCatalogEntry(Paths.get(path), alias, dryRun, validate)
        }
    }
}
