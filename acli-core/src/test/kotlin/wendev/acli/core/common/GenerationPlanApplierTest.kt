package wendev.acli.core.common

import wendev.acli.core.domain.GenerationChangePlan
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.GenerationCreate
import wendev.acli.core.domain.GenerationDelete
import wendev.acli.core.domain.GenerationUpdate
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenerationPlanApplierTest {

    @Test
    fun `applies and restores create update and delete changes`() = withTempDir { root ->
        write(root, "update.txt", "old\n")
        write(root, "delete.txt", "gone\n")
        val plan = GenerationChangePlan(
            listOf(
                GenerationCreate("new.txt", "new\n".toByteArray(Charsets.UTF_8), "create new"),
                GenerationUpdate("update.txt", "old\n", "updated\n", "update file"),
                GenerationDelete("delete.txt", "gone\n", "delete file"),
            ),
        )
        val applier = GenerationPlanApplier()

        val applied = applier.apply(root, plan)

        assertEquals(listOf("new.txt", "update.txt", "delete.txt"), applied)
        assertEquals("new\n", Files.readString(root.resolve("new.txt")))
        assertEquals("updated\n", Files.readString(root.resolve("update.txt")))
        assertFalse(Files.exists(root.resolve("delete.txt")))

        val restored = applier.restore(root, plan)

        assertEquals(listOf("new.txt", "update.txt", "delete.txt"), restored)
        assertFalse(Files.exists(root.resolve("new.txt")))
        assertEquals("old\n", Files.readString(root.resolve("update.txt")))
        assertEquals("gone\n", Files.readString(root.resolve("delete.txt")))
    }

    @Test
    fun `preflight conflicts leave all files untouched`() = withTempDir { root ->
        write(root, "existing.txt", "keep\n")
        write(root, "changed.txt", "changed after planning\n")
        val plan = GenerationChangePlan(
            listOf(
                GenerationCreate("existing.txt", "new\n".toByteArray(Charsets.UTF_8), "create existing"),
                GenerationUpdate("changed.txt", "original\n", "new\n", "update changed"),
            ),
        )

        val error = assertFailsWith<GenerationConflictException> {
            GenerationPlanApplier().apply(root, plan)
        }

        assertContains(error.message.orEmpty(), "File already exists: existing.txt")
        assertContains(error.message.orEmpty(), "File changed since planning: changed.txt")
        assertEquals("keep\n", Files.readString(root.resolve("existing.txt")))
        assertEquals("changed after planning\n", Files.readString(root.resolve("changed.txt")))
    }

    @Test
    fun `rejects applying changes through a symlink that escapes the project root`() = withTempDir { root ->
        if (System.getProperty("os.name", "").lowercase().contains("win")) return@withTempDir
        val outside = Files.createTempDirectory("acli-applier-outside-")
        try {
            Files.createSymbolicLink(root.resolve("linked"), outside)
            val plan = GenerationChangePlan(
                listOf(
                    GenerationCreate(
                        "linked/Escape.txt",
                        "escaped\n".toByteArray(Charsets.UTF_8),
                        "symlink escape",
                    ),
                ),
            )

            val error = assertFailsWith<GenerationConflictException> {
                GenerationPlanApplier().apply(root, plan)
            }

            assertContains(error.message.orEmpty(), "escapes the project root")
            assertFalse(Files.exists(outside.resolve("Escape.txt")))
        } finally {
            if (Files.exists(outside)) {
                Files.walk(outside).use { stream ->
                    stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }

    @Test
    fun `reports missing files during preflight`() = withTempDir { root ->
        val plan = GenerationChangePlan(
            listOf(
                GenerationUpdate("missing.txt", "old\n", "new\n", "update missing"),
                GenerationDelete("missing-delete.txt", "old\n", "delete missing"),
            ),
        )

        val error = assertFailsWith<GenerationConflictException> {
            GenerationPlanApplier().apply(root, plan)
        }

        assertContains(error.message.orEmpty(), "File not found: missing.txt")
        assertContains(error.message.orEmpty(), "File not found: missing-delete.txt")
    }

    @Test
    fun `rolls back updated and created files when a later write fails`() = withTempDir { root ->
        write(root, "first.txt", "one\n")
        val realWriter = DefaultAtomicFileWriter()
        var calls = 0
        val failingWriter = AtomicFileWriter { path, content ->
            calls++
            if (calls == 2) {
                throw IOException("simulated write failure")
            }
            realWriter.write(path, content)
        }
        val plan = GenerationChangePlan(
            listOf(
                GenerationUpdate("first.txt", "one\n", "ONE\n", "update first"),
                GenerationCreate("second.txt", "two\n".toByteArray(Charsets.UTF_8), "create second"),
            ),
        )

        val error = assertFailsWith<IOException> {
            GenerationPlanApplier(failingWriter).apply(root, plan)
        }

        assertEquals("simulated write failure", error.message)
        assertEquals("one\n", Files.readString(root.resolve("first.txt")))
        assertFalse(Files.exists(root.resolve("second.txt")))
        assertTrue(calls >= 3, "Expected rollback write after failure but saw $calls calls")
    }

    @Test
    fun `rolls back deleted file when a later create fails`() = withTempDir { root ->
        write(root, "gone.txt", "gone\n")
        val realWriter = DefaultAtomicFileWriter()
        var calls = 0
        val failingWriter = AtomicFileWriter { path, content ->
            calls++
            if (calls == 1) {
                throw IOException("simulated create failure")
            }
            realWriter.write(path, content)
        }
        val plan = GenerationChangePlan(
            listOf(
                GenerationDelete("gone.txt", "gone\n", "delete gone"),
                GenerationCreate("new.txt", "new\n".toByteArray(Charsets.UTF_8), "create new"),
            ),
        )

        assertFailsWith<IOException> {
            GenerationPlanApplier(failingWriter).apply(root, plan)
        }

        assertEquals("gone\n", Files.readString(root.resolve("gone.txt")))
        assertFalse(Files.exists(root.resolve("new.txt")))
    }

    @Test
    fun `restore refuses when files changed after apply`() = withTempDir { root ->
        write(root, "update.txt", "old\n")
        val plan = GenerationChangePlan(
            listOf(GenerationUpdate("update.txt", "old\n", "updated\n", "update file")),
        )
        val applier = GenerationPlanApplier()
        applier.apply(root, plan)
        Files.writeString(root.resolve("update.txt"), "edited later\n")

        val error = assertFailsWith<GenerationConflictException> {
            applier.restore(root, plan)
        }

        assertContains(error.message.orEmpty(), "cannot be restored")
        assertEquals("edited later\n", Files.readString(root.resolve("update.txt")))
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-generation-plan-applier-test-")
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
