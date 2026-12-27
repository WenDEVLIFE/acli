package wendev.acli.gradle

import org.gradle.api.GradleException
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import wendev.acli.core.application.ValidateProjectService
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.engines.project.ProjectInspectionException
import wendev.acli.engines.project.ProjectInspector

/**
 * `acliValidate` — read-only ACLI compatibility/config/dependency validation.
 *
 * Fails the Gradle build when blocking (`ERROR`) findings exist. Never writes files or runs a
 * wrapper build.
 */
@DisableCachingByDefault(because = "Read-only diagnostic task; always-run for fresh project facts")
abstract class AcliValidateTask : AcliTask() {

    @TaskAction
    fun validateProject() {
        val root = rootPath()
        val findings = try {
            ValidateProjectService(ProjectInspector()).validate(root)
        } catch (error: ProjectInspectionException) {
            throw GradleException(error.message ?: "Unable to validate project $root.", error)
        }

        logger.lifecycle("ACLI validation")
        logger.lifecycle("Target: $root")
        if (findings.isEmpty()) {
            logger.lifecycle("No compatibility findings.")
            return
        }
        logger.lifecycle("Findings (${findings.size}):")
        findings.forEach { finding ->
            logger.lifecycle("  [${finding.severity.name}] ${finding.ruleId}: ${finding.message}")
            val evidence = listOfNotNull(finding.file?.let { "file=$it" }, finding.value?.let { "value=$it" })
            if (evidence.isNotEmpty()) {
                logger.lifecycle("    evidence: ${evidence.joinToString("; ")}")
            }
            finding.remediation?.let { logger.lifecycle("    remediation: $it") }
        }
        val blocking = findings.count { it.severity == FindingSeverity.ERROR }
        if (blocking > 0) {
            throw GradleException("ACLI validation failed with $blocking blocking finding(s).")
        }
    }
}
