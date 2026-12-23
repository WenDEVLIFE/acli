package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.FileConflictException
import org.example.acli.core.common.ProjectFileEditor
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.DependencyChangePlan
import org.example.acli.core.domain.DependencyEditConflictException
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.engines.dependency.DependencyEditPlanner
import org.example.acli.engines.project.ProjectInspector
import java.io.IOException
import java.nio.file.Path

data class DependencyEditResult(
    val plan: DependencyChangePlan,
    val dryRun: Boolean,
    val applied: Boolean,
    val rolledBack: Boolean,
    val buildValidation: BuildValidationResult? = null,
)

/** Orchestrates planned dependency and Version Catalog edits with rollback on failed validation. */
class DependencyEditService(
    private val inspector: ProjectInspector,
    private val planner: DependencyEditPlanner,
    private val editor: ProjectFileEditor,
    private val buildValidator: BuildValidator,
) {

    fun addDependency(
        target: Path,
        coordinate: String,
        module: String?,
        configuration: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, snapshot ->
        planner.addLiteralDependency(root, snapshot, module, configuration, coordinate)
    }

    fun removeDependency(
        target: Path,
        coordinate: String,
        module: String?,
        configuration: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, snapshot ->
        planner.removeLiteralDependency(root, snapshot, module, configuration, coordinate)
    }

    fun updateDependency(
        target: Path,
        artifact: String,
        newVersion: String,
        module: String?,
        configuration: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, snapshot ->
        planner.updateLiteralDependency(root, snapshot, module, configuration, artifact, newVersion)
    }

    fun addCatalogEntry(
        target: Path,
        coordinate: String,
        alias: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, _ ->
        planner.addCatalogEntry(root, coordinate, alias)
    }

    fun updateCatalogEntry(
        target: Path,
        alias: String,
        newVersion: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, _ ->
        planner.updateCatalogEntry(root, alias, newVersion)
    }

    fun removeCatalogEntry(
        target: Path,
        alias: String,
        dryRun: Boolean,
        validate: Boolean,
    ): DependencyEditResult = execute(target, dryRun, validate) { root, _ ->
        planner.removeCatalogEntry(root, alias)
    }

    private fun execute(
        target: Path,
        dryRun: Boolean,
        validate: Boolean,
        computePlan: (Path, ProjectSnapshot) -> DependencyChangePlan,
    ): DependencyEditResult {
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        val plan = computePlan(root, snapshot)
        if (dryRun) {
            return DependencyEditResult(plan = plan, dryRun = true, applied = false, rolledBack = false)
        }
        try {
            editor.apply(root, plan)
        } catch (error: FileConflictException) {
            throw DependencyEditConflictException(
                "Project file changed after planning: ${error.conflicts.joinToString()}. Re-run the command.",
            )
        } catch (error: IOException) {
            throw DependencyEditConflictException("Could not write planned changes: ${error.message}")
        }
        if (!validate) {
            return DependencyEditResult(plan = plan, dryRun = false, applied = true, rolledBack = false)
        }
        val validation = buildValidator.validate(root)
        if (validation.status == BuildValidationStatus.FAILED) {
            try {
                editor.restore(root, plan)
            } catch (error: Exception) {
                throw DependencyEditConflictException(
                    "Build validation failed and changes could not be rolled back: ${error.message}",
                )
            }
            return DependencyEditResult(
                plan = plan,
                dryRun = false,
                applied = false,
                rolledBack = true,
                buildValidation = validation,
            )
        }
        return DependencyEditResult(
            plan = plan,
            dryRun = false,
            applied = true,
            rolledBack = false,
            buildValidation = validation,
        )
    }
}
