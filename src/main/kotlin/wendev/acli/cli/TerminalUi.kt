package wendev.acli.cli

import com.github.ajalt.mordant.rendering.TextColors.brightBlue
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.brightYellow
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.dim
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.DiagnosticSeverity
import wendev.acli.core.domain.FindingSeverity

/**
 * Shared human-facing terminal styling. Mordant automatically down-samples or strips ANSI
 * styling when the terminal does not support it, so piped/non-interactive output stays plain.
 */
internal object TerminalUi {
    private val brandStyle = bold + brightCyan
    private val titleStyle = bold + cyan
    private val labelStyle = bold
    private val mutedStyle = dim
    private val accentStyle = brightBlue
    private val successStyle = bold + brightGreen
    private val errorStyle = bold + brightRed
    private val warningStyle = bold + brightYellow
    private val infoStyle = bold + brightCyan

    fun brand(text: String): String = brandStyle(text)

    fun title(text: String): String = titleStyle(text)

    fun label(text: String): String = labelStyle(text)

    fun muted(text: String): String = mutedStyle(text)

    fun accent(text: String): String = accentStyle(text)

    fun success(text: String): String = successStyle(text)

    fun error(text: String): String = errorStyle(text)

    fun warning(text: String): String = warningStyle(text)

    fun info(text: String): String = infoStyle(text)

    fun rule(width: Int = 64): String = mutedStyle("-".repeat(width))

    fun keyValue(label: String, value: String, indent: String = ""): String =
        "$indent${labelStyle("$label:")} $value"

    fun section(text: String): String = titleStyle(text)

    fun badge(severity: FindingSeverity): String = when (severity) {
        FindingSeverity.ERROR -> errorStyle("[$severity]")
        FindingSeverity.WARNING -> warningStyle("[$severity]")
        FindingSeverity.INFO -> infoStyle("[$severity]")
    }

    fun badge(severity: DiagnosticSeverity): String = when (severity) {
        DiagnosticSeverity.ERROR -> errorStyle("[$severity]")
        DiagnosticSeverity.WARNING -> warningStyle("[$severity]")
        DiagnosticSeverity.INFO -> infoStyle("[$severity]")
    }

    fun status(status: BuildValidationStatus): String = when (status) {
        BuildValidationStatus.PASSED -> successStyle("PASSED")
        BuildValidationStatus.FAILED -> errorStyle("FAILED")
        BuildValidationStatus.NOT_RUN -> warningStyle("NOT RUN")
    }
}
