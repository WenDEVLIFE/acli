package wendev.acli.engines.generator

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.domain.BuildValidationResult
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
    private val userHome: Path? = System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let(Path::of),
) : BuildValidator {

    private val isWindows = osName.lowercase().contains("win")
    private val isMac = osName.lowercase().let { it.contains("mac") || it.contains("darwin") }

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
            val defaultLocation = defaultSdkDirectory()?.let { ", or install the SDK in the default location ($it)" }.orEmpty()
            return BuildValidationResult.notRun(
                reason = "Android SDK is not configured (set ANDROID_HOME or ANDROID_SDK_ROOT, add local.properties sdk.dir$defaultLocation).",
                command = command,
            )
        }

        val process = try {
            val builder = ProcessBuilder(command)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.PIPE)
            sdkEnvironmentOverride(root)?.let { sdk ->
                builder.environment()["ANDROID_HOME"] = sdk.toString()
            }
            builder.start()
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
        // Forward the wrapper output to stderr so stdout stays clean for machine-readable output
        // (for example `--json`), while users still see Gradle progress.
        val outputPump = Thread({ pumpOutput(process) }, "acli-gradle-output").apply {
            isDaemon = true
            start()
        }

        return try {
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outputPump.join(OUTPUT_FLUSH_TIMEOUT_MILLIS)
                BuildValidationResult.failed(
                    command = command,
                    exitCode = null,
                    reason = "Gradle validation timed out after ${timeoutSeconds}s",
                )
            } else {
                outputPump.join(OUTPUT_FLUSH_TIMEOUT_MILLIS)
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
            outputPump.join(OUTPUT_FLUSH_TIMEOUT_MILLIS)
            Thread.currentThread().interrupt()
            BuildValidationResult.failed(
                command = command,
                exitCode = null,
                reason = "Gradle validation was interrupted",
            )
        }
    }

    private fun pumpOutput(process: Process) {
        try {
            process.inputStream.use { input ->
                input.copyTo(System.err)
            }
            System.err.flush()
        } catch (_: IOException) {
            // Output forwarding is best effort; the wrapper exit code decides the result.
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

    internal fun hasAndroidSdk(root: Path): Boolean =
        !environment["ANDROID_HOME"].isNullOrBlank() ||
            !environment["ANDROID_SDK_ROOT"].isNullOrBlank() ||
            hasLocalPropertiesSdkDir(root) ||
            sdkEnvironmentOverride(root) != null

    /**
     * Returns the platform default Android SDK directory to pass to the wrapper when no SDK is
     * configured through `ANDROID_HOME`/`ANDROID_SDK_ROOT` or `local.properties` `sdk.dir`.
     *
     * The Android Gradle Plugin does not fall back to these platform default locations on its own,
     * so the validator exports the discovered directory as `ANDROID_HOME` for the child process.
     */
    internal fun sdkEnvironmentOverride(root: Path): Path? {
        if (!environment["ANDROID_HOME"].isNullOrBlank() || !environment["ANDROID_SDK_ROOT"].isNullOrBlank()) {
            return null
        }
        if (hasLocalPropertiesSdkDir(root)) {
            return null
        }
        return defaultSdkDirectory()?.takeIf { Files.isDirectory(it) }
    }

    private fun hasLocalPropertiesSdkDir(root: Path): Boolean {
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

    /**
     * Standard Android SDK locations that the Android Gradle Plugin falls back to when neither
     * `ANDROID_HOME`/`ANDROID_SDK_ROOT` nor `local.properties` `sdk.dir` is set.
     */
    private fun defaultSdkDirectory(): Path? = when {
        isWindows -> environment["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }?.let { Path.of(it, "Android", "Sdk") }
        isMac -> userHome?.resolve("Library/Android/sdk")
        else -> userHome?.resolve("Android/Sdk")
    }

    private companion object {
        const val OUTPUT_FLUSH_TIMEOUT_MILLIS = 2_000L
    }
}
