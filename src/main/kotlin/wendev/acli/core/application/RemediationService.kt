package wendev.acli.core.application

import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigConsistencyChecker
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.RemediationAction
import wendev.acli.core.domain.RemediationApplyException
import wendev.acli.core.domain.RemediationStatus
import wendev.acli.core.domain.ValidationFinding
import wendev.acli.engines.project.ProjectInspector
import wendev.acli.engines.remediation.RemediationPlanner
import java.io.IOException
import java.nio.file.Path

/** Result of a `doctor --fix` remediation run (dry-run, no-op, applied, or rolled back). */
data class RemediationResult(
    val dryRun: Boolean,
    val applied: Boolean,
    val rolledBack: Boolean,
    val catalogueVersion: String,
    val actions: List<RemediationAction>,
    val changes: List<String>,
    val findings: List<ValidationFinding>,
    val failureMessage: String? = null,
)

/** Test seam for post-apply validation; production validation reloads and re-compares `acli.yaml`. */
fun interface RemediationPostApplyValidator {
    fun validate(root: Path, snapshot: ProjectSnapshot, fixedFields: Set<String>): String?
}

/**
 * Orchestrates read-only remediation planning and optional safe application of the versioned
 * remediation catalogue. Only `acli.yaml` scalar edits supported by the planner can be applied.
 */
class RemediationService(
    private val inspector: ProjectInspector = ProjectInspector(),
    private val doctorService: DoctorService =
        DoctorService(inspector, ValidateProjectService(inspector)),
    private val configLoader: AcliConfigLoader = AcliConfigLoader(),
    private val consistencyChecker: ConfigConsistencyChecker = ConfigConsistencyChecker(),
    private val planner: RemediationPlanner = RemediationPlanner(configLoader),
    private val applier: GenerationPlanApplier = GenerationPlanApplier(),
    private val postApplyValidator: RemediationPostApplyValidator? = null,
) {

    fun remediate(target: Path, dryRun: Boolean = false): RemediationResult {
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        val initialFindings = doctorService.diagnoseSnapshot(root, snapshot)

        val configuration = when (val loaded = configLoader.loadFile(root.resolve(CONFIG_FILE_NAME))) {
            is ConfigLoadResult.Valid -> loaded.configuration
            is ConfigLoadResult.Invalid, is ConfigLoadResult.Missing -> null
        }
        val mismatches = if (configuration != null) {
            consistencyChecker.compare(configuration, snapshot)
        } else {
            emptyList()
        }
        val plan = planner.plan(
            projectRoot = root,
            snapshot = snapshot,
            configuration = configuration,
            mismatches = mismatches,
            findings = initialFindings,
        )

        if (plan.changePlan.changes.isEmpty()) {
            return RemediationResult(
                dryRun = dryRun,
                applied = false,
                rolledBack = false,
                catalogueVersion = plan.catalogueVersion,
                actions = plan.actions,
                changes = emptyList(),
                findings = initialFindings,
            )
        }
        if (dryRun) {
            return RemediationResult(
                dryRun = true,
                applied = false,
                rolledBack = false,
                catalogueVersion = plan.catalogueVersion,
                actions = plan.actions,
                changes = plan.preview(),
                findings = initialFindings,
            )
        }

        try {
            applier.apply(root, plan.changePlan)
        } catch (error: IOException) {
            throw RemediationApplyException("Could not apply remediation to acli.yaml: ${error.message}")
        }

        val fixedFields = plan.actions
            .filter { it.status == RemediationStatus.FIXABLE }
            .map { it.field }
            .toSet()
        val validationProblem = postApplyValidator?.validate(root, snapshot, fixedFields)
            ?: verifyPostApply(root, snapshot, fixedFields)
        if (validationProblem != null) {
            try {
                applier.restore(root, plan.changePlan)
            } catch (error: Exception) {
                throw RemediationApplyException(
                    "Remediation validation failed and acli.yaml could not be restored: ${error.message}",
                )
            }
            return RemediationResult(
                dryRun = false,
                applied = false,
                rolledBack = true,
                catalogueVersion = plan.catalogueVersion,
                actions = plan.actions.map { action ->
                    if (action.status == RemediationStatus.FIXABLE) {
                        action.copy(
                            status = RemediationStatus.SKIPPED,
                            reason = "Rolled back after failed post-apply validation.",
                        )
                    } else {
                        action
                    }
                },
                changes = plan.preview(),
                findings = initialFindings,
                failureMessage = "$validationProblem acli.yaml was restored.",
            )
        }

        val postFindings = doctorService.diagnoseSnapshot(root, snapshot)
        return RemediationResult(
            dryRun = false,
            applied = true,
            rolledBack = false,
            catalogueVersion = plan.catalogueVersion,
            actions = plan.actions.map { action ->
                if (action.status == RemediationStatus.FIXABLE) {
                    action.copy(status = RemediationStatus.APPLIED, reason = null)
                } else {
                    action
                }
            },
            changes = plan.preview(),
            findings = postFindings,
        )
    }

    private fun verifyPostApply(
        root: Path,
        snapshot: ProjectSnapshot,
        fixedFields: Set<String>,
    ): String? {
        return when (val postConfig = configLoader.loadFile(root.resolve(CONFIG_FILE_NAME))) {
            is ConfigLoadResult.Missing ->
                "Remediation validation failed: acli.yaml is missing after apply."
            is ConfigLoadResult.Invalid ->
                "Remediation validation failed: acli.yaml is invalid after apply: " +
                    postConfig.errors.joinToString("; ") { it.message } + "."
            is ConfigLoadResult.Valid -> {
                val remaining = consistencyChecker.compare(postConfig.configuration, snapshot)
                    .map { it.field }
                    .filter { it in fixedFields }
                    .distinct()
                    .sorted()
                if (remaining.isNotEmpty()) {
                    "Remediation validation failed: fields still mismatched after apply: " +
                        remaining.joinToString(", ") + "."
                } else {
                    null
                }
            }
        }
    }

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
    }
}
