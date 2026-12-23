package org.example.acli.core.common

import org.example.acli.core.domain.GenerationChange
import org.example.acli.core.domain.GenerationChangePlan
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.GenerationCreate
import org.example.acli.core.domain.GenerationDelete
import org.example.acli.core.domain.GenerationUpdate
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Applies a [GenerationChangePlan] with preflight conflict checks, atomic writes, and rollback.
 *
 * All conflicts are checked before the first change. If a later write/delete fails, earlier
 * changes are reverted. [restore] reverts an applied plan when post-change validation fails.
 */
class GenerationPlanApplier(
    private val writer: AtomicFileWriter = DefaultAtomicFileWriter(),
) {

    fun apply(targetRoot: Path, plan: GenerationChangePlan): List<String> {
        val root = targetRoot.toAbsolutePath().normalize()
        val resolved = resolve(root, plan)
        preflight(resolved)

        val applied = mutableListOf<Pair<GenerationChange, Path>>()
        try {
            for ((change, path) in resolved) {
                applyChange(change, path)
                applied.add(change to path)
            }
        } catch (error: IOException) {
            revertAll(applied)
            throw error
        }
        return resolved.map { (change, _) -> change.relativePath }
    }

    fun restore(targetRoot: Path, plan: GenerationChangePlan): List<String> {
        val root = targetRoot.toAbsolutePath().normalize()
        val resolved = resolve(root, plan)
        verifyPostState(resolved)

        val reverted = mutableListOf<Pair<GenerationChange, Path>>()
        try {
            for ((change, path) in resolved.asReversed()) {
                revertChange(change, path)
                reverted.add(change to path)
            }
        } catch (error: IOException) {
            // Best-effort: re-apply changes that were already reverted so the failure is visible.
            for ((change, path) in reverted.asReversed()) {
                runCatching { applyChange(change, path) }
            }
            throw error
        }
        return resolved.map { (change, _) -> change.relativePath }
    }

    private fun resolve(root: Path, plan: GenerationChangePlan): List<Pair<GenerationChange, Path>> =
        plan.changes.map { change ->
            val relative = Paths.get(change.relativePath)
            if (relative.isAbsolute || relative.any { it.toString() == ".." }) {
                throw GenerationConflictException("Planned path escapes the project root: ${change.relativePath}")
            }
            val path = root.resolve(relative).normalize()
            if (!path.startsWith(root) || path == root) {
                throw GenerationConflictException("Planned path escapes the project root: ${change.relativePath}")
            }
            change to path
        }

    private fun preflight(resolved: List<Pair<GenerationChange, Path>>) {
        val conflicts = mutableListOf<String>()
        for ((change, path) in resolved) {
            when (change) {
                is GenerationCreate -> if (Files.exists(path)) {
                    conflicts.add("File already exists: ${change.relativePath}")
                }
                is GenerationUpdate -> when {
                    !Files.isRegularFile(path) -> conflicts.add("File not found: ${change.relativePath}")
                    readTextOrNull(path) != change.originalContent ->
                        conflicts.add("File changed since planning: ${change.relativePath}")
                }
                is GenerationDelete -> when {
                    !Files.isRegularFile(path) -> conflicts.add("File not found: ${change.relativePath}")
                    readTextOrNull(path) != change.originalContent ->
                        conflicts.add("File changed since planning: ${change.relativePath}")
                }
            }
        }
        if (conflicts.isNotEmpty()) {
            throw GenerationConflictException("Generation plan cannot be applied: ${conflicts.joinToString("; ")}")
        }
    }

    private fun verifyPostState(resolved: List<Pair<GenerationChange, Path>>) {
        val conflicts = mutableListOf<String>()
        for ((change, path) in resolved) {
            when (change) {
                is GenerationCreate -> if (!Files.isRegularFile(path)) {
                    conflicts.add("Created file is missing: ${change.relativePath}")
                }
                is GenerationUpdate -> when {
                    !Files.isRegularFile(path) -> conflicts.add("Updated file is missing: ${change.relativePath}")
                    readTextOrNull(path) != change.newContent ->
                        conflicts.add("Updated file changed since apply: ${change.relativePath}")
                }
                is GenerationDelete -> if (Files.exists(path)) {
                    conflicts.add("Deleted file exists again: ${change.relativePath}")
                }
            }
        }
        if (conflicts.isNotEmpty()) {
            throw GenerationConflictException("Generation plan cannot be restored: ${conflicts.joinToString("; ")}")
        }
    }

    private fun applyChange(change: GenerationChange, path: Path) {
        when (change) {
            is GenerationCreate -> writer.write(path, change.content)
            is GenerationUpdate -> writer.write(path, change.newContent.toByteArray(Charsets.UTF_8))
            is GenerationDelete -> Files.delete(path)
        }
    }

    private fun revertChange(change: GenerationChange, path: Path) {
        when (change) {
            is GenerationCreate -> Files.deleteIfExists(path)
            is GenerationUpdate -> writer.write(path, change.originalContent.toByteArray(Charsets.UTF_8))
            is GenerationDelete -> writer.write(path, change.originalContent.toByteArray(Charsets.UTF_8))
        }
    }

    private fun revertAll(applied: List<Pair<GenerationChange, Path>>) {
        for ((change, path) in applied.asReversed()) {
            runCatching { revertChange(change, path) }
        }
    }

    private fun readTextOrNull(path: Path): String? =
        try {
            Files.readString(path)
        } catch (_: IOException) {
            null
        }
}
