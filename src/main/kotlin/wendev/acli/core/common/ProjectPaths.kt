package wendev.acli.core.common

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Resolves paths under a project root and rejects escapes, including symlink escapes.
 */
internal object ProjectPaths {

    /**
     * Resolves [relative] under [root] and returns the normalized path when it stays inside the
     * root both lexically and after resolving symlinks on existing ancestors. Returns `null` when
     * the path escapes the root or cannot be verified.
     */
    fun resolveInside(root: Path, relative: Path): Path? {
        val normalizedRoot = root.toAbsolutePath().normalize()
        val candidate = normalizedRoot.resolve(relative).normalize()
        if (!candidate.startsWith(normalizedRoot) || candidate == normalizedRoot) {
            return null
        }
        val realRoot = existingAncestorRealPath(normalizedRoot) ?: return null
        val realCandidate = existingAncestorRealPath(candidate) ?: return null
        return if (realCandidate.startsWith(realRoot)) candidate else null
    }

    private fun existingAncestorRealPath(path: Path): Path? {
        var current: Path? = path
        while (current != null) {
            if (Files.exists(current)) {
                return try {
                    current.toRealPath()
                } catch (_: IOException) {
                    null
                }
            }
            current = current.parent
        }
        return null
    }
}
