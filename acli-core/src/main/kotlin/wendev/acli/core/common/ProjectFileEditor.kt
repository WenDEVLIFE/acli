package wendev.acli.core.common

import wendev.acli.core.domain.DependencyChangePlan
import wendev.acli.core.domain.PlannedEdit
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

fun interface AtomicFileWriter {
    fun write(path: Path, content: ByteArray)
}

class DefaultAtomicFileWriter : AtomicFileWriter {
    override fun write(path: Path, content: ByteArray) {
        AtomicFileWrites.write(path, content)
    }
}

/**
 * Applies planned text edits with conflict checks, atomic replacement and rollback on failure.
 */
class ProjectFileEditor(
    private val writer: AtomicFileWriter = DefaultAtomicFileWriter(),
) {

    fun apply(targetRoot: Path, plan: DependencyChangePlan): List<String> {
        val root = targetRoot.toAbsolutePath().normalize()
        val resolved = resolveEdits(root, plan)
        verifyUnchanged(resolved, useNewContent = false)

        val written = mutableListOf<Pair<Path, PlannedEdit>>()
        try {
            for ((path, edit) in resolved) {
                writer.write(path, edit.newContent.toByteArray(Charsets.UTF_8))
                written.add(path to edit)
            }
        } catch (error: IOException) {
            rollback(written)
            throw error
        }
        return resolved.map { (path, _) -> root.relativize(path).toString().replace('\\', '/') }
    }

    fun restore(targetRoot: Path, plan: DependencyChangePlan): List<String> {
        val root = targetRoot.toAbsolutePath().normalize()
        val resolved = resolveEdits(root, plan)
        verifyUnchanged(resolved, useNewContent = true)
        val restored = mutableListOf<Pair<Path, PlannedEdit>>()
        try {
            for ((path, edit) in resolved) {
                writer.write(path, edit.originalContent.toByteArray(Charsets.UTF_8))
                restored.add(path to edit)
            }
        } catch (error: IOException) {
            // Best-effort: try to put the edited content back so the failure is visible.
            runCatching {
                for ((path, edit) in restored) {
                    writer.write(path, edit.newContent.toByteArray(Charsets.UTF_8))
                }
            }
            throw error
        }
        return restored.map { (path, _) -> root.relativize(path).toString().replace('\\', '/') }
    }

    private fun resolveEdits(root: Path, plan: DependencyChangePlan): List<Pair<Path, PlannedEdit>> =
        plan.edits.map { edit ->
            val relative = Paths.get(edit.relativePath)
            require(!relative.isAbsolute && !relative.any { it.toString() == ".." }) {
                "Planned edit escapes the project root: ${edit.relativePath}"
            }
            val path = ProjectPaths.resolveInside(root, relative)
            requireNotNull(path) {
                "Planned edit escapes the project root: ${edit.relativePath}"
            }
            path to edit
        }

    private fun verifyUnchanged(
        resolved: List<Pair<Path, PlannedEdit>>,
        useNewContent: Boolean,
    ) {
        val conflicts = resolved.filter { (path, edit) ->
            if (!Files.isRegularFile(path)) {
                true
            } else {
                val expected = if (useNewContent) edit.newContent else edit.originalContent
                runCatching { Files.readString(path) }.getOrNull() != expected
            }
        }.map { (_, edit) -> edit.relativePath }
        if (conflicts.isNotEmpty()) {
            throw FileConflictException(conflicts)
        }
    }

    private fun rollback(written: List<Pair<Path, PlannedEdit>>) {
        for ((path, edit) in written.asReversed()) {
            runCatching { writer.write(path, edit.originalContent.toByteArray(Charsets.UTF_8)) }
        }
    }
}
