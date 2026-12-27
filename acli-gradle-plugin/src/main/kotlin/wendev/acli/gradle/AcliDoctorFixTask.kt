package wendev.acli.gradle

import org.gradle.api.GradleException
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import wendev.acli.core.application.RemediationService
import wendev.acli.core.domain.RemediationApplyException
import wendev.acli.engines.project.ProjectInspectionException

/**
 * `acliDoctorFix` — applies catalogue-v1 deterministic `acli.yaml` remediation
 * (`config-mismatch` scalar fixes) with the core change-plan/rollback boundary.
 */
@DisableCachingByDefault(because = "Mutates acli.yaml in place when fixes apply; always-run and idempotent")
abstract class AcliDoctorFixTask : AcliTask() {

    @TaskAction
    fun fixConfiguration() {
        val root = rootPath()
        val result = try {
            RemediationService().remediate(root, dryRun = dryRun.get())
        } catch (error: RemediationApplyException) {
            throw GradleException(error.message ?: "ACLI remediation failed.", error)
        } catch (error: ProjectInspectionException) {
            throw GradleException(error.message ?: "Unable to inspect project for remediation.", error)
        }

        logger.lifecycle("ACLI safe remediation (catalogue ${result.catalogueVersion})")
        logger.lifecycle("Target: $root")
        when {
            result.changes.isEmpty() -> logger.lifecycle("No changes needed.")
            result.dryRun -> {
                logger.lifecycle("Dry run: ${result.changes.size} planned change(s):")
                result.changes.forEach { logger.lifecycle("  $it") }
            }
            else -> {
                logger.lifecycle("Applied ${result.changes.size} change(s):")
                result.changes.forEach { logger.lifecycle("  $it") }
            }
        }
        if (result.rolledBack || result.failureMessage != null) {
            throw GradleException(result.failureMessage ?: "Remediation changes were rolled back.")
        }
    }
}
