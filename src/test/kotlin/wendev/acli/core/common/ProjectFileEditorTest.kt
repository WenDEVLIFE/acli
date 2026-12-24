package wendev.acli.core.common

import wendev.acli.core.domain.DependencyChangePlan
import wendev.acli.core.domain.PlannedEdit
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProjectFileEditorTest {

    @Test
    fun `applies and restores text edits`() = withTempDir { root ->
        Files.writeString(root.resolve("build.gradle.kts"), "before\n")
        val plan = plan("build.gradle.kts", "before\n", "after\n")
        val editor = ProjectFileEditor()

        val applied = editor.apply(root, plan)

        assertEquals(listOf("build.gradle.kts"), applied)
        assertEquals("after\n", Files.readString(root.resolve("build.gradle.kts")))

        val restored = editor.restore(root, plan)

        assertEquals(listOf("build.gradle.kts"), restored)
        assertEquals("before\n", Files.readString(root.resolve("build.gradle.kts")))
    }

    @Test
    fun `refuses to edit when the file changed after planning`() = withTempDir { root ->
        Files.writeString(root.resolve("build.gradle.kts"), "before\n")
        val plan = plan("build.gradle.kts", "before\n", "after\n")
        Files.writeString(root.resolve("build.gradle.kts"), "changed\n")

        val error = assertFailsWith<FileConflictException> {
            ProjectFileEditor().apply(root, plan)
        }

        assertEquals(listOf("build.gradle.kts"), error.conflicts)
        assertEquals("changed\n", Files.readString(root.resolve("build.gradle.kts")))
    }

    @Test
    fun `rolls back earlier edits when a later write fails`() = withTempDir { root ->
        Files.writeString(root.resolve("first.txt"), "one\n")
        Files.writeString(root.resolve("second.txt"), "two\n")
        val realWriter = DefaultAtomicFileWriter()
        var calls = 0
        val failingWriter = AtomicFileWriter { path, content ->
            calls++
            if (calls == 2) {
                throw IOException("simulated write failure")
            }
            realWriter.write(path, content)
        }
        val plan = DependencyChangePlan(
            listOf(
                PlannedEdit("first.txt", "one\n", "ONE\n", "update first"),
                PlannedEdit("second.txt", "two\n", "TWO\n", "update second"),
            ),
        )

        val error = assertFailsWith<IOException> {
            ProjectFileEditor(failingWriter).apply(root, plan)
        }

        assertEquals("simulated write failure", error.message)
        assertEquals("one\n", Files.readString(root.resolve("first.txt")))
        assertEquals("two\n", Files.readString(root.resolve("second.txt")))
        assertTrue(calls >= 3, "Expected rollback write after failure but saw $calls calls")
    }

    @Test
    fun `preserves existing file permissions when applying an edit on POSIX systems`() = withTempDir { root ->
        if (System.getProperty("os.name", "").lowercase().contains("win")) return@withTempDir
        val file = root.resolve("build.gradle.kts")
        Files.writeString(file, "before\n")
        val restricted = setOf(
            java.nio.file.attribute.PosixFilePermission.OWNER_READ,
            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE,
            java.nio.file.attribute.PosixFilePermission.GROUP_READ,
        )
        Files.setPosixFilePermissions(file, restricted)
        val plan = plan("build.gradle.kts", "before\n", "after\n")

        ProjectFileEditor().apply(root, plan)

        assertEquals("after\n", Files.readString(file))
        assertEquals(restricted, Files.getPosixFilePermissions(file))
    }

    @Test
    fun `rejects edits through a symlink that escapes the project root`() = withTempDir { root ->
        if (System.getProperty("os.name", "").lowercase().contains("win")) return@withTempDir
        val outside = Files.createTempDirectory("acli-editor-outside-")
        try {
            Files.createSymbolicLink(root.resolve("linked"), outside)
            val plan = plan("linked/Escape.txt", "before\n", "after\n")

            assertFailsWith<IllegalArgumentException> {
                ProjectFileEditor().apply(root, plan)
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

    private fun plan(relative: String, original: String, updated: String): DependencyChangePlan =
        DependencyChangePlan(listOf(PlannedEdit(relative, original, updated, "test edit")))

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-file-editor-test-")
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
