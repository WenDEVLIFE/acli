package wendev.acli.engines.dependency

import wendev.acli.core.common.ProjectPaths
import wendev.acli.core.domain.DependencyChangePlan
import wendev.acli.core.domain.DependencyEditConflictException
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.InvalidDependencyInputException
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.PlannedEdit
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.engines.project.GradleFileParser
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Computes deterministic, conflict-checked text edits for dependency and Version Catalog changes. */
class DependencyEditPlanner {

    fun addLiteralDependency(
        projectRoot: Path,
        snapshot: ProjectSnapshot,
        moduleSelector: String?,
        configuration: String,
        coordinate: String,
    ): DependencyChangePlan {
        validateConfiguration(configuration)
        parseLiteralCoordinate(coordinate)
        val root = projectRoot.toAbsolutePath().normalize()
        val module = resolveModule(snapshot, moduleSelector)
        val (relative, content) = readBuildFile(root, module)

        val duplicate = module.dependencies.any { dependency ->
            dependency.configuration == configuration &&
                (dependency.coordinate as? Fact.Detected)?.value == coordinate
        }
        if (duplicate) {
            throw DependencyEditConflictException(
                "Module ${module.name} already declares $configuration(\"$coordinate\").",
            )
        }

        val statement = "$configuration(\"$coordinate\")"
        val updated = insertDependencyStatement(content, statement, relative)
        return plan(relative, content, updated, "Add $statement to $relative")
    }

    fun removeLiteralDependency(
        projectRoot: Path,
        snapshot: ProjectSnapshot,
        moduleSelector: String?,
        configuration: String,
        coordinate: String,
    ): DependencyChangePlan {
        validateConfiguration(configuration)
        parseLiteralCoordinate(coordinate)
        val root = projectRoot.toAbsolutePath().normalize()
        val module = resolveModule(snapshot, moduleSelector)
        val (relative, content) = readBuildFile(root, module)
        val document = TextDocument.parse(content)
        val pattern = literalStatementRegex(configuration, coordinate)
        val matches = document.lines.withIndex().filter { (_, line) -> pattern.matches(line) }
        when {
            matches.isEmpty() -> throw DependencyEditConflictException(
                "Module ${module.name} does not declare a literal $configuration(\"$coordinate\") in $relative. " +
                    "Only single-line literal declarations are supported for removal.",
            )
            matches.size > 1 -> throw DependencyEditConflictException(
                "Module ${module.name} declares $configuration(\"$coordinate\") more than once in $relative; resolve manually.",
            )
        }
        val documentLines = document.lines.toMutableList()
        documentLines.removeAt(matches.single().index)
        val updated = document.copy(lines = documentLines).render()
        return plan(relative, content, updated, "Remove $configuration(\"$coordinate\") from $relative")
    }

    fun updateLiteralDependency(
        projectRoot: Path,
        snapshot: ProjectSnapshot,
        moduleSelector: String?,
        configuration: String,
        artifact: String,
        newVersion: String,
    ): DependencyChangePlan {
        validateConfiguration(configuration)
        parseArtifact(artifact)
        requireVersion(newVersion)
        val root = projectRoot.toAbsolutePath().normalize()
        val module = resolveModule(snapshot, moduleSelector)
        val (relative, content) = readBuildFile(root, module)
        val document = TextDocument.parse(content)
        val pattern = literalUpdateRegex(configuration, artifact)
        val matches = document.lines.withIndex().mapNotNull { (index, line) ->
            val match = pattern.matchEntire(line) ?: return@mapNotNull null
            Triple(index, match.groupValues[1], match.groupValues[2])
        }
        when {
            matches.isEmpty() -> throw DependencyEditConflictException(
                "Module ${module.name} has no literal $configuration declaration for $artifact in $relative. " +
                    "Version Catalog entries use `acli deps catalog update`.",
            )
            matches.size > 1 -> throw DependencyEditConflictException(
                "Module ${module.name} has multiple literal $configuration declarations for $artifact in $relative; resolve manually.",
            )
        }
        val (index, prefix, oldVersion) = matches.single()
        if (oldVersion == newVersion) {
            throw DependencyEditConflictException("$artifact already uses version $newVersion in $relative.")
        }
        val line = document.lines[index]
        val match = pattern.matchEntire(line)!!
        val suffix = match.groupValues[3]
        val newLine = prefix + "${artifact}:$newVersion" + suffix
        val documentLines = document.lines.toMutableList()
        documentLines[index] = newLine
        val updated = document.copy(lines = documentLines).render()
        return plan(relative, content, updated, "Update $artifact from $oldVersion to $newVersion in $relative")
    }

