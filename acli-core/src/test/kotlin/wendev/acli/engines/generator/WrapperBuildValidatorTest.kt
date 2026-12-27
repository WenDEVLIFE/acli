package wendev.acli.engines.generator

import wendev.acli.core.domain.BuildValidationStatus
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WrapperBuildValidatorTest {

    @Test
    fun `reports not run when the Gradle wrapper is missing on Windows`() = withTempDir { root ->
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Windows 11", userHome = root)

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
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Windows 11", userHome = root)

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
        val missingSdk = WrapperBuildValidator(environment = emptyMap(), osName = "Linux", userHome = root).validate(root)
        assertEquals(BuildValidationStatus.NOT_RUN, missingSdk.status)
        assertContains(missingSdk.reason.orEmpty(), "Android SDK")
        assertTrue(missingSdk.command.first().endsWith("gradlew"))
        assertContains(missingSdk.command, "assembleDebug")
    }

    @Test
    fun `detects the default Android SDK location on macOS`() = withTempDir { home ->
        val sdk = Files.createDirectories(home.resolve("Library/Android/sdk"))
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Mac OS X", userHome = home)
        val project = home.resolve("project")

        assertTrue(validator.hasAndroidSdk(project))
        assertEquals(sdk, validator.sdkEnvironmentOverride(project))
    }

    @Test
    fun `reports not run on macOS when no SDK is configured or installed in the default location`() = withTempDir { home ->
        Files.writeString(home.resolve("gradlew"), "#!/bin/sh\n")
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Mac OS X", userHome = home)

        val result = validator.validate(home)

        assertEquals(BuildValidationStatus.NOT_RUN, result.status)
        assertContains(result.reason.orEmpty(), "Android SDK")
    }

    @Test
    fun `detects the default Android SDK location on Linux`() = withTempDir { home ->
        val sdk = Files.createDirectories(home.resolve("Android/Sdk"))
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Linux", userHome = home)
        val project = home.resolve("project")

        assertTrue(validator.hasAndroidSdk(project))
        assertEquals(sdk, validator.sdkEnvironmentOverride(project))
    }

    @Test
    fun `detects the default Android SDK location on Windows from LOCALAPPDATA`() = withTempDir { root ->
        val localAppData = root.resolve("LocalAppData")
        val sdk = Files.createDirectories(localAppData.resolve("Android/Sdk"))
        val validator = WrapperBuildValidator(
            environment = mapOf("LOCALAPPDATA" to localAppData.toString()),
            osName = "Windows 11",
            userHome = root,
        )
        val project = root.resolve("project")

        assertTrue(validator.hasAndroidSdk(project))
        assertEquals(sdk, validator.sdkEnvironmentOverride(project))
    }

    @Test
    fun `does not override the SDK environment when ANDROID_HOME is already set`() = withTempDir { home ->
        Files.createDirectories(home.resolve("Library/Android/sdk"))
        val validator = WrapperBuildValidator(
            environment = mapOf("ANDROID_HOME" to "/opt/android-sdk"),
            osName = "Mac OS X",
            userHome = home,
        )
        val project = home.resolve("project")

        assertTrue(validator.hasAndroidSdk(project))
        assertEquals(null, validator.sdkEnvironmentOverride(project))
    }

    @Test
    fun `does not override the SDK environment when local properties configure sdk dir`() = withTempDir { home ->
        Files.createDirectories(home.resolve("Library/Android/sdk"))
        val project = home.resolve("project")
        Files.createDirectories(project)
        Files.writeString(project.resolve("local.properties"), "sdk.dir=/opt/android-sdk\n")
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Mac OS X", userHome = home)

        assertTrue(validator.hasAndroidSdk(project))
        assertEquals(null, validator.sdkEnvironmentOverride(project))
    }

    @Test
    fun `reports no default SDK override when the default location is missing`() = withTempDir { home ->
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Mac OS X", userHome = home)

        assertEquals(null, validator.sdkEnvironmentOverride(home.resolve("project")))
    }

    @Test
    fun `detects the SDK configured through environment variables`() = withTempDir { home ->
        val validator = WrapperBuildValidator(
            environment = mapOf("ANDROID_HOME" to "/opt/android-sdk"),
            osName = "Mac OS X",
            userHome = home,
        )

        assertTrue(validator.hasAndroidSdk(home.resolve("project")))
    }

    @Test
    fun `detects the SDK configured through local properties`() = withTempDir { home ->
        val project = home.resolve("project")
        Files.createDirectories(project)
        Files.writeString(project.resolve("local.properties"), "sdk.dir=/opt/android-sdk\n")
        val validator = WrapperBuildValidator(environment = emptyMap(), osName = "Mac OS X", userHome = home)

        assertTrue(validator.hasAndroidSdk(project))
    }

    @Test
    fun `streams wrapper output to stderr so stdout stays machine-readable`() = withTempDir { root ->
        if (System.getProperty("os.name", "").lowercase().contains("win")) return@withTempDir
        val wrapper = root.resolve("gradlew")
        Files.writeString(wrapper, "#!/bin/sh\necho GRADLE_PROGRESS_LINE\nexit 0\n")
        Files.setPosixFilePermissions(
            wrapper,
            Files.getPosixFilePermissions(wrapper) + setOf(PosixFilePermission.OWNER_EXECUTE),
        )
        val validator = WrapperBuildValidator(
            environment = mapOf("ANDROID_HOME" to "/opt/android-sdk"),
            osName = "Linux",
            userHome = root,
        )
        val capturedOut = ByteArrayOutputStream()
        val capturedErr = ByteArrayOutputStream()
        val originalOut = System.out
        val originalErr = System.err
        val result = try {
            System.setOut(PrintStream(capturedOut, true))
            System.setErr(PrintStream(capturedErr, true))
            validator.validate(root)
        } finally {
            System.setOut(originalOut)
            System.setErr(originalErr)
        }

        assertEquals(BuildValidationStatus.PASSED, result.status)
        assertEquals("", capturedOut.toString())
        assertContains(capturedErr.toString(), "GRADLE_PROGRESS_LINE")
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
