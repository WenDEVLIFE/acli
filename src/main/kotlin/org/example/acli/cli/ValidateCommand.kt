package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.example.acli.core.application.ValidateProjectService
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ValidationFinding
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Paths

/** `acli validate` — read-only compatibility validation against versioned rules. */
class ValidateCommand(private val service: ValidateProjectService) : CliktCommand(name = "validate") {

    override fun help(context: Context): String =
        "Validate Kotlin, JDK, Gradle, AGP, and Android SDK compatibility (read-only)."

    private val path: String by argument(
        name = "path",
        help = "Project directory to validate (defaults to the current directory)",
    ).default(".")
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val target = Paths.get(path)
        val findings = try {
            service.validate(target)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to validate $path", statusCode = 1)
        }

        if (json) {
            val errors = findings.count { it.severity == FindingSeverity.ERROR }
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("validate"),
                    "target" to Json.str(AutomationJson.targetPath(target)),
                    "valid" to Json.bool(errors == 0),
                    "summary" to AutomationJson.findingsSummary(findings),
                    "findings" to AutomationJson.findingsArray(findings),
                ).render(),
            )
            if (errors > 0) {
                throw CliktError("Validation failed with $errors blocking finding(s).", statusCode = 3)
            }
            return
        }

        echo("ACLI validation")
        echo("Target: ${target.toAbsolutePath().normalize()}")
        if (findings.isEmpty()) {
            echo("No compatibility findings.")
            return
        }
        echo("Findings (${findings.size}):")
        findings.forEach { finding ->
            echo("  [${finding.severity}] ${finding.ruleId}: ${finding.message}")
            renderEvidence(finding)
            finding.remediation?.let { echo("    remediation: $it") }
        }
        val blocking = findings.count { it.severity == FindingSeverity.ERROR }
        if (blocking > 0) {
            throw CliktError("Validation failed with $blocking blocking finding(s).", statusCode = 3)
        }
    }

    private fun renderEvidence(finding: ValidationFinding) {
        val parts = listOfNotNull(
            finding.file?.let { "file=$it" },
            finding.value?.let { "value=$it" },
        )
        if (parts.isNotEmpty()) {
            echo("    evidence: ${parts.joinToString("; ")}")
        }
    }
}
