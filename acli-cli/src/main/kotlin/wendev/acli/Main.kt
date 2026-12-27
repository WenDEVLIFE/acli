
package wendev.acli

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
import wendev.acli.cli.CreateCommand
import wendev.acli.cli.TerminalUi
import wendev.acli.cli.DepsCommand
import wendev.acli.cli.DoctorCommand
import wendev.acli.cli.GenerateCommand
import wendev.acli.cli.InitCommand
import wendev.acli.cli.InspectCommand
import wendev.acli.cli.MigrateCommand
import wendev.acli.cli.SetupCommand
import wendev.acli.cli.ValidateCommand
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.DependenciesReportService
import wendev.acli.core.application.DependencyEditService
import wendev.acli.core.application.DoctorService
import wendev.acli.core.application.GenerateFeatureService
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.application.InspectProjectService
import wendev.acli.core.application.MigrateProjectService
import wendev.acli.core.application.RemediationService
import wendev.acli.core.application.SetupService
import wendev.acli.core.application.ValidateProjectService
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileEditor
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.engines.dependency.DependencyEditPlanner
import wendev.acli.engines.dependency.DependencyReportBuilder
import wendev.acli.engines.generator.GenerationPlanBuilder
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.WrapperBuildValidator
import wendev.acli.engines.project.ProjectInspector


class AcliCommand : CliktCommand(name = "acli") {

    override fun help(context: Context): String =
        "Android Project Engineering CLI."

    init {
        context {
            terminal = Terminal()
        }

        versionOption(AcliVersion.current)
        val inspector = ProjectInspector()
        val validateService = ValidateProjectService(inspector)
        val doctorService = DoctorService(inspector, validateService)
        subcommands(
            DoctorCommand(doctorService, RemediationService(inspector = inspector, doctorService = doctorService)),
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
            SetupCommand(
                SetupService(
                    inspector = inspector,
                    buildValidator = WrapperBuildValidator(),
                ),
            ),
        )
    }

    override fun run() {
        if (currentContext.invokedSubcommand != null) {
            return
        }
        terminal.println(
            "${TerminalUi.brand("ACLI")} ${TerminalUi.muted("—")} " +
                TerminalUi.title("Android Project Engineering CLI"),
        )
        terminal.println(TerminalUi.muted("Create. Configure. Engineer. Maintain."))
        terminal.println(TerminalUi.rule())
        terminal.println(
            "${TerminalUi.warning("No command selected.")} Run '${TerminalUi.accent("acli --help")}' " +
                "to see available commands.",
        )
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
