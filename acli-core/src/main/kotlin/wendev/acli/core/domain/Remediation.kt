package wendev.acli.core.domain

/** Versioned identifier for the deterministic remediation catalogue implemented by ACLI. */
object RemediationCatalogue {
    const val VERSION_1 = "acli-remediation-catalogue/1"
    const val CURRENT_VERSION = VERSION_1
}

enum class RemediationStatus {
    FIXABLE,
    APPLIED,
    SKIPPED,
    NOT_AUTO_FIXABLE,
}

/** One deterministic remediation candidate or explicit not-auto-fixable finding. */
data class RemediationAction(
    val ruleId: String,
    val field: String,
    val configured: String? = null,
    val detected: String? = null,
    val detectedSource: String? = null,
    val status: RemediationStatus,
    val reason: String? = null,
)

/** Deterministic remediation plan computed before any file is written. */
data class RemediationPlan(
    val catalogueVersion: String = RemediationCatalogue.CURRENT_VERSION,
    val actions: List<RemediationAction>,
    val changePlan: GenerationChangePlan,
) {
    fun preview(): List<String> = changePlan.preview()
}

class RemediationApplyException(message: String) : RuntimeException(message)
