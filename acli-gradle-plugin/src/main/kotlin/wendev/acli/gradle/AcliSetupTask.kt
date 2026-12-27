package wendev.acli.gradle

import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import wendev.acli.core.application.SetupConflictException
import wendev.acli.core.application.SetupService
import wendev.acli.core.application.SetupTargetState
import wendev.acli.core.application.SetupUnsupportedException
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.engines.project.ProjectInspectionException

/**
 * `acliSetup` — reconfigures an existing Android project's structure through the ACLI core service.
 *
 * Non-interactive: selections come from the `acli.structure` extension and `-Pacli.*` properties;
 * unspecified groups preserve the current `acli.yaml` selections. Never runs a wrapper build.
 */
@DisableCachingByDefault(because = "Mutates project files in place; always-run and idempotent")
abstract class AcliSetupTask : AcliTask() {

    @get:Input
    @get:Optional
    abstract val database: Property<String>

    @get:Input
    @get:Optional
    abstract val networking: Property<String>

    @get:Input
    @get:Optional
    abstract val di: Property<String>

    @get:Input
    @get:Optional
    abstract val stateManagement: Property<String>

    @get:Input
    @get:Optional
    abstract val backend: Property<String>

    @TaskAction
    fun configureProject() {
        val root = rootPath()
        val service = SetupService(
            buildValidator = BuildValidator {
                BuildValidationResult.notRun(
                    reason = "Gradle plugin tasks do not run wrapper validation.",
                    command = emptyList(),
                )
            },
        )
        val state = try {
            service.inspectTarget(root)
        } catch (error: SetupConflictException) {
            throw GradleException(error.message ?: "Setup target conflict.", error)
        } catch (error: SetupUnsupportedException) {
            throw GradleException(error.message ?: "Unsupported setup target.", error)
        } catch (error: ProjectInspectionException) {
            throw GradleException(error.message ?: "Unable to inspect setup target.", error)
        }
        val existing = when (state) {
            is SetupTargetState.ExistingAndroid -> state
            is SetupTargetState.NewProject -> throw GradleException(
                "ACLI Gradle setup requires an existing Android project at $root; " +
                    "use `acli setup <directory>` or `acli create` to create a new project.",
            )
        }
        if (existing.language != ProjectLanguage.KOTLIN) {
            throw GradleException("Guided structure setup requires a Kotlin project; Java projects are not supported.")
        }
        val current = existing.currentSelections
        val selected = current.copy(
            database = selectOption("database", database.orNull, DatabaseOption.entries, { it.id }, DatabaseOption::fromId)
                ?: current.database,
            networking = selectOption("networking", networking.orNull, NetworkingOption.entries, { it.id }, NetworkingOption::fromId)
                ?: current.networking,
            di = selectOption("di", di.orNull, DiOption.entries, { it.id }, DiOption::fromId)
                ?: current.di,
            stateManagement = selectOption(
                "stateManagement",
                stateManagement.orNull,
                StateManagementOption.entries,
                { it.id },
                StateManagementOption::fromId,
            ) ?: current.stateManagement,
            backend = selectOption("backend", backend.orNull, BackendOption.entries, { it.id }, BackendOption::fromId)
                ?: current.backend,
        )
        val result = try {
            service.execute(root, selected, createSpec = null, dryRun = dryRun.get(), validate = false)
        } catch (error: SetupConflictException) {
            throw GradleException(error.message ?: "Setup conflict.", error)
        } catch (error: SetupUnsupportedException) {
            throw GradleException(error.message ?: "Unsupported setup selection.", error)
        } catch (error: GenerationConflictException) {
            throw GradleException(error.message ?: "Setup change conflict.", error)
        }

        logger.lifecycle("ACLI guided setup")
        logger.lifecycle("Target: ${result.target}")
        logger.lifecycle("Mode: ${result.mode}")
        logger.lifecycle("Current structure: ${describe(result.currentSelections)}")
        logger.lifecycle("Selected structure: ${describe(result.selections)}")
        when {
            result.changes.isEmpty() -> logger.lifecycle("No changes needed.")
            result.dryRun -> {
                logger.lifecycle("Dry run: ${result.changes.size} planned change(s):")
                result.changes.forEach { logger.lifecycle("  $it") }
            }
            else -> {
                logger.lifecycle("Applied ${result.changes.size} change(s):")
                result.changes.forEach { logger.lifecycle("  $it") }
            }
        }
        result.guidance.forEach { logger.lifecycle(it) }
        if (result.rolledBack || result.failureMessage != null) {
            throw GradleException(result.failureMessage ?: "Setup changes were rolled back.")
        }
    }

    private fun <E> selectOption(
        name: String,
        raw: String?,
        entries: List<E>,
        id: (E) -> String,
        fromId: (String) -> E?,
    ): E? {
        if (raw == null) {
            return null
        }
        val trimmed = raw.trim()
        return fromId(trimmed) ?: throw GradleException(
            "Invalid value for -Pacli.$name: '$raw'; expected one of ${entries.joinToString(", ") { id(it) }}.",
        )
    }
}
