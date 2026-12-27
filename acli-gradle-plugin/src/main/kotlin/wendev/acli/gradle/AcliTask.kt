package wendev.acli.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import wendev.acli.core.domain.AcliStructureConfig
import java.nio.file.Path

/** Shared inputs and helpers for ACLI Gradle tasks (configuration-cache friendly). */
abstract class AcliTask : DefaultTask() {
    @get:Internal
    abstract val projectRoot: DirectoryProperty

    @get:Input
    abstract val dryRun: Property<Boolean>

    protected fun rootPath(): Path = projectRoot.get().asFile.toPath().toAbsolutePath().normalize()

    protected fun describe(config: AcliStructureConfig): String =
        "database=${config.database.id}, networking=${config.networking.id}, di=${config.di.id}, " +
            "stateManagement=${config.stateManagement.id}, backend=${config.backend.id}"

    protected fun failWith(message: String?, cause: Throwable? = null): Nothing =
        throw if (cause == null) GradleException(message ?: "ACLI task failed.") else GradleException(message ?: "ACLI task failed.", cause)
}
