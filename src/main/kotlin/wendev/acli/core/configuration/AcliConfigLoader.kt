package wendev.acli.core.configuration

import wendev.acli.core.domain.AcliAndroidConfig
import wendev.acli.core.domain.AcliBuildConfig
import wendev.acli.core.domain.AcliConfiguration
import wendev.acli.core.domain.AcliGenerationConfig
import wendev.acli.core.domain.AcliProjectConfig
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.AcliTemplatesConfig
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.ConfigSchema
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

data class ConfigValidationError(val path: String, val message: String, val line: Int? = null)

sealed interface ConfigLoadResult {
    data class Valid(val configuration: AcliConfiguration) : ConfigLoadResult
    data class Invalid(val errors: List<ConfigValidationError>) : ConfigLoadResult
    data class Missing(val path: String) : ConfigLoadResult
}

/**
 * Read-only loader and strict schema validator for `acli.yaml`.
 *
 * Supports schema versions 1 to 4 (current: version 4, which requires the 5-field `structure`
 * block including `backend`). Versions 3 and 4 require the `structure` block (version 3 keeps the
 * original 4-field shape and rejects `backend` as an unknown field).
 * Parsing uses a dependency-free subset of YAML (nested mappings, scalar values, comments) and
 * rejects unknown fields, duplicate keys, malformed syntax, and unsupported schema versions with
 * field-path errors. The file is never modified.
 */
class AcliConfigLoader {

    fun load(projectRoot: Path): ConfigLoadResult {
        val file = projectRoot.resolve(CONFIG_FILE_NAME)
        return loadFile(file)
    }

    fun loadFile(file: Path): ConfigLoadResult {
        if (!Files.exists(file)) {
            return ConfigLoadResult.Missing(file.toString())
        }
        if (!Files.isRegularFile(file)) {
            return ConfigLoadResult.Invalid(
                listOf(ConfigValidationError(CONFIG_FILE_NAME, "Configuration path is not a regular file.")),
            )
        }
        val text = try {
            Files.readString(file)
        } catch (error: IOException) {
            return ConfigLoadResult.Invalid(
                listOf(ConfigValidationError(CONFIG_FILE_NAME, "Could not read configuration file: ${error.message}")),
            )
        }
        return loadText(text)
    }

    fun loadText(text: String): ConfigLoadResult {
        val parser = ConfigTextParser()
        val parsed = parser.parse(text)
        if (parsed.errors.isNotEmpty()) {
            return ConfigLoadResult.Invalid(parsed.errors)
        }
        val validator = ConfigSchemaValidator()
        val configuration = validator.validate(parsed.root)
        return if (configuration != null && validator.errors.isEmpty()) {
            ConfigLoadResult.Valid(configuration)
        } else {
            ConfigLoadResult.Invalid(validator.errors)
        }
    }

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
    }
}

private data class ParsedConfig(
    val root: Map<String, Any?>,
    val errors: List<ConfigValidationError>,
)

private data class SourceLine(val number: Int, val indent: Int, val text: String)

private sealed interface ScalarResult {
    data class Value(val value: Any) : ScalarResult
    data class Error(val message: String) : ScalarResult
}

/** Strict parser for the YAML subset required by `acli.yaml` schema versions 1 and 2. */
private class ConfigTextParser {

    fun parse(text: String): ParsedConfig {
        val errors = mutableListOf<ConfigValidationError>()
        val lines = tokenize(text, errors)
        if (lines.isEmpty()) {
            if (errors.isEmpty()) {
                errors.add(ConfigValidationError("", "Configuration file is empty."))
            }
            return ParsedConfig(emptyMap(), errors)
        }
        if (lines.first().indent != 0) {
            errors.add(ConfigValidationError("", "Root mapping must not be indented.", lines.first().number))
            return ParsedConfig(emptyMap(), errors)
        }
        val (root, _) = parseBlock(lines, 0, 0, "", errors)
        return ParsedConfig(root, errors)
    }

