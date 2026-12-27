package wendev.acli.engines.migration

import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.ConfigMigrationPlan
import wendev.acli.core.domain.ConfigMigrationStepInfo
import wendev.acli.core.domain.ConfigSchema
import wendev.acli.core.domain.InvalidMigrationSourceException
import wendev.acli.core.domain.MigrationValidationException
import wendev.acli.core.domain.UnsupportedSchemaVersionException

/** One deterministic transformation between two consecutive `acli.yaml` schema versions. */
interface ConfigMigrationStep {
    val info: ConfigMigrationStepInfo

    /** Returns the transformed configuration text. Must not modify the source file. */
    fun migrate(content: String): String
}

/** Validates `acli.yaml` text for a migration step; an empty list means valid. */
fun interface ConfigMigrationValidator {
    fun validate(content: String): List<String>
}

class AcliConfigMigrationValidator : ConfigMigrationValidator {
    private val loader = AcliConfigLoader()

    override fun validate(content: String): List<String> =
        when (val loaded = loader.loadText(content)) {
            is ConfigLoadResult.Valid -> emptyList()
            is ConfigLoadResult.Invalid -> loaded.errors.map { error ->
                if (error.path.isEmpty()) error.message else "${error.path}: ${error.message}"
            }
            is ConfigLoadResult.Missing -> listOf("acli.yaml is missing.")
        }
}

/**
 * Schema migration 1 -> 2: schema version 2 requires an explicit `project.namespace`. The
 * migration copies `project.package` into `project.namespace` (when absent), preserves unrelated
 * lines/comments, and bumps the top-level schema version.
 */
class AddProjectNamespaceMigration : ConfigMigrationStep {

    override val info = ConfigMigrationStepInfo(
        id = "config-v1-to-v2-namespace",
        fromVersion = ConfigSchema.VERSION_1,
        toVersion = ConfigSchema.VERSION_2,
        title = "Add project.namespace",
        description = "Adds project.namespace (copied from project.package when absent) and bumps the schema version to 2.",
    )

    override fun migrate(content: String): String {
        val lines = content.lines().toMutableList()
        val projectIndex = lines.indexOfFirst { topLevelKey(it) == "project" }
        if (projectIndex < 0) {
            throw InvalidMigrationSourceException("acli.yaml is missing the required 'project' section.")
        }
        var packageValue: String? = null
        var packageIndent: String? = null
        var insertIndex = -1
        var index = projectIndex + 1
        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                index++
                continue
            }
            val indent = line.takeWhile { it == ' ' }
            if (indent.isEmpty()) {
                break
            }
            when (mappingKey(line)) {
                "namespace" -> return bumpVersion(content, info.toVersion)
                "package" -> {
                    packageValue = scalarStringValue(line)
                    packageIndent = indent
                    insertIndex = index + 1
                }
            }
            index++
        }
        if (packageValue == null || packageIndent == null || insertIndex < 0) {
            throw InvalidMigrationSourceException(
                "acli.yaml is missing project.package required for migration ${info.fromVersion} -> ${info.toVersion}.",
            )
        }
        lines.add(insertIndex, packageIndent + "namespace: \"" + escapeYaml(packageValue) + "\"")
        return bumpVersion(lines.joinToString(newlineOf(content)), info.toVersion)
    }
}

/** Version migration 2 -> 3: schema version 3 requires the structure selection block. */
class AddStructureSelectionsMigration : ConfigMigrationStep {

    override val info = ConfigMigrationStepInfo(
        id = "config-v2-to-v3-structure",
        fromVersion = ConfigSchema.VERSION_2,
        toVersion = ConfigSchema.VERSION_3,
        title = "Add structure selections",
        description = "Adds the required structure block with all groups set to none and bumps the schema version to 3.",
    )

    override fun migrate(content: String): String {
        val newline = newlineOf(content)
        val lines = content.split(newline).toMutableList()
        if (lines.any { topLevelKey(it) == "structure" }) {
            throw InvalidMigrationSourceException("acli.yaml already contains a structure section.")
        }
        val block = listOf(
            "structure:",
            "  database: none",
            "  networking: none",
            "  di: none",
            "  stateManagement: none",
        )
        val templatesIndex = lines.indexOfFirst { topLevelKey(it) == "templates" }
        if (templatesIndex >= 0) {
            val needsBlankAfter = templatesIndex == 0 || lines[templatesIndex - 1].isNotBlank()
            val inserted = if (needsBlankAfter) block + "" else block
            lines.addAll(templatesIndex, inserted)
        } else {
            val hadTrailingNewline = lines.isNotEmpty() && lines.last().isEmpty()
            if (hadTrailingNewline) {
                lines.removeAt(lines.lastIndex)
            }
            if (lines.isNotEmpty() && lines.last().isNotBlank()) {
                lines.add("")
            }
            lines.addAll(block)
            if (hadTrailingNewline) {
                lines.add("")
            }
        }
        return bumpVersion(lines.joinToString(newline), info.toVersion)
    }
}

