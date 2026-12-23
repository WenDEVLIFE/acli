package org.example.acli.cli

import org.example.AcliCommand
import com.github.ajalt.clikt.testing.test
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.engines.generator.ProjectGenerator
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CreateCommandTest {

    @Test
    fun `create command generates project and reports written files`() = withTempRoot { temp ->
        val target = temp.resolve("demo")

        val result = AcliCommand().test(
            "create \"${target.toCliPath()}\" --name \"Demo App\" --package com.example.demo --language kotlin --ui compose",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Created project in")
        assertContains(result.stdout, "settings.gradle.kts")
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle.kts")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/MainActivity.kt")))
    }

    @Test
    fun `create command supports dry run`() = withTempRoot { temp ->
        val target = temp.resolve("dry")

        val result = AcliCommand().test(
            "create \"${target.toCliPath()}\" --name Demo --package com.example.demo --language java --ui xml --dry-run",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Dry run:")
        assertContains(result.stdout, "app/src/main/java/com/example/demo/MainActivity.java")
        assertFalse(Files.exists(target))
    }

    @Test
    fun `create command returns exit code 1 on target conflict`() = withTempRoot { temp ->
        val target = Files.createDirectories(temp.resolve("existing"))
        Files.writeString(target.resolve("keep.txt"), "keep")

        val result = AcliCommand().test(
            "create \"${target.toCliPath()}\" --name Demo --package com.example.demo --language kotlin --ui xml",
        )

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "not empty")
        assertEquals("keep", Files.readString(target.resolve("keep.txt")))
        assertFalse(Files.exists(target.resolve("settings.gradle.kts")))
    }

    @Test
    fun `create command returns exit code 2 for unsupported combination`() = withTempRoot { temp ->
        val target = temp.resolve("demo")

        val result = AcliCommand().test(
            "create \"${target.toCliPath()}\" --name Demo --package com.example.demo --language java --ui compose",
        )

        assertEquals(2, result.statusCode)
        assertContains(result.stderr, "not supported")
        assertFalse(Files.exists(target))
    }

    @Test
    fun `create help documents its options`() {
        val result = AcliCommand().test("create --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "--name")
        assertContains(result.stdout, "--package")
        assertContains(result.stdout, "--language")
        assertContains(result.stdout, "--ui")
        assertContains(result.stdout, "--dry-run")
        assertContains(result.stdout, "--validate")
    }

    @Test
    fun `create does not run validation without the validate flag`() = withTempRoot { temp ->
        val target = temp.resolve("demo")
        val validator = FakeValidator()
        val command = CreateCommand(CreateProjectService(ProjectGenerator(), ProjectFileWriter(), validator))

        val result = command.test(
            "\"${target.toCliPath()}\" --name Demo --package com.example.demo --language kotlin --ui compose",
        )

        assertEquals(0, result.statusCode)
        assertEquals(0, validator.calls)
        assertFalse(result.stdout.contains("Build validation:"))
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle.kts")))
    }

    @Test
    fun `validate flag reports passed build validation`() = withTempRoot { temp ->
        val target = temp.resolve("demo")
        val validator = FakeValidator(
            BuildValidationResult.passed(
                listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            ),
        )
        val command = CreateCommand(CreateProjectService(ProjectGenerator(), ProjectFileWriter(), validator))

        val result = command.test(
            "\"${target.toCliPath()}\" --name Demo --package com.example.demo --language kotlin --ui compose --validate",
        )

        assertEquals(0, result.statusCode)
        assertEquals(1, validator.calls)
        assertContains(result.stdout, "Build validation: PASSED")
        assertContains(result.stdout, "Command: gradlew.bat assembleDebug testDebugUnitTest --console=plain")
        assertContains(result.stdout, "Exit code: 0")
    }

    @Test
    fun `validate failure exits with code 1 and keeps generated files`() = withTempRoot { temp ->
        val target = temp.resolve("demo")
        val validator = FakeValidator(
            BuildValidationResult.failed(
                command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
                exitCode = 1,
                reason = "Gradle wrapper exited with code 1",
            ),
        )
        val command = CreateCommand(CreateProjectService(ProjectGenerator(), ProjectFileWriter(), validator))

        val result = command.test(
            "\"${target.toCliPath()}\" --name Demo --package com.example.demo --language kotlin --ui compose --validate",
        )

        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "Build validation: FAILED")
        assertContains(result.stdout, "Exit code: 1")
        assertContains(result.stdout, "Gradle wrapper exited with code 1")
        assertContains(result.stderr, "Build validation failed")
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle.kts")))
    }

    @Test
    fun `validate not run reports the reason and exits zero`() = withTempRoot { temp ->
        val target = temp.resolve("demo")
        val validator = FakeValidator(
            BuildValidationResult.notRun(
                reason = "Android SDK is not configured",
                command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            ),
        )
        val command = CreateCommand(CreateProjectService(ProjectGenerator(), ProjectFileWriter(), validator))

        val result = command.test(
            "\"${target.toCliPath()}\" --name Demo --package com.example.demo --language kotlin --ui compose --validate",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Build validation: NOT RUN")
        assertContains(result.stdout, "Reason: Android SDK is not configured")
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle.kts")))
    }

    private class FakeValidator(
        private val result: BuildValidationResult = BuildValidationResult.passed(emptyList()),
    ) : BuildValidator {
        var calls = 0

        override fun validate(targetDirectory: Path): BuildValidationResult {
            calls++
            return result
        }
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempRoot(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-create-cli-test-")
        try {
            block(root)
        } finally {
            deleteRecursively(root)
        }
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) {
            return
        }
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
