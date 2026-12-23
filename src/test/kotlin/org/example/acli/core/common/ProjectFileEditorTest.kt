package org.example.acli.core.common

import org.example.acli.core.domain.DependencyChangePlan
import org.example.acli.core.domain.PlannedEdit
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