/** Version migration 3 -> 4: schema version 4 adds the backend selection to the structure block. */
class AddBackendSelectionMigration : ConfigMigrationStep {

    override val info = ConfigMigrationStepInfo(
        id = "config-v3-to-v4-backend",
        fromVersion = ConfigSchema.VERSION_3,
        toVersion = ConfigSchema.VERSION_4,
        title = "Add backend selection",
        description = "Adds structure.backend set to none and bumps the schema version to 4.",
    )

    override fun migrate(content: String): String {
        val newline = newlineOf(content)
        val lines = content.split(newline).toMutableList()
        val structureIndex = lines.indexOfFirst { topLevelKey(it) == "structure" }
        if (structureIndex < 0) {
            throw InvalidMigrationSourceException("acli.yaml is missing the required 'structure' section.")
        }
        var stateIndex = -1
        var stateIndent: String? = null
        var index = structureIndex + 1
        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                index++
                continue
            }
            val indent = line.takeWhile { it == ' ' }
            if (indent.isEmpty()) {
                break
            }
            when (mappingKey(line)) {
                "backend" -> throw InvalidMigrationSourceException(
                    "acli.yaml structure already declares a backend selection.",
                )
                "stateManagement" -> {
                    if (stateIndex >= 0) {
                        throw InvalidMigrationSourceException(
                            "acli.yaml structure declares stateManagement more than once.",
                        )
                    }
                    stateIndex = index
                    stateIndent = indent
                }
            }
            index++
        }
        if (stateIndex < 0 || stateIndent == null) {
            throw InvalidMigrationSourceException(
                "acli.yaml is missing structure.stateManagement required for migration " +
                    "${info.fromVersion} -> ${info.toVersion}.",
            )
        }
        lines.add(stateIndex + 1, stateIndent + "backend: none")
        return bumpVersion(lines.joinToString(newline), info.toVersion)
    }
}

/** Versioned catalogue of configuration migrations forming a contiguous chain. */
class MigrationCatalog(steps: List<ConfigMigrationStep>) {
    private val orderedSteps: List<ConfigMigrationStep> = steps.sortedBy { it.info.fromVersion }

    val entries: List<ConfigMigrationStepInfo>
    val earliestVersion: Int
    val latestVersion: Int

    init {
        require(orderedSteps.isNotEmpty()) { "Migration catalog must contain at least one step." }
        orderedSteps.forEachIndexed { index, step ->
            val info = step.info
            require(info.id.isNotBlank()) { "Migration step id must not be blank." }
            require(info.fromVersion >= 1 && info.toVersion == info.fromVersion + 1) {
                "Migration step '${info.id}' must advance exactly one schema version (${info.fromVersion} -> ${info.toVersion})."
            }
            if (index > 0) {
                require(info.fromVersion == orderedSteps[index - 1].info.toVersion) {
                    "Migration steps must form a contiguous schema-version chain."
                }
            }
        }
        require(orderedSteps.map { it.info.id }.distinct().size == orderedSteps.size) {
            "Migration step ids must be unique."
        }
        entries = orderedSteps.map { it.info }
        earliestVersion = orderedSteps.first().info.fromVersion
        latestVersion = orderedSteps.last().info.toVersion
    }

    fun stepsFrom(version: Int): List<ConfigMigrationStep> {
        if (version == latestVersion) {
            return emptyList()
        }
        if (version < earliestVersion || version > latestVersion) {
            throw UnsupportedSchemaVersionException(
                "Unsupported acli.yaml schema version: $version (supported: $earliestVersion..$latestVersion).",
            )
        }
        return orderedSteps.filter { it.info.fromVersion >= version }
    }

    companion object {
        fun builtin(): MigrationCatalog = MigrationCatalog(
            listOf(
                AddProjectNamespaceMigration(),
                AddStructureSelectionsMigration(),
                AddBackendSelectionMigration(),
            ),
        )
    }
}

/**
 * Plans and validates versioned `acli.yaml` migrations without touching the file system.
 *
 * The engine refuses newer/unknown schema versions and invalid source content before any step
 * runs, and validates the migrated output before returning a plan. Already-current files produce a
 * plan with no steps and identical original/migrated content.
 */
