
package org.example

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.clikt.parameters.options.versionOption
import org.example.acli.cli.CreateCommand
import org.example.acli.cli.DepsCommand
import org.example.acli.cli.DoctorCommand
import org.example.acli.cli.GenerateCommand
import org.example.acli.cli.InitCommand
import org.example.acli.cli.InspectCommand
import org.example.acli.cli.MigrateCommand
import org.example.acli.cli.ValidateCommand
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.application.DependenciesReportService
import org.example.acli.core.application.DependencyEditService
import org.example.acli.core.application.DoctorService
import org.example.acli.core.application.GenerateFeatureService
import org.example.acli.core.application.InitProjectService
import org.example.acli.core.application.InspectProjectService
import org.example.acli.core.application.MigrateProjectService
import org.example.acli.core.application.ValidateProjectService
import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.common.ProjectFileEditor
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.engines.dependency.DependencyEditPlanner
import org.example.acli.engines.dependency.DependencyReportBuilder
import org.example.acli.engines.generator.GenerationPlanBuilder
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.generator.WrapperBuildValidator
import org.example.acli.engines.project.ProjectInspector


class AcliCommand : CliktCommand(name = "acli") {

    override fun help(context: Context): String =
        "Android Project Engineering CLI."

    init {
        context {
            terminal = Terminal()
        }

        versionOption(AcliVersion.current)
        subcommands(
            DoctorCommand(DoctorService(ProjectInspector(), ValidateProjectService(ProjectInspector()))),
            InspectCommand(InspectProjectService(ProjectInspector())),
            CreateCommand(CreateProjectService(ProjectGenerator(), ProjectFileWriter(), WrapperBuildValidator())),
            InitCommand(InitProjectService(ProjectInspector(), ProjectFileWriter())),
            ValidateCommand(ValidateProjectService(ProjectInspector())),
            DepsCommand(
                DependenciesReportService(ProjectInspector(), DependencyReportBuilder()),
                DependencyEditService(
                    ProjectInspector(),
                    DependencyEditPlanner(),
                    ProjectFileEditor(),
                    WrapperBuildValidator(),
                ),
            ),
            GenerateCommand(
                GenerateFeatureService(
                    ProjectInspector(),
                    GenerationPlanBuilder(),
                    GenerationPlanApplier(),
                    WrapperBuildValidator(),
                ),
            ),
            MigrateCommand(MigrateProjectService(GenerationPlanBuilder(), GenerationPlanApplier())),
        )
    }

    override fun run() {
        if (currentContext.invokedSubcommand != null) {
            return
        }
        terminal.println("ACLI — Android Project Engineering CLI")
        terminal.println("Create. Configure. Engineer. Maintain.")
        terminal.println()
        terminal.println("No command selected. Run 'acli --help' to see available commands.")
    }
}

/**
 * Normalizes Clikt usage/parse errors to the documented automation exit code (`2`) while keeping
 * command-signaled exit codes (`1` operational, `3` blocking findings) unchanged.
 */
internal fun automationExitCode(error: CliktError): Int =
    if (error is UsageError && error.statusCode == 1) 2 else error.statusCode

fun main(args: Array<String>) {
    val command = AcliCommand()
    val exitCode = try {
        command.parse(args.toList())
        0
    } catch (error: CliktError) {
        command.echoFormattedHelp(error)
        automationExitCode(error)
    } catch (error: Exception) {
        System.err.println("Error: unexpected failure: ${error.message ?: error::class.simpleName}")
        4
    }
    kotlin.system.exitProcess(exitCode)
}
