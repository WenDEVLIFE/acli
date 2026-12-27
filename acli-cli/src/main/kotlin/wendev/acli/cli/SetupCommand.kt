package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import wendev.acli.core.application.InvalidProjectRequestException
import wendev.acli.core.application.SetupConflictException
import wendev.acli.core.application.SetupResult
import wendev.acli.core.application.SetupService
import wendev.acli.core.application.SetupTargetState
import wendev.acli.core.application.SetupUnsupportedException
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.project.ProjectInspectionException
import java.nio.file.Path
import java.nio.file.Paths

/** `acli setup` — guided project structure selection and safe reconfiguration. */
class SetupCommand(
    private val service: SetupService,
    private val interactiveOverride: Boolean? = null,
    private val readLine: (() -> String?)? = null,
) : CliktCommand(name = "setup") {

    override fun help(context: Context): String =
        "Configure or reconfigure project structure (database, networking, DI, state management, backend) safely."

    private val path: String by argument(
        name = "path",
        help = "Project directory to configure (defaults to the current directory)",
    ).default(".")
    private val database by option("--database", help = "Database option: none, room, or datastore")
        .choice("none", "room", "datastore")
    private val networking by option("--networking", help = "Networking option: none, retrofit, or ktor")
        .choice("none", "retrofit", "ktor")
    private val di by option("--di", help = "DI option: none, hilt, or koin")
        .choice("none", "hilt", "koin")
    private val state by option(
        "--state",
        help = "State management option: none, viewmodel, orbit, molecule, or ballast",
    ).choice("none", "viewmodel", "orbit", "molecule", "ballast")
    private val backend by option("--backend", help = "Backend option: none, firebase, or supabase")
        .choice("none", "firebase", "supabase")
    private val name by option("--name", help = "New project name (create-new-project flow)")
    private val packageName by option("--package", help = "New project package/namespace (create-new-project flow)")
    private val applicationId by option("--application-id", help = "New project application ID (defaults to --package)")
    private val language by option("--language", help = "New project language: kotlin or java")
        .choice("kotlin", "java")
    private val ui by option("--ui", help = "New project UI toolkit: compose or xml")
        .choice("compose", "xml")
    private val dryRun by option("--dry-run", help = "Show planned changes without writing").flag()
    private val validate by option("--validate", help = "Build and test the project with its own Gradle wrapper").flag()
    private val json by option("--json", help = "Emit a single machine-readable JSON document on stdout").flag()

    override fun run() {
        val target = Paths.get(path)
        val hasExplicitSelections =
            database != null || networking != null || di != null || state != null || backend != null
        val interactiveTerminal = interactiveOverride ?: terminal.terminalInfo.interactive
        val interactiveMode = interactiveTerminal && !json && !hasExplicitSelections

        val state = try {
            service.inspectTarget(target)
        } catch (error: SetupConflictException) {
            throw CliktError(error.message ?: "Setup target conflict", statusCode = 1)
        } catch (error: SetupUnsupportedException) {
            throw CliktError(error.message ?: "Unsupported setup target", statusCode = 2)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to inspect target", statusCode = 1)
        }
        if (state is SetupTargetState.ExistingAndroid && state.language != ProjectLanguage.KOTLIN) {
            throw CliktError(
                "Guided structure setup requires a Kotlin project; Java projects are not supported.",
                statusCode = 2,
            )
        }

        if (!interactiveMode && !hasExplicitSelections) {
            throw CliktError(
                "Non-interactive setup requires explicit selection flags: " +
                    "--database, --networking, --di, --state, and/or --backend.",
                statusCode = 2,
            )
        }

        val spec = if (state is SetupTargetState.NewProject) {
            buildCreateSpec(state) ?: throw CliktError(
                "New project setup requires --name, --package, --language, and --ui in non-interactive mode.",
                statusCode = 2,
            )
        } else {
            null
        }
        val selections = if (interactiveMode) {
            promptInteractive(state, target)
        } else {
            nonInteractiveSelections(state)
        }

        if (interactiveMode && !dryRun) {
            val preview = executeSetup(target, selections, spec, dryRun = true, validate = false)
            renderHuman(preview)
            if (!confirmApply()) {
                echo(TerminalUi.warning("Setup cancelled; no changes were written."))
                return
            }
        }

        val result = executeSetup(target, selections, spec, dryRun, validate)
        if (json) {
            echo(setupJson(result).render())
            finishIfNeeded(result)
        } else {
            renderHuman(result)
            finishIfNeeded(result)
        }
    }

    private fun nonInteractiveSelections(
        targetState: SetupTargetState,
    ): AcliStructureConfig {
        val base = (targetState as? SetupTargetState.ExistingAndroid)?.currentSelections ?: AcliStructureConfig()
        return base.copy(
            database = database?.let { DatabaseOption.fromId(it)!! } ?: base.database,
            networking = networking?.let { NetworkingOption.fromId(it)!! } ?: base.networking,
            di = di?.let { DiOption.fromId(it)!! } ?: base.di,
            stateManagement = state?.let { StateManagementOption.fromId(it)!! } ?: base.stateManagement,
            backend = backend?.let { BackendOption.fromId(it)!! } ?: base.backend,
        )
    }

    private fun promptInteractive(state: SetupTargetState, target: Path): AcliStructureConfig {
        val current = (state as? SetupTargetState.ExistingAndroid)?.currentSelections ?: AcliStructureConfig()
        echo(TerminalUi.title("ACLI guided setup"))
        echo(TerminalUi.keyValue("Target", target.toAbsolutePath().normalize().toString()))
        echo(TerminalUi.rule())
        if (state is SetupTargetState.ExistingAndroid) {
            echo(
                "Current structure: database=${current.database.id}, networking=${current.networking.id}, " +
                    "di=${current.di.id}, stateManagement=${current.stateManagement.id}, backend=${current.backend.id}",
            )
        }
        val databaseChoice = promptChoice(
            "Database (none, room, datastore)",
            DatabaseOption.entries.map { it.id },
            current.database.id,
        )
        val networkingChoice = promptChoice(
            "Networking (none, retrofit, ktor)",
            NetworkingOption.entries.map { it.id },
            current.networking.id,
        )
        val diChoice = promptChoice(
            "Dependency injection (none, hilt, koin)",
            DiOption.entries.map { it.id },
            current.di.id,
        )
        val stateChoice = promptChoice(
            "State management (${StateManagementOption.entries.joinToString(", ") { it.id }})",
            StateManagementOption.entries.map { it.id },
            current.stateManagement.id,
        )
        val backendChoice = promptChoice(
            "Backend (${BackendOption.entries.joinToString(", ") { it.id }})",
            BackendOption.entries.map { it.id },
            current.backend.id,
        )
        return AcliStructureConfig(
            database = DatabaseOption.fromId(databaseChoice)!!,
            networking = NetworkingOption.fromId(networkingChoice)!!,
            di = DiOption.fromId(diChoice)!!,
            stateManagement = StateManagementOption.fromId(stateChoice)!!,
            backend = BackendOption.fromId(backendChoice)!!,
        )
    }

    private fun promptChoice(label: String, options: List<String>, default: String): String {
        while (true) {
            echo("$label [default: $default]: ${options.mapIndexed { index, option -> "${index + 1}) $option" }.joinToString("  ")}")
            val input = (readInput() ?: throw CliktError("Interactive input unavailable.", statusCode = 2)).trim()
            if (input.isEmpty()) {
                return default
            }
            input.toIntOrNull()?.let { number ->
                if (number in 1..options.size) {
                    return options[number - 1]
                }
            }
            if (input in options) {
                return input
            }
            echo(TerminalUi.warning("Invalid choice '$input'; enter a number from 1 to ${options.size} or an option name."))
        }
    }

    private fun buildCreateSpec(state: SetupTargetState.NewProject): ProjectSpec? {
        if (!interactiveModeForNewProject()) {
            val nameValue = name ?: return null
            val packageValue = packageName ?: return null
            val languageValue = language ?: return null
            val uiValue = ui ?: return null
            return ProjectSpec(
                projectName = nameValue,
                packageName = packageValue,
                applicationId = applicationId ?: packageValue,
                language = if (languageValue == "kotlin") ProjectLanguage.KOTLIN else ProjectLanguage.JAVA,
                ui = if (uiValue == "compose") UiToolkit.COMPOSE else UiToolkit.XML,
            )
        }
        val nameDefault = name ?: ""
        val projectName = promptRequired("Project name", nameDefault)
        val defaultPackage = packageName ?: "com.example.app"
        val projectPackage = promptRequired("Package", defaultPackage)
        val appId = promptDefault("Application ID", applicationId ?: projectPackage)
        val languageValue = promptChoice("Language", listOf("kotlin", "java"), language ?: "kotlin")
        val uiValue = promptChoice("UI toolkit", listOf("compose", "xml"), ui ?: "compose")
        return ProjectSpec(
            projectName = projectName,
            packageName = projectPackage,
            applicationId = appId,
            language = if (languageValue == "kotlin") ProjectLanguage.KOTLIN else ProjectLanguage.JAVA,
            ui = if (uiValue == "compose") UiToolkit.COMPOSE else UiToolkit.XML,
        )
    }

    private fun interactiveModeForNewProject(): Boolean = (interactiveOverride ?: terminal.terminalInfo.interactive) &&
        !json && !(database != null || networking != null || di != null || state != null || backend != null)

    private fun readInput(): String? = readLine?.invoke() ?: terminal.readLineOrNull(false)

    private fun promptRequired(label: String, default: String): String {
        while (true) {
            echo(if (default.isBlank()) "$label:" else "$label [default: $default]:")
            val input = (readInput() ?: throw CliktError("Interactive input unavailable.", statusCode = 2)).trim()
            val value = if (input.isEmpty()) default else input
            if (value.isNotBlank()) {
                return value
            }
            echo(TerminalUi.warning("$label must not be blank."))
        }
    }

    private fun promptDefault(label: String, default: String): String {
        echo("$label [default: $default]:")
        val input = (readInput() ?: throw CliktError("Interactive input unavailable.", statusCode = 2)).trim()
        return if (input.isEmpty()) default else input
    }

    private fun confirmApply(): Boolean {
        echo("Apply these setup changes? [y/N]:")
        val input = (readInput() ?: return false).trim().lowercase()
        return input == "y" || input == "yes"
    }

    private fun executeSetup(
        target: Path,
        selections: AcliStructureConfig,
        spec: ProjectSpec?,
        dryRun: Boolean,
        validate: Boolean,
    ): SetupResult =
        try {
            service.execute(target, selections, spec, dryRun, validate)
        } catch (error: SetupConflictException) {
            throw CliktError(error.message ?: "Setup conflict", statusCode = 1)
        } catch (error: SetupUnsupportedException) {
            throw CliktError(error.message ?: "Unsupported setup", statusCode = 2)
        } catch (error: GenerationConflictException) {
            throw CliktError(error.message ?: "Setup conflict", statusCode = 1)
        } catch (error: InvalidProjectRequestException) {
            throw CliktError(error.message ?: "Invalid project request", statusCode = 2)
        } catch (error: ProjectInspectionException) {
            throw CliktError(error.message ?: "Unable to inspect target", statusCode = 1)
        }

    private fun finishIfNeeded(result: SetupResult) {
        if (result.rolledBack) {
            throw CliktError(result.failureMessage ?: "Setup validation failed; changes were restored.", statusCode = 1)
        }
    }

    private fun renderHuman(result: SetupResult) {
        if (!echoAlreadyStarted(result)) {
            echo(TerminalUi.title("ACLI guided setup"))
            echo(TerminalUi.keyValue("Target", result.target.toAbsolutePath().normalize().toString()))
            echo(TerminalUi.keyValue("Mode", result.mode))
            echo(TerminalUi.rule())
            echo(
                "Current structure: database=${result.currentSelections.database.id}, " +
                    "networking=${result.currentSelections.networking.id}, di=${result.currentSelections.di.id}, " +
                    "stateManagement=${result.currentSelections.stateManagement.id}, " +
                    "backend=${result.currentSelections.backend.id}",
            )
        }
        echo(
            "Selected structure: database=${result.selections.database.id}, " +
                "networking=${result.selections.networking.id}, di=${result.selections.di.id}, " +
                "stateManagement=${result.selections.stateManagement.id}, " +
                "backend=${result.selections.backend.id}",
        )
        when (result.result) {
            "no-op" -> echo(TerminalUi.success("No changes needed."))
            "dry-run" -> {
                echo("${TerminalUi.warning("Dry run:")} ${result.changes.size} planned change(s):")
                result.changes.forEach { echo("  $it") }
            }
            "rolled-back" -> {
                echo("${TerminalUi.error("Rolled back")} ${result.changes.size} change(s) after failed validation:")
                result.changes.forEach { echo("  $it") }
            }
            else -> {
                echo("${TerminalUi.success("Applied")} ${result.changes.size} change(s):")
                result.changes.forEach { echo("  $it") }
            }
        }
        result.guidance.forEach { note -> echo(TerminalUi.warning(note)) }
        result.buildValidation?.let { validation ->
            echo("${TerminalUi.label("Build validation:")} ${TerminalUi.status(validation.status)}")
            if (validation.command.isNotEmpty()) {
                echo("  ${TerminalUi.label("Command:")} ${validation.command.joinToString(" ")}")
            }
            validation.exitCode?.let { echo("  ${TerminalUi.label("Exit code:")} $it") }
            validation.reason?.let { echo("  ${TerminalUi.label("Reason:")} $it") }
        }
        result.failureMessage?.let { echo(TerminalUi.error(it)) }
    }

    private fun echoAlreadyStarted(result: SetupResult): Boolean = false

    private fun setupJson(result: SetupResult): JsonValue =
        Json.obj(
            "schemaVersion" to Json.num(AutomationJson.SCHEMA_VERSION),
            "command" to Json.str("setup"),
            "target" to Json.str(AutomationJson.targetPath(result.target)),
            "mode" to Json.str(result.mode),
            "result" to Json.str(result.result),
            "dryRun" to Json.bool(result.dryRun),
            "currentSelections" to selectionsJson(result.currentSelections),
            "selections" to selectionsJson(result.selections),
            "changes" to Json.arr(result.changes.map { Json.str(it) }),
            "rolledBack" to Json.bool(result.rolledBack),
            "failureMessage" to Json.nullableStr(result.failureMessage),
            "configFile" to Json.str(result.configFile),
            "buildValidation" to AutomationJson.buildValidationJson(result.buildValidation),
        )

    private fun selectionsJson(selection: AcliStructureConfig): JsonValue =
        Json.obj(
            "database" to Json.str(selection.database.id),
            "networking" to Json.str(selection.networking.id),
            "di" to Json.str(selection.di.id),
            "stateManagement" to Json.str(selection.stateManagement.id),
            "backend" to Json.str(selection.backend.id),
        )
}