class ConfigMigrationEngine(
    private val catalog: MigrationCatalog = MigrationCatalog.builtin(),
    private val validator: ConfigMigrationValidator = AcliConfigMigrationValidator(),
) {
    val steps: List<ConfigMigrationStepInfo> get() = catalog.entries
    val latestVersion: Int get() = catalog.latestVersion

    fun plan(content: String): ConfigMigrationPlan {
        val version = declaredSchemaVersion(content)
            ?: throw InvalidMigrationSourceException(
                "acli.yaml does not declare a valid integer 'version' field. No changes were made.",
            )
        if (version > catalog.latestVersion) {
            throw UnsupportedSchemaVersionException(
                "acli.yaml schema version $version is newer than supported " +
                    "(latest supported: ${catalog.latestVersion}). No changes were made.",
            )
        }
        if (version < catalog.earliestVersion) {
            throw UnsupportedSchemaVersionException(
                "Unsupported acli.yaml schema version: $version " +
                    "(oldest supported: ${catalog.earliestVersion}). No changes were made.",
            )
        }
        val sourceErrors = validator.validate(content)
        if (sourceErrors.isNotEmpty()) {
            throw InvalidMigrationSourceException(
                "acli.yaml is invalid and cannot be migrated: ${sourceErrors.joinToString("; ")}. No changes were made.",
            )
        }

        val steps = catalog.stepsFrom(version)
        if (steps.isEmpty()) {
            return ConfigMigrationPlan(
                currentVersion = version,
                targetVersion = version,
                steps = emptyList(),
                originalContent = content,
                migratedContent = content,
            )
        }

        var migrated = content
        for (step in steps) {
            migrated = step.migrate(migrated)
        }
        val outputErrors = validator.validate(migrated)
        if (outputErrors.isNotEmpty()) {
            throw MigrationValidationException(
                "Migration produced an invalid acli.yaml: ${outputErrors.joinToString("; ")}. No changes were made.",
            )
        }
        val targetVersion = declaredSchemaVersion(migrated)
        if (targetVersion != catalog.latestVersion) {
            throw MigrationValidationException(
                "Migration did not reach schema version ${catalog.latestVersion} " +
                    "(found: ${targetVersion ?: "none"}). No changes were made.",
            )
        }
        return ConfigMigrationPlan(
            currentVersion = version,
            targetVersion = catalog.latestVersion,
            steps = steps.map { it.info },
            originalContent = content,
            migratedContent = migrated,
        )
    }
}

/** Reads the top-level integer `version` value without evaluating the YAML document. */
internal fun declaredSchemaVersion(content: String): Int? {
    for (rawLine in content.lines()) {
        if (rawLine.isEmpty() || rawLine.startsWith(" ") || rawLine.startsWith("\t")) {
            continue
        }
        val line = stripComment(rawLine).trimEnd()
        val match = VERSION_LINE_REGEX.matchEntire(line) ?: continue
        return match.groupValues[2].toIntOrNull()
    }
    return null
}

private fun bumpVersion(content: String, toVersion: Int): String {
    val lines = content.lines().toMutableList()
    val index = lines.indexOfFirst { topLevelKey(it) == "version" }
    if (index < 0) {
        throw InvalidMigrationSourceException("acli.yaml is missing the required 'version' field.")
    }
    val match = VERSION_LINE_REGEX.matchEntire(lines[index].trimEnd())
        ?: throw InvalidMigrationSourceException("acli.yaml 'version' must be an integer schema version.")
    lines[index] = "version${match.groupValues[1]}$toVersion${match.groupValues[3]}"
    return lines.joinToString(newlineOf(content))
}

private fun newlineOf(content: String): String = if (content.contains("\r\n")) "\r\n" else "\n"

private fun topLevelKey(line: String): String? {
    if (line.isEmpty() || line.startsWith(" ") || line.startsWith("\t")) {
        return null
    }
    return mappingKey(line)
}

private fun mappingKey(line: String): String? {
    val withoutComment = stripComment(line).trim()
    if (withoutComment.isEmpty() || withoutComment.startsWith("#")) {
        return null
    }
    val colon = withoutComment.indexOf(':')
    if (colon <= 0) {
        return null
    }
    return withoutComment.substring(0, colon).trim()
}

private fun scalarStringValue(line: String): String? {
    val withoutComment = stripComment(line)
    val colon = withoutComment.indexOf(':')
    if (colon < 0) {
        return null
    }
    val raw = withoutComment.substring(colon + 1).trim()
    if (raw.isEmpty()) {
        return null
    }
    return when {
        raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"") ->
            unescapeDoubleQuoted(raw.substring(1, raw.length - 1))
        raw.length >= 2 && raw.startsWith("'") && raw.endsWith("'") ->
            raw.substring(1, raw.length - 1).replace("''", "'")
        else -> raw
    }
}

private fun unescapeDoubleQuoted(inner: String): String {
    val result = StringBuilder()
    var index = 0
    while (index < inner.length) {
        val char = inner[index]
        if (char == '\\' && index + 1 < inner.length) {
            when (val next = inner[index + 1]) {
                '\\' -> result.append('\\')
                '"' -> result.append('"')
                'n' -> result.append('\n')
                't' -> result.append('\t')
                'r' -> result.append('\r')
                else -> result.append(next)
            }
            index += 2
        } else {
            result.append(char)
            index++
        }
    }
    return result.toString()
}

private fun escapeYaml(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

private fun stripComment(line: String): String {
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
            return line.substring(0, index)
        }
        index++
    }
    return line
}

private val VERSION_LINE_REGEX = Regex("""^version(\s*:\s*)(-?\d+)(.*)$""")
