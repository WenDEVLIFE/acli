package wendev.acli.engines.generator

import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.GenerationCreate
import wendev.acli.core.domain.GenerationDelete
import wendev.acli.core.domain.GenerationUpdate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GenerationPlanBuilderTest {

    private val builder = GenerationPlanBuilder()

    @Test
    fun `builds deterministic create update insert and delete plan with preview`() = withTempDir { root ->
        write(root, "app/build.gradle.kts", "dependencies {\n}\n")
        write(root, "notes.txt", "// marker\n")
        write(root, "before.txt", "anchor\n")
        write(root, "old.txt", "old\n")
        val operations = listOf(
            GenerationOperation.CreateFile(
                "app/src/main/kotlin/New.kt",
                "package com.example\n",
                "Add New.kt",
            ),
            GenerationOperation.ReplaceText(
                "app/build.gradle.kts",
                "dependencies {\n}",
                "dependencies {\n    implementation(\"com.example:lib:1.0\")\n}",
                "Add dependency",
            ),
            GenerationOperation.InsertAfter("notes.txt", "// marker\n", "// added\n", "Append note"),
            GenerationOperation.InsertBefore("before.txt", "anchor\n", "pre\n", "Prepend line"),
            GenerationOperation.DeleteFile("old.txt", "Remove old file"),
        )

        val plan = builder.build(root, operations)
        val second = builder.build(root, operations)

        assertEquals(
            listOf(
                "create app/src/main/kotlin/New.kt: Add New.kt",
                "update app/build.gradle.kts: Add dependency",
                "update notes.txt: Append note",
                "update before.txt: Prepend line",
                "delete old.txt: Remove old file",
            ),
            plan.preview(),
        )
        assertEquals(plan.preview(), second.preview())
        assertEquals(5, plan.changes.size)

        val create = assertIs<GenerationCreate>(plan.changes[0])
        assertEquals("package com.example\n", create.text())
        val buildUpdate = assertIs<GenerationUpdate>(plan.changes[1])
        assertEquals("dependencies {\n}\n", buildUpdate.originalContent)
        assertEquals("dependencies {\n    implementation(\"com.example:lib:1.0\")\n}\n", buildUpdate.newContent)
        val notesUpdate = assertIs<GenerationUpdate>(plan.changes[2])
        assertEquals("// marker\n// added\n", notesUpdate.newContent)
        val beforeUpdate = assertIs<GenerationUpdate>(plan.changes[3])
        assertEquals("pre\nanchor\n", beforeUpdate.newContent)
        val delete = assertIs<GenerationDelete>(plan.changes[4])
        assertEquals("old\n", delete.originalContent)
        // Planning is read-only.
        assertEquals("old\n", Files.readString(root.resolve("old.txt")))
        assertTrue(!Files.exists(root.resolve("app/src/main/kotlin/New.kt")))
    }

    @Test
    fun `rejects existing targets, missing files, and ambiguous or missing anchors`() = withTempDir { root ->
        write(root, "a.txt", "same\nsame\n")
        write(root, "b.txt", "hello\n")

        assertConflict("already exists") {
            builder.build(root, listOf(GenerationOperation.CreateFile("b.txt", "x", "create existing")))
        }
        assertConflict("File not found") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("missing.txt", "x", "y", "missing")))
        }
        assertConflict("Anchor not found") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("b.txt", "missing", "y", "no anchor")))
        }
        assertConflict("Ambiguous anchor") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("a.txt", "same", "other", "ambiguous")))
        }
        assertConflict("Anchor must not be empty") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("b.txt", "", "y", "empty anchor")))
        }
        assertConflict("identical") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("b.txt", "hello", "hello", "same")))
        }
        assertConflict("Inserted text must not be empty") {
            builder.build(root, listOf(GenerationOperation.InsertAfter("b.txt", "hello", "", "empty insert")))
        }
        assertConflict("File not found") {
            builder.build(root, listOf(GenerationOperation.DeleteFile("missing.txt", "delete missing")))
        }
        assertConflict("Multiple operations target the same file") {
            builder.build(
                root,
                listOf(
                    GenerationOperation.ReplaceText("b.txt", "hello", "hi", "first"),
                    GenerationOperation.DeleteFile("b.txt", "second"),
                ),
            )
        }
        assertConflict("escapes the project root") {
            builder.build(root, listOf(GenerationOperation.CreateFile("../outside.txt", "x", "escape")))
        }
    }

    @Test
    fun `rejects unreadable text files and non-file targets`() = withTempDir { root ->
        Files.write(root.resolve("bad.txt"), byteArrayOf(0xC3.toByte(), 0x28))
        Files.createDirectories(root.resolve("dir"))

        assertConflict("not readable UTF-8 text") {
            builder.build(root, listOf(GenerationOperation.ReplaceText("bad.txt", "x", "y", "bad utf8")))
        }
        assertConflict("not a regular file") {
            builder.build(root, listOf(GenerationOperation.DeleteFile("dir", "delete dir")))
        }
    }

    @Test
    fun `matches inserted line endings to the target file`() = withTempDir { root ->
        write(root, "crlf.xml", "manifest\r\n</application>\r\n")
        write(root, "lf.xml", "manifest\n</application>\n")

        val crlfPlan = builder.build(
            root,
            listOf(
                GenerationOperation.InsertBefore(
                    "crlf.xml",
                    "</application>",
                    "    <activity\n            android:name=\"Demo\" />\n",
                    "insert activity",
                ),
            ),
        )
        val lfPlan = builder.build(
            root,
            listOf(
                GenerationOperation.InsertBefore(
                    "lf.xml",
                    "</application>",
                    "    <activity\r\n            android:name=\"Demo\" />\r\n",
                    "insert activity",
                ),
            ),
        )

        val crlfContent = assertIs<GenerationUpdate>(crlfPlan.changes.single()).newContent
        assertTrue(!crlfContent.replace("\r\n", "").contains('\n'), "Expected only CRLF: $crlfContent")
        assertEquals(
            "manifest\r\n    <activity\r\n            android:name=\"Demo\" />\r\n</application>\r\n",
            crlfContent,
        )
        val lfContent = assertIs<GenerationUpdate>(lfPlan.changes.single()).newContent
        assertTrue(!lfContent.contains('\r'), "Expected only LF: $lfContent")
        assertEquals(
            "manifest\n    <activity\n            android:name=\"Demo\" />\n</application>\n",
            lfContent,
        )
    }

    @Test
    fun `rejects symlink escapes out of the project root`() = withTempDir { root ->
        if (isWindows()) return@withTempDir
        val outside = Files.createTempDirectory("acli-generation-outside-")
        try {
            Files.createSymbolicLink(root.resolve("linked"), outside)

            assertConflict("escapes the project root") {
                builder.build(root, listOf(GenerationOperation.CreateFile("linked/Escape.kt", "x", "symlink escape")))
            }
        } finally {
            deleteRecursively(outside)
        }
    }

    private fun assertConflict(expectedMessagePart: String, block: () -> Unit) {
        val error = assertFailsWith<GenerationConflictException> { block() }
        assertContains(error.message.orEmpty(), expectedMessagePart)
    }

    private fun isWindows(): Boolean = System.getProperty("os.name", "").lowercase().contains("win")

    private fun deleteRecursively(path: Path) {
        if (Files.exists(path)) {
            Files.walk(path).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-generation-plan-builder-test-")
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
