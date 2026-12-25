package wendev.acli.engines.remediation

import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.configuration.ConfigMismatch
import wendev.acli.core.domain.AcliConfiguration
import wendev.acli.core.domain.Confidence
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.GenerationChangePlan
import wendev.acli.core.domain.GenerationUpdate
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.RemediationAction
import wendev.acli.core.domain.RemediationCatalogue
import wendev.acli.core.domain.RemediationPlan
import wendev.acli.core.domain.RemediationStatus
import wendev.acli.core.domain.ValidationFinding
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Builds the deterministic `acli-remediation-catalogue/1` plan for supported `config-mismatch`
 * findings. Planning is read-only; only supported scalar `acli.yaml` edits become changes.
 */
class RemediationPlanner(
    private val configLoader: AcliConfigLoader = AcliConfigLoader(),
) {

    fun plan(
        projectRoot: Path,
        snapshot: ProjectSnapshot,
        configuration: AcliConfiguration?,
        mismatches: List<ConfigMismatch>,
        findings: List<ValidationFinding>,
    ): RemediationPlan {
        val root = projectRoot.toAbsolutePath().normalize()
        val configFile = root.resolve(CONFIG_FILE_NAME)
        val originalText = if (configuration != null) readTextOrNull(configFile) else null

        val configActions = mutableListOf<RemediationAction>()
        val editDescriptions = mutableListOf<String>()
        var currentText = originalText

        if (configuration != null) {
            if (originalText == null) {
                mismatches.sortedBy { it.field }.forEach { mismatch ->
                    configActions.add(notFixableMismatch(mismatch, "Could not read acli.yaml to plan an edit."))
                }
            } else {
                mismatches.sortedBy { it.field }.forEach { mismatch ->
                    val resolved = resolveDetectedValue(mismatch.field, snapshot, configuration.version)
                    if (resolved is Resolution.Refused) {
                        configActions.add(notFixableMismatch(mismatch, resolved.reason))
                        return@forEach
                    }
                    val detected = resolved as Resolution.Detected
                    if (detected.value != mismatch.detected) {
                        configActions.add(
                            notFixableMismatch(
                                mismatch,
                                "Detected value '${detected.value}' does not match the reported mismatch '${mismatch.detected}'.",
                            ),
                        )
                        return@forEach
                    }
                    val edit = replaceScalarField(
                        currentText = currentText!!,
                        fieldPath = mismatch.field,
                        newValue = detected.value,
                        kind = detected.kind,
                    )
                    when (edit) {
                        is EditResult.Refused -> configActions.add(notFixableMismatch(mismatch, edit.reason))
                        is EditResult.Replaced -> {
                            if (edit.text == currentText) {
                                configActions.add(
                                    notFixableMismatch(mismatch, "Replacement would not change the configured value."),
                                )
                            } else {
                                when (val validated = configLoader.loadText(edit.text)) {
                                    is ConfigLoadResult.Valid -> {
                                        currentText = edit.text
                                        configActions.add(
                                            RemediationAction(
                                                ruleId = CONFIG_MISMATCH_RULE,
                                                field = mismatch.field,
                                                configured = mismatch.configured,
                                                detected = mismatch.detected,
                                                detectedSource = detected.source ?: mismatch.detectedSource,
                                                status = RemediationStatus.FIXABLE,
                                            ),
                                        )
                                        editDescriptions.add(
                                            "align ${mismatch.field} to '${mismatch.detected}' " +
                                                "(was '${mismatch.configured}')",
                                        )
                                    }
                                    is ConfigLoadResult.Invalid -> configActions.add(
                                        notFixableMismatch(
                                            mismatch,
                                            "Replacement would make acli.yaml invalid: " +
                                                validated.errors.joinToString("; ") { it.message },
                                        ),
                                    )
                                    is ConfigLoadResult.Missing -> configActions.add(
                                        notFixableMismatch(mismatch, "acli.yaml disappeared while planning."),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val unsupportedFindingActions = findings
            .filter { it.ruleId != CONFIG_MISMATCH_RULE }
            .map { unsupportedFindingAction(it) }

        val actions = (configActions + unsupportedFindingActions)
            .sortedWith(
                compareBy<RemediationAction> { it.ruleId }
                    .thenBy { it.field }
                    .thenBy { it.configured.orEmpty() },
            )

        val changePlan = if (originalText != null && currentText != null && currentText != originalText) {
            GenerationChangePlan(
                listOf(
                    GenerationUpdate(
                        relativePath = CONFIG_FILE_NAME,
                        originalContent = originalText,
                        newContent = currentText,
                        description = editDescriptions.joinToString("; "),
                    ),
                ),
            )
        } else {
            GenerationChangePlan(emptyList())
        }

        return RemediationPlan(
            catalogueVersion = RemediationCatalogue.CURRENT_VERSION,
            actions = actions,
            changePlan = changePlan,
        )
    }

    private fun notFixableMismatch(mismatch: ConfigMismatch, reason: String): RemediationAction =
        RemediationAction(
            ruleId = CONFIG_MISMATCH_RULE,
            field = mismatch.field,
            configured = mismatch.configured,
            detected = mismatch.detected,
            detectedSource = mismatch.detectedSource,
            status = RemediationStatus.NOT_AUTO_FIXABLE,
            reason = reason,
        )

    private fun unsupportedFindingAction(finding: ValidationFinding): RemediationAction {
        val field = finding.value?.substringBefore('=')?.takeIf { it.isNotBlank() }
            ?: finding.file
            ?: finding.ruleId
        val reason = when (finding.ruleId) {
            "config-invalid" ->
                "Configuration syntax/schema errors are not auto-fixed; fix acli.yaml or run `acli migrate`."
            else ->
                "Not auto-fixable in ${RemediationCatalogue.CURRENT_VERSION}; review the finding evidence " +
                    "and apply changes manually."
        }
        return RemediationAction(
            ruleId = finding.ruleId,
            field = field,
            detectedSource = finding.file,
            status = RemediationStatus.NOT_AUTO_FIXABLE,
            reason = reason,
        )
    }

    private fun resolveDetectedValue(
        field: String,
        snapshot: ProjectSnapshot,
        configVersion: Int,
    ): Resolution {
        val primaryModule = primaryModule(snapshot)
        return when (field) {
            "project.package" -> Resolution.Refused(
                "Schema v1 compares project.package with the project namespace; run `acli migrate` first.",
            )
            "project.name" -> highString(snapshot.projectName, "project name")
            "project.namespace" -> {
                if (configVersion < 2) {
                    Resolution.Refused("project.namespace requires schema v2; run `acli migrate` first.")
                } else if (primaryModule == null) {
                    Resolution.Refused("No unambiguous primary module could be determined for project.namespace.")
                } else {
                    highString(primaryModule.namespace, "module namespace")
                }
            }
            "project.applicationId" -> if (primaryModule == null) {
                Resolution.Refused("No unambiguous primary module could be determined for project.applicationId.")
            } else {
                highString(primaryModule.applicationId, "applicationId")
            }
            "project.language" -> resolveLanguage(snapshot)
            "project.ui" -> resolveUi(snapshot)
            "android.compileSdk" -> if (primaryModule == null) {
                Resolution.Refused("No unambiguous primary module could be determined for android.compileSdk.")
            } else {
                highInt(primaryModule.androidSdk.compileSdk, "compileSdk")
            }
            "android.minSdk" -> if (primaryModule == null) {
                Resolution.Refused("No unambiguous primary module could be determined for android.minSdk.")
            } else {
                highInt(primaryModule.androidSdk.minSdk, "minSdk")
            }
            "android.targetSdk" -> if (primaryModule == null) {
                Resolution.Refused("No unambiguous primary module could be determined for android.targetSdk.")
            } else {
                highInt(primaryModule.androidSdk.targetSdk, "targetSdk")
            }
            "build.gradle" -> highString(snapshot.gradleWrapperVersion, "Gradle wrapper version")
            "build.agp" -> highString(snapshot.agpVersion, "Android Gradle Plugin version")
            "build.kotlin" -> highString(snapshot.kotlinPluginVersion, "Kotlin plugin version")
            else -> Resolution.Refused("Field '$field' is not supported by ${RemediationCatalogue.CURRENT_VERSION}.")
        }
    }

    private fun primaryModule(snapshot: ProjectSnapshot): ModuleSnapshot? {
        val withApplicationId = snapshot.modules.filter { it.applicationId is Fact.Detected }
        val withNamespace = snapshot.modules.filter { it.namespace is Fact.Detected }
        return when {
            withApplicationId.size == 1 -> withApplicationId.single()
            withApplicationId.isEmpty() && withNamespace.size == 1 -> withNamespace.single()
            snapshot.modules.size == 1 -> snapshot.modules.single()
            else -> null
        }
    }

    private fun resolveLanguage(snapshot: ProjectSnapshot): Resolution {
        val kotlinFacts = snapshot.modules.mapNotNull { module ->
            (module.languages.kotlin as? Fact.Detected)?.takeIf { it.value }
        }
        val javaFacts = snapshot.modules.mapNotNull { module ->
            (module.languages.java as? Fact.Detected)?.takeIf { it.value }
        }
        if (kotlinFacts.isNotEmpty() && javaFacts.isNotEmpty()) {
            return Resolution.Refused("Detected both Kotlin and Java sources; project language is ambiguous.")
        }
        val detected = when {
            kotlinFacts.isNotEmpty() -> "kotlin" to kotlinFacts
            javaFacts.isNotEmpty() -> "java" to javaFacts
            else -> return Resolution.Refused("No project language could be detected from sources.")
        }
        val high = detected.second.firstOrNull { it.confidence == Confidence.HIGH }
            ?: return Resolution.Refused("Detected ${detected.first} sources are not high-confidence.")
        return Resolution.Detected(detected.first, high.source.path, ScalarKind.STRING)
    }

    private fun resolveUi(snapshot: ProjectSnapshot): Resolution {
        val composeFacts = snapshot.modules.mapNotNull { module ->
            (module.ui.compose as? Fact.Detected)?.takeIf { it.value }
        }
        val xmlFacts = snapshot.modules.mapNotNull { module ->
            (module.ui.xmlLayoutCount as? Fact.Detected)?.takeIf { it.value > 0 }
        }
        if (composeFacts.isNotEmpty() && xmlFacts.isNotEmpty()) {
            return Resolution.Refused("Detected both Compose and XML layout signals; UI toolkit is ambiguous.")
        }
        val detected = when {
            composeFacts.isNotEmpty() -> "compose" to composeFacts
            xmlFacts.isNotEmpty() -> "xml" to xmlFacts
            else -> return Resolution.Refused("No UI toolkit could be detected from project signals.")
        }
        val high = detected.second.firstOrNull { it.confidence == Confidence.HIGH }
            ?: return Resolution.Refused("Detected ${detected.first} UI signals are not high-confidence.")
        return Resolution.Detected(detected.first, high.source.path, ScalarKind.STRING)
    }

    private fun highString(fact: Fact<String>, label: String): Resolution = when (fact) {
        is Fact.Detected -> if (fact.confidence == Confidence.HIGH) {
            Resolution.Detected(fact.value, fact.source.path, ScalarKind.STRING)
        } else {
            Resolution.Refused("Detected $label is only ${fact.confidence.name.lowercase()} confidence.")
        }
        is Fact.Inferred -> Resolution.Refused("Detected $label is inferred only: ${fact.reason}")
        is Fact.Unknown -> Resolution.Refused("Detected $label is unknown: ${fact.reason}")
    }

    private fun highInt(fact: Fact<Int>, label: String): Resolution = when (fact) {
        is Fact.Detected -> if (fact.confidence == Confidence.HIGH) {
            Resolution.Detected(fact.value.toString(), fact.source.path, ScalarKind.INTEGER)
        } else {
            Resolution.Refused("Detected $label is only ${fact.confidence.name.lowercase()} confidence.")
        }
        is Fact.Inferred -> Resolution.Refused("Detected $label is inferred only: ${fact.reason}")
        is Fact.Unknown -> Resolution.Refused("Detected $label is unknown: ${fact.reason}")
    }

    private fun replaceScalarField(
        currentText: String,
        fieldPath: String,
        newValue: String,
        kind: ScalarKind,
    ): EditResult {
        val parts = fieldPath.split('.')
        if (parts.size != 2) {
            return EditResult.Refused("Unsupported remediation field path '$fieldPath'.")
        }
        val section = parts[0]
        val key = parts[1]
        val lines = currentText.split("\n")
        val sectionIndex = findSectionLine(lines, section)
            ?: return EditResult.Refused("Could not locate section '$section' in acli.yaml.")
        val matches = mutableListOf<Int>()
        var index = sectionIndex + 1
        while (index < lines.size) {
            val content = lines[index].removeSuffix("\r")
            val trimmed = content.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                index++
                continue
            }
            val indent = content.indexOfFirst { it != ' ' }.let { if (it == -1) content.length else it }
            if (indent == 0) {
                break
            }
            val colon = content.indexOf(':')
            if (colon > 0 && content.substring(0, colon).trim() == key) {
                matches.add(index)
            }
            index++
        }
        if (matches.isEmpty()) {
            return EditResult.Refused("Could not locate field '$fieldPath' in acli.yaml.")
        }
        if (matches.size > 1) {
            return EditResult.Refused("Field '$fieldPath' appears more than once in acli.yaml.")
        }

        val lineIndex = matches.single()
        val rawLine = lines[lineIndex]
        val hasCr = rawLine.endsWith("\r")
        val content = if (hasCr) rawLine.dropLast(1) else rawLine
        val colon = content.indexOf(':')
        if (colon <= 0) {
            return EditResult.Refused("Could not parse field '$fieldPath' in acli.yaml.")
        }
        val commentStart = findCommentStart(content)
        val valueAreaEnd = commentStart ?: content.length
        val segment = content.substring(colon + 1, valueAreaEnd)
        val leadingSpaces = segment.takeWhile { it == ' ' }.length
        val trailingSpaces = segment.takeLastWhile { it == ' ' }.length
        if (leadingSpaces + trailingSpaces >= segment.length) {
            return EditResult.Refused("Field '$fieldPath' has no scalar value to replace.")
        }
        val valueStart = colon + 1 + leadingSpaces
        val valueEnd = valueAreaEnd - trailingSpaces
        val rawValue = content.substring(valueStart, valueEnd)
        val replacement = formatScalar(rawValue, newValue, kind)
        val updatedContent = content.substring(0, valueStart) + replacement + content.substring(valueEnd)
        val updatedLines = lines.toMutableList()
        updatedLines[lineIndex] = updatedContent + if (hasCr) "\r" else ""
        return EditResult.Replaced(updatedLines.joinToString("\n"))
    }

    private fun findSectionLine(lines: List<String>, section: String): Int? {
        for (index in lines.indices) {
            val content = lines[index].removeSuffix("\r")
            val trimmed = content.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue
            }
            val indent = content.indexOfFirst { it != ' ' }.let { if (it == -1) content.length else it }
            if (indent != 0) {
                continue
            }
            val colon = content.indexOf(':')
            if (colon > 0 && content.substring(0, colon).trim() == section) {
                return index
            }
        }
        return null
    }

    private fun findCommentStart(line: String): Int? {
        var quote: Char? = null
        var index = 0
        while (index < line.length) {
            val char = line[index]
            if (quote != null) {
                if (quote == '"' && char == '\\') {
                    index += 2
                    continue
                }
                if (char == quote) {
                    if (quote == '\'' && index + 1 < line.length && line[index + 1] == '\'') {
                        index += 2
                        continue
                    }
                    quote = null
                }
            } else if (char == '"' || char == '\'') {
                quote = char
            } else if (char == '#' && (index == 0 || line[index - 1].isWhitespace())) {
                return index
            }
            index++
        }
        return null
    }

    private fun formatScalar(rawValue: String, newValue: String, kind: ScalarKind): String = when (kind) {
        ScalarKind.INTEGER -> newValue
        ScalarKind.STRING -> when {
            rawValue.length >= 2 && rawValue.startsWith("\"") && rawValue.endsWith("\"") ->
                "\"${escapeDoubleQuoted(newValue)}\""
            rawValue.length >= 2 && rawValue.startsWith("'") && rawValue.endsWith("'") ->
                "'${newValue.replace("'", "''")}'"
            isSafeUnquoted(newValue) -> newValue
            else -> "\"${escapeDoubleQuoted(newValue)}\""
        }
    }

    private fun isSafeUnquoted(value: String): Boolean {
        if (value.isEmpty() || value != value.trim()) {
            return false
        }
        if (value in setOf("true", "false", "null", "~")) {
            return false
        }
        if (INTEGER_REGEX.matches(value)) {
            return false
        }
        if (value.startsWith("[") || value.startsWith("{") || value == "-" || value.startsWith("- ")) {
            return false
        }
        if (value.startsWith("\"") || value.startsWith("'") || value.contains('#')) {
            return false
        }
        if (value.any { it == '\n' || it == '\r' || it == '\t' }) {
            return false
        }
        return true
    }

    private fun escapeDoubleQuoted(value: String): String = buildString {
        for (char in value) {
            when (char) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\t' -> append("\\t")
                '\r' -> append("\\r")
                else -> append(char)
            }
        }
    }

    private fun readTextOrNull(path: Path): String? =
        try {
            if (Files.isRegularFile(path)) Files.readString(path) else null
        } catch (_: IOException) {
            null
        }

    private sealed interface Resolution {
        data class Detected(val value: String, val source: String?, val kind: ScalarKind) : Resolution
        data class Refused(val reason: String) : Resolution
    }

    private enum class ScalarKind { STRING, INTEGER }

    private sealed interface EditResult {
        data class Replaced(val text: String) : EditResult
        data class Refused(val reason: String) : EditResult
    }

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
        const val CONFIG_MISMATCH_RULE = "config-mismatch"
        val INTEGER_REGEX = Regex("""^-?(0|[1-9][0-9]*)$""")
    }
}