    fun addCatalogEntry(
        projectRoot: Path,
        coordinate: String,
        alias: String,
    ): DependencyChangePlan {
        validateAlias(alias)
        val (group, artifact, version) = parseLiteralCoordinate(coordinate)
        val root = projectRoot.toAbsolutePath().normalize()
        val relative = CATALOG_RELATIVE_PATH
        val path = ProjectPaths.resolveInside(root, Paths.get(relative))
        if (path == null || !Files.isRegularFile(path)) {
            throw DependencyEditConflictException("Version Catalog file not found: $relative.")
        }
        val content = readText(path, relative)
        validateCatalogSyntax(content, relative)
        val parsed = GradleFileParser.parseCatalog(content)
        if (parsed.libraries.any { it.alias == alias } || parsed.plugins.any { it.alias == alias }) {
            throw DependencyEditConflictException("Version Catalog alias '$alias' already exists in $relative.")
        }
        val existingModule = parsed.libraries.firstOrNull { it.coordinate == "$group:$artifact" }
        if (existingModule != null) {
            throw DependencyEditConflictException(
                "Version Catalog already declares module $group:$artifact under alias '${existingModule.alias}'.",
            )
        }
        val statement = "$alias = { module = \"$group:$artifact\", version = \"$version\" }"
        val updated = insertCatalogEntry(content, "libraries", statement, relative)
        return plan(relative, content, updated, "Add Version Catalog library '$alias' ($group:$artifact:$version) to $relative")
    }

    fun updateCatalogEntry(
        projectRoot: Path,
        alias: String,
        newVersion: String,
    ): DependencyChangePlan {
        validateAlias(alias)
        requireVersion(newVersion)
        val root = projectRoot.toAbsolutePath().normalize()
        val relative = CATALOG_RELATIVE_PATH
        val path = ProjectPaths.resolveInside(root, Paths.get(relative))
        if (path == null || !Files.isRegularFile(path)) {
            throw DependencyEditConflictException("Version Catalog file not found: $relative.")
        }
        val content = readText(path, relative)
        validateCatalogSyntax(content, relative)
        val document = TextDocument.parse(content)
        val aliasLines = findCatalogAliasLines(document.lines, alias)
        if (aliasLines.isEmpty()) {
            throw DependencyEditConflictException("Version Catalog alias '$alias' was not found in [libraries] or [plugins] of $relative.")
        }
        if (aliasLines.size > 1) {
            throw DependencyEditConflictException("Version Catalog alias '$alias' is declared more than once in $relative; resolve manually.")
        }
        val entryIndex = aliasLines.single()
        val entryLine = document.lines[entryIndex]
        if (!entryLine.contains('{')) {
            throw DependencyEditConflictException("Unsupported Version Catalog entry form for alias '$alias' in $relative.")
        }
        val documentLines = document.lines.toMutableList()
        val inlineVersion = Regex("""\bversion\s*=\s*["']([^"']+)["']""").find(entryLine)
        val versionRef = Regex("""\bversion\.ref\s*=\s*["']([^"']+)["']""").find(entryLine)
        val oldVersion: String
        if (inlineVersion != null) {
            oldVersion = inlineVersion.groupValues[1]
            if (oldVersion == newVersion) {
                throw DependencyEditConflictException("Version Catalog alias '$alias' already uses version $newVersion in $relative.")
            }
            documentLines[entryIndex] = replaceGroupValue(entryLine, inlineVersion, newVersion)
        } else if (versionRef != null) {
            val ref = versionRef.groupValues[1]
            val refPattern = Regex("""^(\s*${Regex.escape(ref)}\s*=\s*["'])([^"']+)(["'].*)$""")
            val matches = document.lines.withIndex().mapNotNull { (index, line) ->
                refPattern.matchEntire(line)?.let { match -> Triple(index, match, line) }
            }
            when {
                matches.isEmpty() -> throw DependencyEditConflictException(
                    "Version Catalog version.ref '$ref' for alias '$alias' was not found in [versions] of $relative.",
                )
                matches.size > 1 -> throw DependencyEditConflictException(
                    "Version Catalog version '$ref' is declared more than once in $relative; resolve manually.",
                )
            }
            val (refIndex, _, refLine) = matches.single()
            val match = refPattern.matchEntire(refLine)!!
            oldVersion = match.groupValues[2]
            if (oldVersion == newVersion) {
                throw DependencyEditConflictException("Version Catalog alias '$alias' already uses version $newVersion in $relative.")
            }
            documentLines[refIndex] = match.groupValues[1] + newVersion + match.groupValues[3]
        } else {
            throw DependencyEditConflictException(
                "Version Catalog alias '$alias' has no declared version (versionless entry cannot be version-updated).",
            )
        }
        val updated = document.copy(lines = documentLines).render()
        return plan(relative, content, updated, "Update Version Catalog entry '$alias' from $oldVersion to $newVersion in $relative")
    }