    private fun tokenize(text: String, errors: MutableList<ConfigValidationError>): List<SourceLine> {
        val lines = mutableListOf<SourceLine>()
        text.lines().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val leading = rawLine.takeWhile { it == ' ' || it == '\t' }
            if (leading.contains('\t')) {
                errors.add(
                    ConfigValidationError("", "Tabs are not allowed for indentation; use spaces.", lineNumber),
                )
                return@forEachIndexed
            }
            val withoutComment = stripComment(rawLine)
            if (withoutComment.isBlank()) {
                return@forEachIndexed
            }
            val indent = withoutComment.indexOfFirst { it != ' ' }.coerceAtLeast(0)
            lines.add(SourceLine(lineNumber, indent, withoutComment.trim()))
        }
        return lines
    }

    private fun parseBlock(
        lines: List<SourceLine>,
        startIndex: Int,
        blockIndent: Int,
        path: String,
        errors: MutableList<ConfigValidationError>,
    ): Pair<Map<String, Any?>, Int> {
        val result = linkedMapOf<String, Any?>()
        var index = startIndex
        while (index < lines.size) {
            val line = lines[index]
            if (line.indent < blockIndent) {
                break
            }
            if (line.indent > blockIndent) {
                errors.add(
                    ConfigValidationError(path.ifEmpty { "<root>" }, "Unexpected indentation.", line.number),
                )
                index++
                continue
            }
            val colonIndex = findMappingColon(line.text)
            if (colonIndex <= 0) {
                errors.add(
                    ConfigValidationError(path.ifEmpty { "<root>" }, "Expected a 'key: value' mapping entry.", line.number),
                )
                index++
                continue
            }
            val key = line.text.substring(0, colonIndex).trim()
            if (key.isEmpty()) {
                errors.add(ConfigValidationError(path.ifEmpty { "<root>" }, "Mapping key must not be empty.", line.number))
                index++
                continue
            }
            val fieldPath = if (path.isEmpty()) key else "$path.$key"
            if (result.containsKey(key)) {
                errors.add(ConfigValidationError(fieldPath, "Duplicate key '$key'.", line.number))
                index++
                continue
            }
            val rawValue = line.text.substring(colonIndex + 1).trim()
            if (rawValue.isEmpty()) {
                val nextIndex = index + 1
                if (nextIndex < lines.size && lines[nextIndex].indent > blockIndent) {
                    val (child, afterChild) = parseBlock(lines, nextIndex, lines[nextIndex].indent, fieldPath, errors)
                    result[key] = child
                    index = afterChild
                } else {
                    errors.add(ConfigValidationError(fieldPath, "Missing value for '$key'.", line.number))
                    result[key] = null
                    index++
                }
            } else {
                when (val scalar = parseScalar(rawValue)) {
                    is ScalarResult.Value -> result[key] = scalar.value
                    is ScalarResult.Error -> {
                        errors.add(ConfigValidationError(fieldPath, scalar.message, line.number))
                        result[key] = null
                    }
                }
                val nextIndex = index + 1
                if (nextIndex < lines.size && lines[nextIndex].indent > blockIndent) {
                    errors.add(
                        ConfigValidationError(fieldPath, "Unexpected indentation after a scalar value.", lines[nextIndex].number),
                    )
                    var skip = nextIndex
                    while (skip < lines.size && lines[skip].indent > blockIndent) {
                        skip++
                    }
                    index = skip
                } else {
                    index = nextIndex
                }
            }
        }
        return result to index
    }

    private fun parseScalar(raw: String): ScalarResult {
        if (raw.startsWith("\"")) {
            return parseDoubleQuoted(raw)
        }
        if (raw.startsWith("'")) {
            return parseSingleQuoted(raw)
        }
        if (raw.startsWith("[") || raw.startsWith("{") || raw == "-" || raw.startsWith("- ")) {
            return ScalarResult.Error("Lists and inline collections are not supported in acli.yaml.")
        }
        if (raw == "null" || raw == "~") {
            return ScalarResult.Error("Null values are not supported in acli.yaml.")
        }
        return when {
            raw == "true" -> ScalarResult.Value(true)
            raw == "false" -> ScalarResult.Value(false)
            INTEGER_REGEX.matches(raw) -> {
                val value = raw.toIntOrNull()
                    ?: return ScalarResult.Error("Integer is out of range: $raw")
                ScalarResult.Value(value)
            }
            else -> ScalarResult.Value(raw)
        }
    }

    private fun parseDoubleQuoted(raw: String): ScalarResult {
        if (raw.length < 2 || !raw.endsWith("\"")) {
            return ScalarResult.Error("Unterminated quoted string.")
        }
        val result = StringBuilder()
        var index = 1
        while (index < raw.length - 1) {
            val char = raw[index]
            if (char == '\\') {
                if (index + 1 >= raw.length - 1) {
                    return ScalarResult.Error("Invalid escape sequence in quoted string.")
                }
                when (val next = raw[index + 1]) {
                    '\\' -> result.append('\\')
                    '"' -> result.append('"')
                    'n' -> result.append('\n')
                    't' -> result.append('\t')
                    'r' -> result.append('\r')
                    else -> return ScalarResult.Error("Unsupported escape sequence: \\$next")
                }
                index += 2
            } else if (char == '"') {
                return ScalarResult.Error("Unescaped quote in quoted string.")
            } else {
                result.append(char)
                index++
            }
        }
        return ScalarResult.Value(result.toString())
    }

    private fun parseSingleQuoted(raw: String): ScalarResult {
        if (raw.length < 2 || !raw.endsWith("'")) {
            return ScalarResult.Error("Unterminated quoted string.")
        }
        val inner = raw.substring(1, raw.length - 1)
        val withoutEscapedQuotes = inner.replace("''", "")
        if (withoutEscapedQuotes.contains('\'')) {
            return ScalarResult.Error("Unescaped quote in quoted string.")
        }
        return ScalarResult.Value(inner.replace("''", "'"))
    }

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

    private fun findMappingColon(text: String): Int {
        var quote: Char? = null
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (quote != null) {
                if (quote == '"' && char == '\\') {
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
            } else if (char == '"' || char == '\'') {
                quote = char
            } else if (char == ':') {
                return index
            }
            index++
        }
        return -1
    }

    private companion object {
        val INTEGER_REGEX = Regex("""^-?(0|[1-9][0-9]*)$""")
    }
}

