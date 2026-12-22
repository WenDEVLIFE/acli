package org.example.acli.core.application

import org.example.acli.core.common.FileConflictException
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.ChangePlan
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import java.nio.file.Files
import java.nio.file.Path

class InvalidProjectRequestException(message: String) : RuntimeException(message)

class TargetConflictException(val conflicts: List<String>) :
    RuntimeException("Target directory is not empty: ${conflicts.joinToString()}")

data class CreateProjectRequest(
    val targetDirectory: Path,
    val spec: ProjectSpec,
    val dryRun: Boolean = false,
)

data class CreateProjectResult(
    val targetDirectory: Path,
    val files: List<String>,
    val dryRun: Boolean,
)

/** Orchestrates validated project creation through the generator and safe-write boundary. */
class CreateProjectService(
    private val generator: ProjectGenerator,
    private val fileWriter: ProjectFileWriter,
) {

    fun plan(request: CreateProjectRequest): ChangePlan {
        val spec = validate(request.spec)
        return generator.generate(spec)
    }

    fun create(request: CreateProjectRequest): CreateProjectResult {
        val spec = validate(request.spec)
        val root = request.targetDirectory.toAbsolutePath().normalize()
        if (root.parent == null) {
            throw InvalidProjectRequestException("Target directory cannot be a file-system root: $root")
        }
        checkTargetAvailable(root)
        val plan = generator.generate(spec)
        val files = if (request.dryRun) {
            plan.files.map { it.relativePath }
        } else {
            try {
                fileWriter.apply(root, plan)
            } catch (error: FileConflictException) {
                throw TargetConflictException(error.conflicts)
            }
        }
        return CreateProjectResult(root, files, request.dryRun)
    }

    private fun checkTargetAvailable(root: Path) {
        if (!Files.exists(root)) {
            return
        }
        if (!Files.isDirectory(root)) {
            throw TargetConflictException(listOf(root.fileName?.toString() ?: root.toString()))
        }
        val entries = Files.list(root).use { stream -> stream.map { it.fileName.toString() }.toList() }
        if (entries.isNotEmpty()) {
            throw TargetConflictException(entries.sorted())
        }
    }

    private fun validate(spec: ProjectSpec): ProjectSpec {
        val projectName = ProjectValidation.requireValidProjectName(spec.projectName)
        val packageName = ProjectValidation.requireValidPackageName(spec.packageName)
        val applicationId = ProjectValidation.requireValidApplicationId(spec.applicationId)
        ProjectValidation.requireSupportedCreateCombination(spec.language, spec.ui)
        return spec.copy(
            projectName = projectName,
            packageName = packageName,
            applicationId = applicationId,
        )
    }
}