    fun removeCatalogEntry(
        projectRoot: Path,
        alias: String,
    ): DependencyChangePlan {
        validateAlias(alias)
        val root = projectRoot.toAbsolutePath().normalize()
        val relative = CATALOG_RELATIVE_PATH
        val path = ProjectPaths.resolveInside(root, Paths.get(relative))
        if (path == null || !Files.isRegularFile(path)) {
            throw DependencyEditConflictException("Version Catalog file not found: $relative.")
        }
        val content = readText(path, relative)
        validateCatalogSyntax(content, relative)
        val document = TextDocument.parse(content)
        val aliasLines = findCatalogAliasLines(document.lines, alias)
        when {
            aliasLines.isEmpty() -> throw DependencyEditConflictException(
                "Version Catalog alias '$alias' was not found in [libraries] or [plugins] of $relative.",
            )
            aliasLines.size > 1 -> throw DependencyEditConflictException(
                "Version Catalog alias '$alias' is declared more than once in $relative; resolve manually.",
            )
        }
        val documentLines = document.lines.toMutableList()
        documentLines.removeAt(aliasLines.single())
        val updated = document.copy(lines = documentLines).render()
        return plan(relative, content, updated, "Remove Version Catalog entry '$alias' from $relative")
    }

    private fun plan(relativePath: String, original: String, updated: String, description: String): DependencyChangePlan =
        DependencyChangePlan(
            listOf(
                PlannedEdit(
                    relativePath = relativePath,
                    originalContent = original,
                    newContent = updated,
                    description = description,
                ),
            ),
        )

    private fun resolveModule(snapshot: ProjectSnapshot, selector: String?): ModuleSnapshot {
        val modules = snapshot.modules
        if (selector.isNullOrBlank()) {
            if (modules.size == 1) {
                return modules.single()
            }
            if (modules.isEmpty()) {
                throw DependencyEditConflictException("No modules were detected in the target project.")
            }
            throw InvalidDependencyInputException(
                "Project has ${modules.size} modules; pass --module <module> (available: ${modules.joinToString { it.name }}).",
            )
        }
        val normalized = selector.trim().removePrefix(":")
        val matches = modules.filter { module ->
            module.name == selector.trim() || module.directory == selector.trim() ||
                module.name.removePrefix(":") == normalized
        }
        return when (matches.size) {
            1 -> matches.single()
            0 -> throw DependencyEditConflictException(
                "Module '$selector' was not found (available: ${modules.joinToString { it.name }}).",
            )
            else -> throw DependencyEditConflictException(
                "Module selector '$selector' is ambiguous: ${matches.joinToString { it.name }}.",
            )
        }
    }

    private fun readBuildFile(root: Path, module: ModuleSnapshot): Pair<String, String> {
        val buildFact = module.buildScript as? Fact.Detected
            ?: throw DependencyEditConflictException("Module ${module.name} has no readable build script.")
        val relative = buildFact.value
        val path = ProjectPaths.resolveInside(root, Paths.get(relative))
        if (path == null || !Files.isRegularFile(path)) {
            throw DependencyEditConflictException("Build script not found for module ${module.name}: $relative.")
        }
        return relative to readText(path, relative)
    }

    private fun readText(path: Path, relative: String): String =
        try {
            Files.readString(path)
        } catch (error: IOException) {
            throw DependencyEditConflictException("Could not read $relative: ${error.message}")
        }

    private fun literalStatementRegex(configuration: String, coordinate: String): Regex =
        Regex("""^(\s*)${Regex.escape(configuration)}\s*\(\s*["']${Regex.escape(coordinate)}["']\s*\)\s*$""")

    private fun literalUpdateRegex(configuration: String, artifact: String): Regex =
        Regex("""^(\s*${Regex.escape(configuration)}\s*\(\s*["'])${Regex.escape(artifact)}:([^"']+)(["']\s*\)\s*)$""")

