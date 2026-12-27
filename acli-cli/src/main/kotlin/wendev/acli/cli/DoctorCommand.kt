package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import wendev.acli.core.application.DoctorService
import wendev.acli.core.application.RemediationResult
import wendev.acli.core.application.RemediationService
import wendev.acli.core.application.UnsupportedProjectException
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.RemediationApplyException
import wendev.acli.core.domain.RemediationStatus
import wendev.acli.core.domain.ValidationFinding
import wendev.acli.engines.project.ProjectInspectionException
import java.nio.file.Path
import java.nio.file.Paths

/** `acli doctor` — consolidated project diagnostics with optional safe remediation. */
class DoctorCommand(
    private val service: DoctorService,
    private val remediationService: RemediationService,
) : CliktCommand(name = "doctor") {

    override fun help(context: Context): String =
        "Diagnose project configuration, compatibility, and dependencies (read-only)."

    private val path: String by argument(
        name = "path",
        help = "Project directory to diagnose (defaults to the current directory)",
    ).default(".")
    private val fix by option(
        "--fix",
        help = "Apply supported deterministic acli.yaml remediations (opt-in; default is read-only)",
    ).flag()
    private val dryRun by option(
        "--dry-run",
        help = "Preview remediation changes without writing (requires --fix)",
    ).flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val target = Paths.get(path)
        if (dryRun && !fix) {
            throw CliktError("--dry-run requires --fix.", statusCode = 2)
        }
        if (fix) {
            runRemediation(target)
        } else {
            runReadOnly(target)
        }
    }

    private fun runReadOnly(target: Path) {
        val findings = try {
            service.diagnose(target)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to diagnose $path", statusCode = 1)
        } catch (error: UnsupportedProjectException) {
            throw CliktError(error.message ?: "Unsupported project", statusCode = 1)
        }

        if (json) {
            val errors = findings.count { it.severity == FindingSeverity.ERROR }
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("doctor"),
                    "target" to Json.str(AutomationJson.targetPath(target)),
                    "summary" to AutomationJson.findingsSummary(findings),
                    "findings" to AutomationJson.findingsArray(findings),
                ).render(),
            )
            if (errors > 0) {
                throw CliktError("Doctor found $errors blocking finding(s).", statusCode = 3)
            }
            return
        }

        echo(TerminalUi.title("ACLI project diagnostics"))
        echo(TerminalUi.keyValue("Target", target.toAbsolutePath().normalize().toString()))
        echo(TerminalUi.rule())
        renderFindings(findings)
        val errors = findings.count { it.severity == FindingSeverity.ERROR }
        if (errors > 0) {
            throw CliktError("Doctor found $errors blocking finding(s).", statusCode = 3)
        }
    }

    private fun runRemediation(target: Path) {
        val result = try {
            remediationService.remediate(target, dryRun)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to diagnose $path", statusCode = 1)
        } catch (error: UnsupportedProjectException) {
            throw CliktError(error.message ?: "Unsupported project", statusCode = 1)
        } catch (error: GenerationConflictException) {
            throw CliktError(error.message ?: "Remediation conflict", statusCode = 1)
        } catch (error: RemediationApplyException) {
            throw CliktError(error.message ?: "Unable to apply remediation", statusCode = 1)
        }

        val errors = result.findings.count { it.severity == FindingSeverity.ERROR }
        if (json) {
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("doctor"),
                    "target" to Json.str(AutomationJson.targetPath(target)),
                    "summary" to AutomationJson.findingsSummary(result.findings),
                    "findings" to AutomationJson.findingsArray(result.findings),
                    "remediation" to AutomationJson.remediationJson(result),
                ).render(),
            )
            finishRemediation(result, errors)
            return
        }

        echo(TerminalUi.title("ACLI project diagnostics"))
        echo(TerminalUi.keyValue("Target", target.toAbsolutePath().normalize().toString()))
        echo(TerminalUi.rule())
        renderRemediation(result)
        echo()
        renderFindings(result.findings)
        finishRemediation(result, errors)
    }

    private fun finishRemediation(result: RemediationResult, errors: Int) {
        if (result.rolledBack) {
            throw CliktError(result.failureMessage ?: "Remediation failed; acli.yaml was restored.", statusCode = 1)
        }
        if (errors > 0) {
            throw CliktError("Doctor found $errors blocking finding(s).", statusCode = 3)
        }
    }

    private fun renderRemediation(result: RemediationResult) {
        echo(TerminalUi.section("Remediation (${result.catalogueVersion})"))
        if (result.changes.isEmpty()) {
            echo("  No auto-fixable findings.")
        } else {
            when {
                result.dryRun -> echo("${TerminalUi.warning("Dry run:")} ${result.changes.size} planned change(s):")
                result.rolledBack -> echo("${TerminalUi.error("Rolled back")} remediation after failed validation:")
                else -> echo("${TerminalUi.success("Applied")} ${result.changes.size} change(s):")
            }
            result.changes.forEach { echo("  $it") }
        }
        val notAutoFixable = result.actions.filter { it.status == RemediationStatus.NOT_AUTO_FIXABLE }
        if (notAutoFixable.isNotEmpty()) {
            echo(TerminalUi.section("Not auto-fixable (${notAutoFixable.size}):"))
            notAutoFixable.forEach { action ->
                echo("  ${action.ruleId}: ${action.field} — ${action.reason ?: "Not auto-fixable."}")
            }
        }
    }

    private fun renderFindings(findings: List<ValidationFinding>) {
        if (findings.isEmpty()) {
            echo(TerminalUi.success("No project diagnostics."))
            return
        }
        val errors = findings.count { it.severity == FindingSeverity.ERROR }
        val warnings = findings.count { it.severity == FindingSeverity.WARNING }
        val info = findings.count { it.severity == FindingSeverity.INFO }
        echo(
            "${TerminalUi.label("Findings (${findings.size})")} — " +
                "${TerminalUi.error("errors: $errors")}, ${TerminalUi.warning("warnings: $warnings")}, " +
                TerminalUi.info("info: $info"),
        )
        findings.forEach { finding -> renderFinding(finding) }
    }

    private fun renderFinding(finding: ValidationFinding) {
        echo(
            "  ${TerminalUi.badge(finding.severity)} ${TerminalUi.accent(finding.ruleId)}: " +
                finding.message,
        )
        val parts = listOfNotNull(
            finding.file?.let { "file=$it" },
            finding.value?.let { "value=$it" },
        )
        if (parts.isNotEmpty()) {
            echo("    ${TerminalUi.label("evidence:")} ${parts.joinToString("; ")}")
        }
        finding.remediation?.let { echo("    ${TerminalUi.label("remediation:")} $it") }
    }
}
