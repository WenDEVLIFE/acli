package wendev.acli.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Provider

/**
 * Entry point for the `io.github.wendevlife.acli` Gradle plugin.
 *
 * Applied to the root project of an existing Android project; registers the `acli { }` extension
 * and the non-interactive tasks `acliSetup`, `acliDoctorFix`, `acliValidate`, and `acliMigrate`.
 * Selection inputs come from `-Pacli.*` project properties first, then the extension, then the
 * project's current `acli.yaml` selections.
 */
class AcliPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        if (project != project.rootProject) {
            throw GradleException("The io.github.wendevlife.acli plugin must be applied to the root project.")
        }
        val extension = project.extensions.create("acli", AcliExtension::class.java)
        val dryRunProvider: Provider<Boolean> = project.providers
            .gradleProperty("acli.dryRun")
            .map { raw ->
                when (raw.trim().lowercase()) {
                    "true" -> true
                    "false" -> false
                    else -> throw GradleException(
                        "Invalid value for -Pacli.dryRun: '$raw'; expected true or false.",
                    )
                }
            }
            .orElse(extension.dryRun)

        fun selectionProperty(name: String, fallback: Provider<String>): Provider<String> =
            project.providers.gradleProperty("acli.$name").orElse(fallback)

        project.tasks.register("acliSetup", AcliSetupTask::class.java) { task ->
            task.group = "acli"
            task.description = "Reconfigures Android project structure (database, networking, DI, state management, backend) via ACLI."
            task.projectRoot.set(project.layout.projectDirectory)
            task.dryRun.set(dryRunProvider)
            task.database.set(selectionProperty("database", extension.structure.database))
            task.networking.set(selectionProperty("networking", extension.structure.networking))
            task.di.set(selectionProperty("di", extension.structure.di))
            task.stateManagement.set(selectionProperty("stateManagement", extension.structure.stateManagement))
            task.backend.set(selectionProperty("backend", extension.structure.backend))
        }

        project.tasks.register("acliDoctorFix", AcliDoctorFixTask::class.java) { task ->
            task.group = "acli"
            task.description = "Applies catalogue-v1 deterministic acli.yaml remediation (doctor --fix) via ACLI."
            task.projectRoot.set(project.layout.projectDirectory)
            task.dryRun.set(dryRunProvider)
        }

        project.tasks.register("acliValidate", AcliValidateTask::class.java) { task ->
            task.group = "acli"
            task.description = "Runs ACLI compatibility/config/dependency validation (read-only)."
            task.projectRoot.set(project.layout.projectDirectory)
            task.dryRun.set(dryRunProvider)
        }

        project.tasks.register("acliMigrate", AcliMigrateTask::class.java) { task ->
            task.group = "acli"
            task.description = "Migrates acli.yaml through the versioned ACLI schema migration chain."
            task.projectRoot.set(project.layout.projectDirectory)
            task.dryRun.set(dryRunProvider)
        }
    }
}
