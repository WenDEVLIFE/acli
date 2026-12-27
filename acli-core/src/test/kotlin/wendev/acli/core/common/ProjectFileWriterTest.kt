package wendev.acli.core.common

import wendev.acli.core.domain.ChangePlan
import wendev.acli.core.domain.PlannedFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectFileWriterTest {

    @Test
    fun `creates files with default creation permissions and marks gradlew executable on POSIX systems`() =
        withTempDir { root ->
            if (isWindows()) return@withTempDir
            val control = Files.createFile(root.resolve("control.txt"))
            val defaultPermissions = Files.getPosixFilePermissions(control)
            Files.delete(control)
            val plan = ChangePlan(
                listOf(
                    PlannedFile("app/build.gradle.kts", "// build\n".toByteArray()),
                    PlannedFile("gradlew", "#!/bin/sh\n".toByteArray()),
                ),
            )

            ProjectFileWriter().apply(root, plan)

            val buildPermissions = Files.getPosixFilePermissions(root.resolve("app/build.gradle.kts"))
            assertEquals(defaultPermissions, buildPermissions)
            val wrapperPermissions = Files.getPosixFilePermissions(root.resolve("gradlew"))
            assertEquals(
                defaultPermissions + setOf(
                    PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_EXECUTE,
                ),
                wrapperPermissions,
            )
        }

    @Test
    fun `preserves existing permissions when overwriting a file on POSIX systems`() = withTempDir { root ->
        if (isWindows()) return@withTempDir
        val file = root.resolve("acli.yaml")
        Files.writeString(file, "version: 1\n")
        val restricted = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.GROUP_READ,
        )
        Files.setPosixFilePermissions(file, restricted)

        ProjectFileWriter().writeFile(root, "acli.yaml", "version: 2\n".toByteArray(), overwrite = true)

        assertEquals("version: 2\n", Files.readString(file))
        assertEquals(restricted, Files.getPosixFilePermissions(file))
    }

    @Test
    fun `rejects writes through a symlink that escapes the target directory`() = withTempDir { root ->
        if (isWindows()) return@withTempDir
        val outside = Files.createTempDirectory("acli-writer-outside-")
        try {
            Files.createSymbolicLink(root.resolve("linked"), outside)
            val plan = ChangePlan(listOf(PlannedFile("linked/Escape.txt", "escaped\n".toByteArray())))

            kotlin.test.assertFailsWith<IllegalArgumentException> {
                ProjectFileWriter().apply(root, plan)
            }

            assertTrue(!Files.exists(outside.resolve("Escape.txt")))
        } finally {
            if (Files.exists(outside)) {
                Files.walk(outside).use { stream ->
                    stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }

    private fun isWindows(): Boolean = System.getProperty("os.name", "").lowercase().contains("win")

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-file-writer-test-")
        try {
            block(root)
        } finally {
            if (Files.exists(root)) {
                Files.walk(root).use { stream ->
                    stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }
}