private class ConfigSchemaValidator {

    val errors = mutableListOf<ConfigValidationError>()

    fun validate(root: Map<String, Any?>): AcliConfiguration? {
        val version = validateVersion(root)
        val topLevelFields = if (version != null && version >= ConfigSchema.VERSION_3) {
            TOP_LEVEL_FIELDS_V3
        } else {
            TOP_LEVEL_FIELDS_V1_V2
        }
        checkUnknownFields(root, topLevelFields, "")

        val project = validateProject(root["project"], version ?: ConfigSchema.VERSION_1)
        val build = validateBuild(root["build"])
        val android = validateAndroid(root["android"])
        val structure = if (version != null && version >= ConfigSchema.VERSION_3) {
            validateStructure(root["structure"], version)
        } else {
            null
        }
        val templates = validateTemplates(root["templates"])
        val generation = validateGeneration(root["generation"])

        if (errors.isNotEmpty()) {
            return null
        }
        return AcliConfiguration(
            version = version ?: ConfigSchema.CURRENT_VERSION,
            project = project ?: return null,
            build = build,
            android = android,
            templates = templates ?: AcliTemplatesConfig(),
            generation = generation ?: AcliGenerationConfig(),
            structure = structure,
        )
    }

    private fun validateVersion(root: Map<String, Any?>): Int? {
        if (!root.containsKey("version")) {
            errors.add(ConfigValidationError("version", "Missing required field 'version'."))
            return null
        }
        val raw = root["version"]
        if (raw == null) {
            return null
        }
        if (raw !is Int) {
            errors.add(ConfigValidationError("version", "Expected an integer for 'version'."))
            return null
        }
        if (raw !in ConfigSchema.SUPPORTED_VERSIONS) {
            errors.add(
                ConfigValidationError(
                    "version",
                    "Unsupported schema version: $raw (supported: ${ConfigSchema.SUPPORTED_VERSIONS.joinToString(", ")}).",
                ),
            )
            return null
        }
        return raw
    }

