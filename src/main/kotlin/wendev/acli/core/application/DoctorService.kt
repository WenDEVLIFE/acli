package wendev.acli.core.application

import wendev.acli.core.domain.Diagnostic
import wendev.acli.core.domain.DiagnosticSeverity
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.ValidationFinding
import wendev.acli.engines.dependency.DependencyReportBuilder
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Path

/**
 * Consolidated read-only project diagnostics: inspection diagnostics, `acli.yaml` findings,
 * compatibility rules, and dependency findings. Local JDK/SDK installation is not probed.
 */
class DoctorService(
    private val inspector: ProjectInspector,
    private val validateProjectService: ValidateProjectService,
    private val dependencyReportBuilder: DependencyReportBuilder = DependencyReportBuilder(),
) {

    fun diagnose(target: Path): List<ValidationFinding> {
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        return diagnoseSnapshot(root, snapshot)
    }

    internal fun diagnoseSnapshot(root: Path, snapshot: ProjectSnapshot): List<ValidationFinding> {
        val android = snapshot.androidProject
        if (android !is Fact.Detected || !android.value) {
            val reason = when (android) {
                is Fact.Detected -> "no Android Gradle Plugin declaration was found"
                is Fact.Unknown -> android.reason
                is Fact.Inferred -> "Android project detection is inferred only"
            }
            throw UnsupportedProjectException("Target is not a recognized native Android project: $reason")
        }

        val findings = mutableListOf<ValidationFinding>()
        findings.addAll(snapshot.diagnostics.map { it.toFinding() })
        findings.addAll(validateProjectService.validateSnapshot(root, snapshot))
        findings.addAll(dependencyReportBuilder.build(snapshot).findings)

        return findings.distinct().sortedWith(
            compareBy<ValidationFinding> { it.severity.ordinal }
                .thenBy { it.ruleId }
                .thenBy { it.file ?: "" }
                .thenBy { it.message },
        )
    }

    private fun Diagnostic.toFinding(): ValidationFinding =
        ValidationFinding(
            ruleId = code,
            severity = when (severity) {
                DiagnosticSeverity.ERROR -> FindingSeverity.ERROR
                DiagnosticSeverity.WARNING -> FindingSeverity.WARNING
                DiagnosticSeverity.INFO -> FindingSeverity.INFO
            },
            message = message,
            file = source.path,
            value = source.detail,
            remediation = remediation,
        )
}
