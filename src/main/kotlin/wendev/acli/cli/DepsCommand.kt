package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import wendev.acli.core.application.DependenciesReportService
import wendev.acli.core.application.DependencyEditService
import wendev.acli.core.domain.Confidence
import wendev.acli.core.domain.DependencyCatalogReport
import wendev.acli.core.domain.DependencyDeclaration
import wendev.acli.core.domain.DependencyReport
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.ModuleDependencyReport
import wendev.acli.core.domain.ValidationFinding
import wendev.acli.engines.project.ProjectInspectionException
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

        echo(TerminalUi.title("ACLI dependency report"))
        echo(TerminalUi.keyValue("Target", target.toAbsolutePath().normalize().toString()))
        echo(TerminalUi.rule())
        renderCatalog(report.catalog)
        echo()
        if (report.modules.isEmpty()) {
            echo("${TerminalUi.label("Modules:")} ${TerminalUi.muted("none detected")}")
        } else {
            echo(TerminalUi.section("Modules (${report.modules.size}):"))
            report.modules.forEach { module -> renderModule(module) }
        }
        echo()
        renderFindings(report.findings)
    }

    private fun renderCatalog(catalog: DependencyCatalogReport) {
        val presence = catalog.present.format { if (it) "present" else "not present" }
        echo(
            "${TerminalUi.label("Version catalog:")} ${TerminalUi.accent(presence)} " +
                TerminalUi.muted("(libraries: ${catalog.libraries.size}, plugins: ${catalog.plugins.size})"),
        )
        if (catalog.versions.isNotEmpty()) {
            echo(TerminalUi.section("  versions:"))
            catalog.versions.toSortedMap().forEach { (key, value) ->
                echo("    ${TerminalUi.accent(key)} = $value")
            }
        }
        catalog.libraries.sortedBy { it.alias }.forEach { library ->
            echo(
                "  ${TerminalUi.muted("library")} ${TerminalUi.accent(library.alias)}: " +
                    "${library.module ?: "unknown module"}${library.version?.let { ":$it" }.orEmpty()}",
            )
        }
        catalog.plugins.sortedBy { it.alias }.forEach { plugin ->
            echo(
                "  ${TerminalUi.muted("plugin")} ${TerminalUi.accent(plugin.alias)}: " +
                    "${plugin.id ?: "unknown id"}${plugin.version?.let { ":$it" }.orEmpty()}",
            )
        }
    }

    private fun renderModule(module: ModuleDependencyReport) {
        val directorySuffix = if (module.directory.isNotEmpty() && module.directory != ".") " [${module.directory}]" else ""
        echo("  ${TerminalUi.title(module.moduleName)}${TerminalUi.muted(directorySuffix)}")
        echo(TerminalUi.keyValue("Build script", module.buildScript.format(), indent = "    "))
        echo(
            TerminalUi.keyValue(
                "Dependencies",
                if (module.dependencies.isEmpty()) "none detected" else module.dependencies.size.toString(),
                indent = "    ",
            ),
        )
        module.dependencies.forEach { dependency -> renderDependency(dependency) }
    }

    private fun renderDependency(dependency: DependencyDeclaration) {
        val detectedValue = (dependency.coordinate as? Fact.Detected)?.value
        val declarationNote = if (detectedValue == dependency.declaration.trim('"', '\'')) {
            ""
        } else {
            " [declared as ${dependency.declaration}]"
        }
        echo(
            "      ${TerminalUi.accent(dependency.configuration)}: " +
                "${dependency.coordinate.format()}$declarationNote",
        )
    }

    private fun renderFindings(findings: List<ValidationFinding>) {
        if (findings.isEmpty()) {
            echo(TerminalUi.success("Dependency findings: none"))
            return
        }
        echo(TerminalUi.section("Findings (${findings.size}):"))
        findings.forEach { finding ->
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
