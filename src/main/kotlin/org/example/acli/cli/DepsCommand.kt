package org.example.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import org.example.acli.core.application.DependenciesReportService
import org.example.acli.core.application.DependencyEditService
import org.example.acli.core.domain.Confidence
import org.example.acli.core.domain.DependencyCatalogReport
import org.example.acli.core.domain.DependencyDeclaration
import org.example.acli.core.domain.DependencyReport
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.ModuleDependencyReport
import org.example.acli.core.domain.ValidationFinding
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Paths

/** `acli deps` — read-only dependency and Version Catalog report. */
class DepsCommand(
    private val service: DependenciesReportService,
    editService: DependencyEditService,
) : CliktCommand(name = "deps") {

    init {
        subcommands(
            AddDependencyCommand(editService),
            RemoveDependencyCommand(editService),
            UpdateDependencyCommand(editService),
            CatalogCommand(editService),
        )
    }

    override val invokeWithoutSubcommand: Boolean
        get() = true

    override fun help(context: Context): String =
        "Inspect or safely modify declared dependencies and Version Catalog entries."

    private val path: String by argument(
        name = "path",
        help = "Project directory for the read-only report (defaults to the current directory)",
    ).default(".")
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        if (currentContext.invokedSubcommand != null) {
            return
        }
        val target = Paths.get(path)
        val report = try {
            service.report(target)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to inspect dependencies for $path", statusCode = 1)
        }

        if (json) {
            echo(
                Json.obj(
                    "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
                    "command" to Json.str("deps"),
                    "target" to Json.str(AutomationJson.targetPath(target)),
                    "catalog" to AutomationJson.catalogJson(
                        report.catalog.present,
                        report.catalog.versions,
                        report.catalog.libraries,
                        report.catalog.plugins,
                    ),
                    "modules" to Json.arr(report.modules.map { AutomationJson.dependencyModuleJson(it) }),
                    "findings" to AutomationJson.findingsArray(report.findings),
                ).render(),
            )
            return
        }

        echo("ACLI dependency report")
        echo("Target: ${target.toAbsolutePath().normalize()}")
        renderCatalog(report.catalog)
        if (report.modules.isEmpty()) {
            echo("Modules: none detected")
        } else {
            echo("Modules (${report.modules.size}):")
            report.modules.forEach { module -> renderModule(module) }
        }
        renderFindings(report.findings)
    }

    private fun renderCatalog(catalog: DependencyCatalogReport) {
        echo(
            "Version catalog: ${catalog.present.format { if (it) "present" else "not present" }}" +
                " (libraries: ${catalog.libraries.size}, plugins: ${catalog.plugins.size})",
        )
        if (catalog.versions.isNotEmpty()) {
            echo("  versions:")
            catalog.versions.toSortedMap().forEach { (key, value) -> echo("    $key = $value") }
        }
        catalog.libraries.sortedBy { it.alias }.forEach { library ->
            echo("  library ${library.alias}: ${library.module ?: "unknown module"}${library.version?.let { ":$it" }.orEmpty()}")
        }
        catalog.plugins.sortedBy { it.alias }.forEach { plugin ->
            echo("  plugin ${plugin.alias}: ${plugin.id ?: "unknown id"}${plugin.version?.let { ":$it" }.orEmpty()}")
        }
    }

    private fun renderModule(module: ModuleDependencyReport) {
        val directorySuffix = if (module.directory.isNotEmpty() && module.directory != ".") " [${module.directory}]" else ""
        echo("  ${module.moduleName}$directorySuffix")
        echo("    Build script: ${module.buildScript.format()}")
        echo("    Dependencies: ${if (module.dependencies.isEmpty()) "none detected" else module.dependencies.size.toString()}")
        module.dependencies.forEach { dependency -> renderDependency(dependency) }
    }

    private fun renderDependency(dependency: DependencyDeclaration) {
        val detectedValue = (dependency.coordinate as? Fact.Detected)?.value
        val declarationNote = if (detectedValue == dependency.declaration.trim('"', '\'')) {
            ""
        } else {
            " [declared as ${dependency.declaration}]"
        }
        echo("      ${dependency.configuration}: ${dependency.coordinate.format()}$declarationNote")
    }

    private fun renderFindings(findings: List<ValidationFinding>) {
        if (findings.isEmpty()) {
            echo("Dependency findings: none")
            return
        }
        echo("Findings (${findings.size}):")
        findings.forEach { finding ->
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

    private fun <T> Fact<T>.format(transform: (T) -> String = { it.toString() }): String = when (this) {
        is Fact.Detected -> {
            val confidenceSuffix = if (confidence == Confidence.HIGH) {
                ""
            } else {
                ", confidence: ${confidence.name.lowercase()}"
            }
            val detailSuffix = source.detail?.let { "; $it" }.orEmpty()
            "${transform(value)} (source: ${source.path}$detailSuffix$confidenceSuffix)"
        }
        is Fact.Inferred -> "inferred ${transform(value)} (source: ${source.path}; $reason)"
        is Fact.Unknown -> "unknown ($reason)"
    }
}
