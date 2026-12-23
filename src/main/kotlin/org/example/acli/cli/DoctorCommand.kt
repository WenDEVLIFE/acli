package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.example.acli.core.application.DoctorService
import org.example.acli.core.application.UnsupportedProjectException
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ValidationFinding
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Paths

/** `acli doctor` — consolidated read-only project diagnostics. */
class DoctorCommand(private val service: DoctorService) : CliktCommand(name = "doctor") {

    override fun help(context: Context): String =
        "Diagnose project configuration, compatibility, and dependencies (read-only)."

    private val path: String by argument(
        name = "path",
        help = "Project directory to diagnose (defaults to the current directory)",
    ).default(".")
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val target = Paths.get(path)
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

        echo("ACLI project diagnostics")
        echo("Target: ${target.toAbsolutePath().normalize()}")
        if (findings.isEmpty()) {
            echo("No project diagnostics.")
            return
        }
        val errors = findings.count { it.severity == FindingSeverity.ERROR }
        val warnings = findings.count { it.severity == FindingSeverity.WARNING }
        val info = findings.count { it.severity == FindingSeverity.INFO }
        echo("Findings (${findings.size}) — errors: $errors, warnings: $warnings, info: $info")
        findings.forEach { finding -> renderFinding(finding) }
        if (errors > 0) {
            throw CliktError("Doctor found $errors blocking finding(s).", statusCode = 3)
        }
    }

    private fun renderFinding(finding: ValidationFinding) {
        echo("  [${finding.severity}] ${finding.ruleId}: ${finding.message}")
        val parts = listOfNotNull(
            finding.file?.let { "file=$it" },
            finding.value?.let { "value=$it" },
        )
        if (parts.isNotEmpty()) {
            echo("    evidence: ${parts.joinToString("; ")}")
        }
        finding.remediation?.let { echo("    remediation: $it") }
    }
}
