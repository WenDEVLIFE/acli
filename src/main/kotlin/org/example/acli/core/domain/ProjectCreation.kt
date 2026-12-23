package org.example.acli.core.domain

enum class ProjectLanguage { KOTLIN, JAVA }

enum class UiToolkit { COMPOSE, XML }

/** Validated inputs describing the Android project to generate. */
data class ProjectSpec(
    val projectName: String,
    val packageName: String,
    val applicationId: String,
    val language: ProjectLanguage,
    val ui: UiToolkit,
)

/** A single file in a computed change plan. Content is always encoded as UTF-8 unless binary. */
class PlannedFile(val relativePath: String, val content: ByteArray) {
    fun text(): String = content.toString(Charsets.UTF_8)
}

/** A deterministic set of files that a command may write, subject to conflict checks. */
data class ChangePlan(val files: List<PlannedFile>) {
    init {
        require(files.map { it.relativePath }.distinct().size == files.size) {
            "Change plan contains duplicate file paths."
        }
    }
}

enum class BuildValidationStatus { PASSED, FAILED, NOT_RUN }

/** Outcome of an optional post-create build validation through the generated project's wrapper. */
data class BuildValidationResult(
    val status: BuildValidationStatus,
    val command: List<String>,
    val exitCode: Int? = null,
    val reason: String? = null,
) {
    companion object {
        fun passed(command: List<String>, exitCode: Int = 0): BuildValidationResult =
            BuildValidationResult(BuildValidationStatus.PASSED, command, exitCode)

        fun failed(command: List<String>, exitCode: Int?, reason: String): BuildValidationResult =
            BuildValidationResult(BuildValidationStatus.FAILED, command, exitCode, reason)

        fun notRun(reason: String, command: List<String> = emptyList()): BuildValidationResult =
            BuildValidationResult(BuildValidationStatus.NOT_RUN, command, exitCode = null, reason = reason)
    }
}
