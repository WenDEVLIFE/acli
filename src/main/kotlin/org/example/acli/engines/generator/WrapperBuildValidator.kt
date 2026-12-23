package org.example.acli.engines.generator

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.domain.BuildValidationResult
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Validates a generated project by running its own Gradle wrapper (`assembleDebug` and unit tests).
 *
 * The target project is treated as untrusted input: only its wrapper is invoked, in its own
 * directory, with a fixed argument list and a timeout. When prerequisites are missing the result
 * is `NOT_RUN` with an explicit reason instead of claiming success.
 */
class WrapperBuildValidator(
    private val timeoutSeconds: Long = 600,
    private val environment: Map<String, String> = System.getenv(),
    osName: String = System.getProperty("os.name", ""),
) : BuildValidator {

    private val isWindows = osName.lowercase().contains("win")

    override fun validate(targetDirectory: Path): BuildValidationResult {
        val root = targetDirectory.toAbsolutePath().normalize()
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        val command = buildCommand(wrapper)
        if (!Files.isRegularFile(wrapper)) {
            return BuildValidationResult.notRun(
                reason = "Gradle wrapper not found: ${wrapper.fileName}",
                command = command,
            )
        }
        if (!hasAndroidSdk(root)) {
            return BuildValidationResult.notRun(
                reason = "Android SDK is not configured (set ANDROID_HOME or ANDROID_SDK_ROOT, or local.properties sdk.dir).",
                command = command,
            )
        }

        val process = try {
            ProcessBuilder(command)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .start()
        } catch (error: IOException) {
            return BuildValidationResult.notRun(
                reason = "Could not start the Gradle wrapper: ${error.message}",
                command = command,
            )
        }
        try {
            process.outputStream.close()
        } catch (_: IOException) {
            // stdin is not used by validation; failure to close it is not actionable.
        }

        return try {
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                BuildValidationResult.failed(
                    command = command,
                    exitCode = null,
                    reason = "Gradle validation timed out after ${timeoutSeconds}s",
                )
            } else {
                val exitCode = process.exitValue()
                if (exitCode == 0) {
                    BuildValidationResult.passed(command, exitCode)
                } else {
                    BuildValidationResult.failed(
                        command = command,
                        exitCode = exitCode,
                        reason = "Gradle wrapper exited with code $exitCode",
                    )
                }
            }
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
            BuildValidationResult.failed(
                command = command,
                exitCode = null,
                reason = "Gradle validation was interrupted",
            )
        }
    }

    private fun buildCommand(wrapper: Path): List<String> {
        val arguments = listOf("assembleDebug", "testDebugUnitTest", "--console=plain")
        return if (isWindows) {
            listOf("cmd", "/c", wrapper.toString()) + arguments
        } else {
            listOf(wrapper.toString()) + arguments
        }
    }

    private fun hasAndroidSdk(root: Path): Boolean {
        if (!environment["ANDROID_HOME"].isNullOrBlank() || !environment["ANDROID_SDK_ROOT"].isNullOrBlank()) {
            return true
        }
        val localProperties = root.resolve("local.properties")
        if (!Files.isRegularFile(localProperties)) {
            return false
        }
        val text = try {
            Files.readString(localProperties)
        } catch (_: IOException) {
            return false
        }
        return text.lineSequence().any { line ->
            val trimmed = line.trim()
            trimmed.startsWith("sdk.dir=") && trimmed.substringAfter('=').isNotBlank()
        }
    }
}
