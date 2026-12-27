package wendev.acli.core.common

import wendev.acli.core.domain.ChangePlan
import wendev.acli.core.domain.PlannedFile
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.util.UUID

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
        val destination = ProjectPaths.resolveInside(root, relative)
        requireNotNull(destination) {
            "Planned path escapes the target directory: ${file.relativePath}"
        }
        return destination
    }

    private fun writeAtomically(parent: Path, destination: Path, content: ByteArray) {
        AtomicFileWrites.write(destination, content)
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

/**
 * Writes a file atomically through a sibling temporary file and move.
 *
 * The temporary file is created with the platform default permissions (honoring the process
 * umask) instead of `Files.createTempFile`'s owner-only mode, so generated files stay readable.
 * When the destination already exists its POSIX permissions are preserved across the replacement.
 */
internal object AtomicFileWrites {

    fun write(destination: Path, content: ByteArray) {
        val parent = destination.parent
        Files.createDirectories(parent)
        val existingPermissions = readPermissionsOrNull(destination)
        val temp = createTempSibling(parent)
        try {
            Files.write(temp, content)
            if (existingPermissions != null) {
                setPermissionsOrIgnore(temp, existingPermissions)
            }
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

    private fun createTempSibling(parent: Path): Path {
        repeat(MAX_TEMP_ATTEMPTS) {
            val candidate = parent.resolve(".acli-${UUID.randomUUID()}.tmp")
            try {
                Files.createFile(candidate)
                return candidate
            } catch (_: FileAlreadyExistsException) {
                // Extremely unlikely name collision; try another name.
            }
        }
        throw IOException("Could not create a temporary file in $parent")
    }

    private fun readPermissionsOrNull(path: Path): Set<PosixFilePermission>? =
        try {
            if (Files.exists(path)) Files.getPosixFilePermissions(path) else null
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: IOException) {
            null
        }

    private fun setPermissionsOrIgnore(path: Path, permissions: Set<PosixFilePermission>) {
        try {
            Files.setPosixFilePermissions(path, permissions)
        } catch (_: UnsupportedOperationException) {
            // Non-POSIX file systems do not track POSIX permissions.
        } catch (_: IOException) {
            // Best effort: keep the default permissions rather than failing the write.
        }
    }

    private const val MAX_TEMP_ATTEMPTS = 16
}
