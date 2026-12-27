package wendev.acli.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Entry point for the `wendev.acli` Gradle plugin.
 *
 * ACLI-052 provides the module split and a valid extension/marker skeleton; the task surface
 * (`acliSetup`, `acliDoctorFix`, `acliValidate`, `acliMigrate`) is implemented in ACLI-053.
 */
class AcliPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.extensions.create("acli", AcliExtension::class.java)
    }
}