    private fun validateProject(raw: Any?, version: Int): AcliProjectConfig? {
        if (!containsValue(raw)) {
            errors.add(ConfigValidationError("project", "Missing required field 'project'."))
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("project", "Expected a mapping for 'project'."))
            return null
        }
        val requiresNamespace = version >= ConfigSchema.VERSION_2
        checkUnknownFields(map, if (requiresNamespace) PROJECT_FIELDS_V2 else PROJECT_FIELDS_V1, "project")

        val name = requireString(map, "project", "name") { value ->
            if (value.isBlank()) {
                "Project name must not be blank."
            } else if (value.any { it == '/' || it == '\\' || it.isISOControl() }) {
                "Project name must not contain path separators or control characters."
            } else {
                null
            }
        }
        val packageName = requireString(map, "project", "package") { value ->
            if (!PACKAGE_NAME_REGEX.matches(value)) {
                "Invalid package name: '$value'."
            } else {
                null
            }
        }
        val namespace = if (requiresNamespace) {
            requireString(map, "project", "namespace") { value ->
                if (!PACKAGE_NAME_REGEX.matches(value)) {
                    "Invalid namespace: '$value'."
                } else {
                    null
                }
            }
        } else {
            null
        }
        val applicationId = requireString(map, "project", "applicationId") { value ->
            if (!APPLICATION_ID_REGEX.matches(value)) {
                "Invalid applicationId: '$value'."
            } else {
                null
            }
        }
        val language = requireString(map, "project", "language") { value ->
            if (value != "kotlin" && value != "java") {
                "Invalid language '$value'; expected 'kotlin' or 'java'."
            } else {
                null
            }
        }
        val ui = requireString(map, "project", "ui") { value ->
            if (value != "compose" && value != "xml") {
                "Invalid ui '$value'; expected 'compose' or 'xml'."
            } else {
                null
            }
        }

