package org.example.acli.engines.generator

import org.example.acli.core.domain.BuildValidationStatus
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WrapperBuildValidatorTest {

    @Test
    fun `reports not run when the Gradle wrapper is missing on Windows`() = withTempDir { root ->
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Windows 11")

        val result = validator.validate(root)

        assertEquals(BuildValidationStatus.NOT_RUN, result.status)
        assertEquals(null, result.exitCode)
        assertContains(result.reason.orEmpty(), "Gradle wrapper not found")
        assertTrue(result.command.any { it.endsWith("gradlew.bat") }, "Expected gradlew.bat command: ${result.command}")
        assertContains(result.command, "assembleDebug")
        assertContains(result.command, "testDebugUnitTest")
    }

    @Test
    fun `reports not run when the Android SDK is not configured`() = withTempDir { root ->
        Files.writeString(root.resolve("gradlew.bat"), "@echo off\n")
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Windows 11")

        val result = validator.validate(root)

        assertEquals(BuildValidationStatus.NOT_RUN, result.status)
        assertContains(result.reason.orEmpty(), "Android SDK")
        assertContains(result.command, "assembleDebug")
        assertContains(result.command, "testDebugUnitTest")
        assertContains(result.command, "--console=plain")
    }

    @Test
    fun `uses the Unix wrapper and requires sdk dir in local properties when env is absent`() = withTempDir { root ->
        Files.writeString(root.resolve("gradlew"), "#!/bin/sh\n")
        val missingSdk = WrapperBuildValidator(environment = emptyMap(), osName = "Linux").validate(root)
        assertEquals(BuildValidationStatus.NOT_RUN, missingSdk.status)
        assertContains(missingSdk.reason.orEmpty(), "Android SDK")
        assertTrue(missingSdk.command.first().endsWith("gradlew"))
        assertContains(missingSdk.command, "assembleDebug")
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-build-validator-test-")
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