    private fun insertDependencyStatement(content: String, statement: String, relative: String): String {
        val document = TextDocument.parse(content)
        val lines = document.lines.toMutableList()
        val blockStarts = lines.withIndex().filter { (_, line) ->
            Regex("""^\s*dependencies\s*\{(.*)$""").matches(line)
        }
        if (blockStarts.size > 1) {
            throw DependencyEditConflictException("Multiple dependencies blocks are not supported in $relative; edit manually.")
        }
        if (blockStarts.size == 1) {
            val (startIndex, startLine) = blockStarts.single()
            val afterOpen = Regex("""^\s*dependencies\s*\{(.*)$""").matchEntire(startLine)!!.groupValues[1].trim()
            if (afterOpen.isNotEmpty()) {
                throw DependencyEditConflictException("Unsupported single-line dependencies block in $relative; edit manually.")
            }
            var depth = braceDelta(startLine)
            var closeIndex = -1
            for (index in startIndex + 1 until lines.size) {
                depth += braceDelta(lines[index])
                if (depth == 0) {
                    closeIndex = index
                    break
                }
            }
            if (closeIndex < 0) {
                throw DependencyEditConflictException("Unbalanced dependencies block in $relative; edit manually.")
            }
            val closeLine = lines[closeIndex]
            if (closeLine.trim() != "}") {
                throw DependencyEditConflictException("Unsupported dependencies block layout in $relative; edit manually.")
            }
            val closingIndent = closeLine.takeWhile { it == ' ' }
            lines.add(closeIndex, "$closingIndent    $statement")
        } else {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) {
                lines.add("")
            }
            lines.add("dependencies {")
            lines.add("    $statement")
            lines.add("}")
            if (lines.size > 3 && lines[lines.size - 4].isEmpty()) {
                // keep one blank line before the new block
            }
        }
        return document.copy(lines = lines).render()
    }

    private fun insertCatalogEntry(content: String, section: String, statement: String, relative: String): String {
        val document = TextDocument.parse(content)
        val lines = document.lines.toMutableList()
        val headerPattern = Regex("""^\s*\[\s*${Regex.escape(section)}\s*\]\s*$""")
        val headers = lines.withIndex().filter { (_, line) -> headerPattern.matches(line) }
        if (headers.size > 1) {
            throw DependencyEditConflictException("Multiple [$section] sections are not supported in $relative; edit manually.")
        }
        if (headers.isEmpty()) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) {
                lines.add("")
            }
            lines.add("[$section]")
            lines.add(statement)
        } else {
            val headerIndex = headers.single().index
            var sectionEnd = lines.size
            for (index in headerIndex + 1 until lines.size) {
                val trimmed = lines[index].trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    sectionEnd = index
                    break
                }
            }
            var lastContent = headerIndex
            for (index in headerIndex + 1 until sectionEnd) {
                if (lines[index].isNotBlank()) {
                    lastContent = index
                }
            }
            val insertIndex = lastContent + 1
            lines.add(insertIndex, statement)
            if (insertIndex + 1 < lines.size) {
                val next = lines[insertIndex + 1].trim()
                if (next.startsWith("[") && next.endsWith("]")) {
                    lines.add(insertIndex + 1, "")
                }
            }
        }
        return document.copy(lines = lines).render()
    }

    private fun findCatalogAliasLines(lines: List<String>, alias: String): List<Int> {
        val pattern = Regex("""^\s*${Regex.escape(alias)}\s*=""")
        val result = mutableListOf<Int>()
        var section = ""
        lines.withIndex().forEach { (index, line) ->
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                section = trimmed.substring(1, trimmed.length - 1).trim()
            } else if ((section == "libraries" || section == "plugins") && pattern.containsMatchIn(line)) {
                result.add(index)
            }
        }
        return result
    }

    private fun replaceGroupValue(line: String, match: MatchResult, newValue: String): String {
        val group = match.groups[1] ?: return line
        return line.replaceRange(group.range, newValue)
    }

    private fun validateCatalogSyntax(text: String, relative: String) {
        text.lines().forEachIndexed { index, rawLine ->
            val withoutComment = stripTomlComment(rawLine)
            val trimmed = withoutComment.trim()
            if (trimmed.isEmpty()) {
                return@forEachIndexed
            }
            val isSection = trimmed.startsWith("[") && trimmed.endsWith("]")
            if (!isSection) {
                val equalsIndex = trimmed.indexOf('=')
                if (equalsIndex <= 0 || trimmed.substring(0, equalsIndex).isBlank()) {
                    throw DependencyEditConflictException("Malformed Version Catalog syntax in $relative at line ${index + 1}.")
                }
            }
        }
    }

    private fun stripTomlComment(line: String): String {
        var quote: Char? = null
        var index = 0
        while (index < line.length) {
            val char = line[index]
            if (quote != null) {
                if (char == '\\') {
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
            } else if (char == '"' || char == '\'') {
                quote = char
            } else if (char == '#') {
                return line.substring(0, index)
            }
            index++
        }
        return line
    }

    private fun braceDelta(line: String): Int {
        var delta = 0
        var quote: Char? = null
        var index = 0
        while (index < line.length) {
            val char = line[index]
            if (quote != null) {
                if (char == '\\') {
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
            } else {
                when (char) {
                    '"', '\'' -> quote = char
                    '{' -> delta++
                    '}' -> delta--
                    '/' -> if (index + 1 < line.length && line[index + 1] == '/') {
                        return delta
                    }
                }
            }
            index++
        }
        return delta
    }

    private fun validateConfiguration(configuration: String) {
        if (!CONFIGURATION_REGEX.matches(configuration)) {
            throw InvalidDependencyInputException(
                "Invalid configuration name '$configuration'; expected an identifier such as implementation or testImplementation.",
            )
        }
    }

    private fun parseLiteralCoordinate(coordinate: String): Triple<String, String, String> {
        val match = LITERAL_COORDINATE_REGEX.matchEntire(coordinate.trim())
            ?: throw InvalidDependencyInputException(
                "Invalid literal dependency coordinate '$coordinate'; expected group:artifact:version.",
            )
        val (group, artifact, version) = match.destructured
        requireStableVersion(version)
        return Triple(group, artifact, version)
    }

    private fun parseArtifact(artifact: String) {
        if (!ARTIFACT_REGEX.matches(artifact.trim())) {
            throw InvalidDependencyInputException(
                "Invalid dependency artifact '$artifact'; expected group:artifact.",
            )
        }
    }

    private fun requireVersion(version: String) {
        if (!VERSION_REGEX.matches(version.trim())) {
            throw InvalidDependencyInputException("Invalid dependency version '$version'.")
        }
        requireStableVersion(version.trim())
    }

    private fun requireStableVersion(version: String) {
        if (version.contains('+') || version.startsWith("latest.") || version.contains('[') || version.contains('(')) {
            throw InvalidDependencyInputException(
                "Dynamic dependency versions are not supported by static edits: '$version'.",
            )
        }
    }

    private fun validateAlias(alias: String) {
        if (!ALIAS_REGEX.matches(alias)) {
            throw InvalidDependencyInputException(
                "Invalid Version Catalog alias '$alias'; use letters, digits, '_' or '-' starting with a letter.",
            )
        }
    }

    private companion object {
        const val CATALOG_RELATIVE_PATH = "gradle/libs.versions.toml"
        val CONFIGURATION_REGEX = Regex("""^[A-Za-z][A-Za-z0-9_]*$""")
        val LITERAL_COORDINATE_REGEX = Regex("""^([A-Za-z0-9_.-]+):([A-Za-z0-9_.-]+):([A-Za-z0-9_.+-]+)$""")
        val ARTIFACT_REGEX = Regex("""^[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+$""")
        val VERSION_REGEX = Regex("""^[A-Za-z0-9_.+-]+$""")
        val ALIAS_REGEX = Regex("""^[A-Za-z][A-Za-z0-9_-]*$""")
    }
}

/** Line-oriented text helper that preserves the file's dominant line ending and trailing newline. */
private data class TextDocument(
    val lines: List<String>,
    val newline: String,
    val trailingNewline: Boolean,
) {
    fun render(): String = lines.joinToString(newline) + if (trailingNewline) newline else ""

    companion object {
        fun parse(text: String): TextDocument {
            val newline = if (text.contains("\r\n")) "\r\n" else "\n"
            val normalized = if (newline == "\r\n") text.replace("\r\n", "\n") else text
            val trailing = normalized.endsWith("\n")
            val body = if (trailing) normalized.dropLast(1) else normalized
            val lines = if (body.isEmpty()) emptyList() else body.split("\n")
            return TextDocument(lines, newline, trailing)
        }
    }
}
