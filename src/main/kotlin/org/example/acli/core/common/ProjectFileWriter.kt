package org.example.acli.core.common

import org.example.acli.core.domain.ChangePlan
import org.example.acli.core.domain.PlannedFile
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission

/** Raised when one or more planned target paths already exist. */
class FileConflictException(val conflicts: List<String>) :
    RuntimeException("Refusing to overwrite existing paths: ${conflicts.joinToString()}")

/**
 * Applies a [ChangePlan] under a target root without silently overwriting existing files.
 *
 * All conflicts are checked before the first write. Individual files are written through a
 * temporary file in the destination directory and moved into place.
 */
class ProjectFileWriter {

    fun apply(targetRoot: Path, plan: ChangePlan): List<String> {
        val root = targetRoot.toAbsolutePath().normalize()
        val resolved = plan.files.map { file -> file to resolveDestination(root, file) }

        val conflicts = resolved.filter { (_, destination) -> Files.exists(destination) }
            .map { (file, _) -> file.relativePath }
        if (conflicts.isNotEmpty()) {
            throw FileConflictException(conflicts.sorted())
        }

        Files.createDirectories(root)
        for ((file, destination) in resolved) {
            val parent = destination.parent
            Files.createDirectories(parent)
            writeAtomically(parent, destination, file.content)
            if (file.relativePath == "gradlew") {
                makeExecutableIfSupported(destination)
            }
        }
        return resolved.map { (file, _) -> file.relativePath }
    }

    /** Writes a single relative file under [targetRoot], optionally replacing an existing file. */
    fun writeFile(
        targetRoot: Path,
        relativePath: String,
        content: ByteArray,
        overwrite: Boolean = false,
    ): String {
        val root = targetRoot.toAbsolutePath().normalize()
        val destination = resolveDestination(root, PlannedFile(relativePath, content))
        if (!overwrite && Files.exists(destination)) {
            throw FileConflictException(listOf(relativePath))
        }
        Files.createDirectories(root)
        val parent = destination.parent
        Files.createDirectories(parent)
        writeAtomically(parent, destination, content)
        if (relativePath == "gradlew") {
            makeExecutableIfSupported(destination)
        }
        return relativePath
    }

    private fun resolveDestination(root: Path, file: PlannedFile): Path {
        val relative = Paths.get(file.relativePath)
        require(!relative.isAbsolute && !relative.any { it.toString() == ".." }) {
            "Planned path escapes the target directory: ${file.relativePath}"
        }
        val destination = root.resolve(relative).normalize()
        require(destination.startsWith(root) && destination != root) {
            "Planned path escapes the target directory: ${file.relativePath}"
        }
        return destination
    }

    private fun writeAtomically(parent: Path, destination: Path, content: ByteArray) {
        val temp = Files.createTempFile(parent, ".acli-", ".tmp")
        try {
            Files.write(temp, content)
            try {
                Files.move(
                    temp,
                    destination,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: IOException) {
            Files.deleteIfExists(temp)
            throw error
        }
    }

    private fun makeExecutableIfSupported(path: Path) {
        try {
            val permissions = Files.getPosixFilePermissions(path).toMutableSet()
            permissions.add(PosixFilePermission.OWNER_EXECUTE)
            permissions.add(PosixFilePermission.GROUP_EXECUTE)
            permissions.add(PosixFilePermission.OTHERS_EXECUTE)
            Files.setPosixFilePermissions(path, permissions)
        } catch (_: UnsupportedOperationException) {
            // Non-POSIX file systems (for example Windows) do not track executable permissions.
        }
    }
}