        if (name == null || packageName == null || applicationId == null || language == null || ui == null) {
            return null
        }
        if (requiresNamespace && namespace == null) {
            return null
        }
        return AcliProjectConfig(
            name = name,
            packageName = packageName,
            applicationId = applicationId,
            language = if (language == "kotlin") ProjectLanguage.KOTLIN else ProjectLanguage.JAVA,
            ui = if (ui == "compose") UiToolkit.COMPOSE else UiToolkit.XML,
            namespace = namespace,
        )
    }

    private fun validateBuild(raw: Any?): AcliBuildConfig? {
        if (!containsValue(raw)) {
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("build", "Expected a mapping for 'build'."))
            return null
        }
        checkUnknownFields(map, BUILD_FIELDS, "build")
        return AcliBuildConfig(
            gradle = optionalVersion(map, "build", "gradle"),
            agp = optionalVersion(map, "build", "agp"),
            kotlin = optionalVersion(map, "build", "kotlin"),
            jdk = optionalVersion(map, "build", "jdk"),
        )
    }

    private fun validateAndroid(raw: Any?): AcliAndroidConfig? {
        if (!containsValue(raw)) {
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("android", "Expected a mapping for 'android'."))
            return null
        }
        checkUnknownFields(map, ANDROID_FIELDS, "android")
        return AcliAndroidConfig(
            compileSdk = optionalApiLevel(map, "android", "compileSdk"),
            minSdk = optionalApiLevel(map, "android", "minSdk"),
            targetSdk = optionalApiLevel(map, "android", "targetSdk"),
        )
    }

    private fun validateStructure(raw: Any?, version: Int): AcliStructureConfig? {
        if (!containsValue(raw)) {
            errors.add(ConfigValidationError("structure", "Missing required field 'structure'."))
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("structure", "Expected a mapping for 'structure'."))
            return null
        }
        val requiresBackend = version >= ConfigSchema.VERSION_4
        checkUnknownFields(map, if (requiresBackend) STRUCTURE_FIELDS_V4 else STRUCTURE_FIELDS_V3, "structure")
        val database = requireStructureValue(map, "database", DatabaseOption.entries.map { it.id }.toSet())
        val networking = requireStructureValue(map, "networking", NetworkingOption.entries.map { it.id }.toSet())
        val di = requireStructureValue(map, "di", DiOption.entries.map { it.id }.toSet())
        val state = requireStructureValue(map, "stateManagement", StateManagementOption.entries.map { it.id }.toSet())
        val backend = if (requiresBackend) {
            requireStructureValue(map, "backend", BackendOption.entries.map { it.id }.toSet())
        } else {
            null
        }
        if (database == null || networking == null || di == null || state == null) {
            return null
        }
        if (requiresBackend && backend == null) {
            return null
        }
        return AcliStructureConfig(
            database = DatabaseOption.fromId(database) ?: return null,
            networking = NetworkingOption.fromId(networking) ?: return null,
            di = DiOption.fromId(di) ?: return null,
            stateManagement = StateManagementOption.fromId(state) ?: return null,
            backend = backend?.let { BackendOption.fromId(it) ?: return null } ?: BackendOption.NONE,
        )
    }

    private fun requireStructureValue(map: Map<String, Any?>, key: String, allowed: Set<String>): String? {
        val fieldPath = "structure.$key"
        if (!map.containsKey(key)) {
            errors.add(ConfigValidationError(fieldPath, "Missing required field '$fieldPath'."))
            return null
        }
        val raw = map[key]
        if (raw == null) {
            return null
        }
        if (raw !is String) {
            errors.add(ConfigValidationError(fieldPath, "Expected a string for '$fieldPath'."))
            return null
        }
        if (raw !in allowed) {
            errors.add(
                ConfigValidationError(
                    fieldPath,
                    "Invalid value '$raw' for '$fieldPath'; expected one of: ${allowed.joinToString(", ")}.",
                ),
            )
            return null
        }
        return raw
    }

    private fun validateTemplates(raw: Any?): AcliTemplatesConfig? {
        if (!containsValue(raw)) {
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("templates", "Expected a mapping for 'templates'."))
            return null
        }
        checkUnknownFields(map, TEMPLATES_FIELDS, "templates")
        val set = optionalString(map, "templates", "set") { value ->
            if (value.isBlank()) "Template set name must not be blank." else null
        } ?: "default"
        return AcliTemplatesConfig(set)
    }

    private fun validateGeneration(raw: Any?): AcliGenerationConfig? {
        if (!containsValue(raw)) {
            return null
        }
        val map = asMap(raw)
        if (map == null) {
            errors.add(ConfigValidationError("generation", "Expected a mapping for 'generation'."))
            return null
        }
        checkUnknownFields(map, GENERATION_FIELDS, "generation")
        val tests = if (!map.containsKey("tests")) {
            true
        } else {
            when (val value = map["tests"]) {
                null -> true
                is Boolean -> value
                else -> {
                    errors.add(ConfigValidationError("generation.tests", "Expected a boolean for 'tests'."))
                    true
                }
            }
        }
        return AcliGenerationConfig(tests)
    }

    private fun requireString(
        map: Map<String, Any?>,
        parentPath: String,
        key: String,
        validate: (String) -> String?,
    ): String? {
        val fieldPath = "$parentPath.$key"
        if (!map.containsKey(key)) {
            errors.add(ConfigValidationError(fieldPath, "Missing required field '$fieldPath'."))
            return null
        }
        val raw = map[key]
        if (raw == null) {
            return null
        }
        if (raw !is String) {
            errors.add(ConfigValidationError(fieldPath, "Expected a string for '$fieldPath'."))
            return null
        }
        val problem = validate(raw)
        if (problem != null) {
            errors.add(ConfigValidationError(fieldPath, problem))
            return null
        }
        return raw
    }

    private fun optionalString(
        map: Map<String, Any?>,
        parentPath: String,
        key: String,
        validate: (String) -> String?,
    ): String? {
        if (!map.containsKey(key)) {
            return null
        }
        val raw = map[key] ?: return null
        val fieldPath = "$parentPath.$key"
        if (raw !is String) {
            errors.add(ConfigValidationError(fieldPath, "Expected a string for '$fieldPath'."))
            return null
        }
        val problem = validate(raw)
        if (problem != null) {
            errors.add(ConfigValidationError(fieldPath, problem))
            return null
        }
        return raw
    }

    private fun optionalVersion(map: Map<String, Any?>, parentPath: String, key: String): String? =
        optionalString(map, parentPath, key) { value ->
            if (!VERSION_REGEX.matches(value)) {
                "Invalid version syntax for '$parentPath.$key': '$value'."
            } else {
                null
            }
        }

    private fun optionalApiLevel(map: Map<String, Any?>, parentPath: String, key: String): Int? {
        if (!map.containsKey(key)) {
            return null
        }
        val raw = map[key] ?: return null
        val fieldPath = "$parentPath.$key"
        if (raw !is Int) {
            errors.add(ConfigValidationError(fieldPath, "Expected an integer for '$fieldPath'."))
            return null
        }
        if (raw < 1) {
            errors.add(ConfigValidationError(fieldPath, "API level must be a positive integer: $raw."))
            return null
        }
        return raw
    }

    private fun checkUnknownFields(map: Map<String, Any?>, allowed: Set<String>, parentPath: String) {
        map.keys.filter { it !in allowed }.forEach { key ->
            val path = if (parentPath.isEmpty()) key else "$parentPath.$key"
            errors.add(ConfigValidationError(path, "Unknown field '$key'."))
        }
    }

    private fun containsValue(raw: Any?): Boolean = raw != null

    private fun asMap(raw: Any?): Map<String, Any?>? {
        if (raw !is Map<*, *>) {
            return null
        }
        val result = linkedMapOf<String, Any?>()
        raw.forEach { (key, value) ->
            if (key is String) {
                result[key] = value
            }
        }
        return result
    }

    private companion object {
        val TOP_LEVEL_FIELDS_V1_V2 = setOf("version", "project", "build", "android", "templates", "generation")
        val TOP_LEVEL_FIELDS_V3 = TOP_LEVEL_FIELDS_V1_V2 + "structure"
        val PROJECT_FIELDS_V1 = setOf("name", "package", "applicationId", "language", "ui")
        val PROJECT_FIELDS_V2 = PROJECT_FIELDS_V1 + "namespace"
        val STRUCTURE_FIELDS_V3 = setOf("database", "networking", "di", "stateManagement")
        val STRUCTURE_FIELDS_V4 = STRUCTURE_FIELDS_V3 + "backend"
        val BUILD_FIELDS = setOf("gradle", "agp", "kotlin", "jdk")
        val ANDROID_FIELDS = setOf("compileSdk", "minSdk", "targetSdk")
        val TEMPLATES_FIELDS = setOf("set")
        val GENERATION_FIELDS = setOf("tests")
        val PACKAGE_NAME_REGEX = Regex("""^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$""")
        val APPLICATION_ID_REGEX = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")
        val VERSION_REGEX = Regex("""^[0-9][0-9A-Za-z._+-]*$""")
    }
}
