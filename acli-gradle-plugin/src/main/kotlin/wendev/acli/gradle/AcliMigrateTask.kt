package wendev.acli.gradle

import org.gradle.api.GradleException
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import wendev.acli.core.application.MigrateProjectService
import wendev.acli.core.domain.MigrationConflictException

/**
 * `acliMigrate` — applies the contiguous versioned `acli.yaml` migration chain
 * (`v1 -> v2 -> v3 -> v4`) with backup, validation, and rollback.
 */
@DisableCachingByDefault(because = "Mutates acli.yaml in place when migration applies; always-run and idempotent")
abstract class AcliMigrateTask : AcliTask() {

    @TaskAction
    fun migrateConfiguration() {
        val root = rootPath()
        val result = try {
            MigrateProjectService().migrate(root, dryRun = dryRun.get())
        } catch (error: MigrationConflictException) {
            throw GradleException(error.message ?: "ACLI migration conflict.", error)
        }

        logger.lifecycle("ACLI configuration migration")
        logger.lifecycle("Target: $root")
        if (result.alreadyCurrent) {
            logger.lifecycle("acli.yaml is already at schema version ${result.plan.currentVersion}; no migration needed.")
            return
        }
        val from = result.plan.currentVersion
        val to = result.plan.targetVersion
        val changes = result.changePlan.preview()
        if (result.dryRun) {
            logger.lifecycle("Dry run: schema v$from -> v$to (${changes.size} planned change(s)):")
            changes.forEach { logger.lifecycle("  $it") }
            return
        }
        if (result.rolledBack) {
            result.validationErrors.forEach { logger.lifecycle("Validation error: $it") }
            throw GradleException("Migration validation failed; acli.yaml was restored.")
        }
        logger.lifecycle("Applied ${changes.size} change(s) (schema v$from -> v$to):")
        changes.forEach { logger.lifecycle("  $it") }
        result.backupRelativePath?.let { logger.lifecycle("Backup: $it") }
        logger.lifecycle("Validation: PASSED")
    }
}
