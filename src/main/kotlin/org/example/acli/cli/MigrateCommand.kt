package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.example.acli.core.application.MigrateProjectService
import org.example.acli.core.domain.InvalidMigrationSourceException
import org.example.acli.core.domain.MigrationConflictException
import org.example.acli.core.domain.MigrationValidationException
import org.example.acli.core.domain.UnsupportedSchemaVersionException
import java.nio.file.Paths

/** `acli migrate` — apply versioned, previewable `acli.yaml` schema migrations. */
class MigrateCommand(private val service: MigrateProjectService) : CliktCommand(name = "migrate") {

    override fun help(context: Context): String =
        "Migrate acli.yaml through versioned, previewable schema migrations."

    private val path: String by argument(
        name = "path",
        help = "Project directory containing acli.yaml (defaults to the current directory)",
    ).default(".")
    private val dryRun by option("--dry-run", help = "Show planned migration changes without writing").flag()
    private val listMigrations by option("--list", help = "List available migrations and exit").flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        if (listMigrations) {
            if (json) {
                echo(AutomationJson.migrateListJson(service.latestVersion, service.steps).render())
                return
            }
            echo("Available acli.yaml migrations (latest schema version: ${service.latestVersion}):")
            service.steps.forEach { step ->
                echo("  ${step.id}: v${step.fromVersion} -> v${step.toVersion} - ${step.title}")
                echo("    ${step.description}")
            }
            return
        }

        val result = try {
            service.migrate(Paths.get(path), dryRun)
        } catch (error: UnsupportedSchemaVersionException) {
            throw CliktError(error.message ?: "Unsupported schema version", statusCode = 1)
        } catch (error: InvalidMigrationSourceException) {
            throw CliktError(error.message ?: "Invalid acli.yaml", statusCode = 1)
        } catch (error: MigrationValidationException) {
            throw CliktError(error.message ?: "Migration validation failed", statusCode = 1)
        } catch (error: MigrationConflictException) {
            throw CliktError(error.message ?: "Migration conflict", statusCode = 1)
        }

        if (json) {
            echo(AutomationJson.migrateResultJson(result).render())
            if (result.rolledBack) {
                throw CliktError("Migration validation failed; acli.yaml was restored.", statusCode = 1)
            }
            return
        }

        val plan = result.plan
        if (result.alreadyCurrent) {
            echo("acli.yaml is already at schema version ${plan.currentVersion}; no migration needed.")
            return
        }
        if (result.dryRun) {
            echo(
                "Dry run: ${result.changePlan.changes.size} change(s) planned " +
                    "(schema v${plan.currentVersion} -> v${plan.targetVersion}):",
            )
        } else if (result.rolledBack) {
            echo("Rolled back migration after failed validation:")
        } else {
            echo(
                "Applied ${result.changePlan.changes.size} change(s) " +
                    "(schema v${plan.currentVersion} -> v${plan.targetVersion}):",
            )
        }
        result.changePlan.preview().forEach { line -> echo("  $line") }

        if (result.rolledBack) {
            echo("Validation: FAILED")
            result.validationErrors.forEach { error -> echo("  $error") }
            throw CliktError("Migration validation failed; acli.yaml was restored.", statusCode = 1)
        }
        if (result.applied) {
            echo("Validation: PASSED")
            result.backupRelativePath?.let { backup -> echo("Backup: $backup") }
        }
    }
}
