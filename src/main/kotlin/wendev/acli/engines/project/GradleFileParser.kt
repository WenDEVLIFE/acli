package wendev.acli.engines.project

internal data class DeclaredPlugin(val id: String, val version: String?, val sourcePath: String)

internal data class ParsedCatalogEntry(
    val alias: String,
    val coordinate: String?,
    val version: String?,
) {
    val normalizedAlias: String
        get() = alias.replace('-', '.').replace('_', '.')
}

internal data class ParsedCatalog(
    val versions: Map<String, String>,
    val libraries: List<ParsedCatalogEntry>,
    val plugins: List<ParsedCatalogEntry>,
)

internal data class RawDependency(val configuration: String, val expression: String)

/**
 * Minimal, read-only parser for the subset of Gradle Kotlin/Groovy DSL and TOML catalog syntax
 * needed to report project facts. It never evaluates scripts.
 */
internal object GradleFileParser {

    fun stripComments(text: String): String {
        val result = StringBuilder(text.length)
        var index = 0
        var quote: Char? = null
        var lineComment = false
        var blockComment = false

        while (index < text.length) {
            val char = text[index]
            val next = text.getOrNull(index + 1)

            if (lineComment) {
                if (char == '\n') {
                    lineComment = false
                    result.append(char)
                }
                index++
                continue
            }

            if (blockComment) {
                if (char == '*' && next == '/') {
                    blockComment = false
                    index += 2
                } else {
                    if (char == '\n') {
                        result.append('\n')
                    }
                    index++
                }
                continue
            }

            if (quote != null) {
                result.append(char)
                if (char == '\\' && next != null) {
                    result.append(next)
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
                index++
                continue
            }

            when {
                char == '/' && next == '/' -> {
                    lineComment = true
                    index += 2
                }
                char == '/' && next == '*' -> {
                    blockComment = true
                    index += 2
                }
                char == '"' || char == '\'' -> {
                    quote = char
                    result.append(char)
                    index++
                }
                else -> {
                    result.append(char)
                    index++
                }
            }
        }

        return result.toString()
    }

    fun parseIncludes(settingsText: String): List<String> {
        val stripped = stripComments(settingsText)
        val rawNames = mutableListOf<String>()

        Regex("""\binclude\s*\(([^)]*)\)""").findAll(stripped).forEach { match ->
            rawNames.addAll(quotedStrings(match.groupValues[1]))
        }
        Regex("""(?m)^\s*include\s+(?!\()(.+)$""").findAll(stripped).forEach { match ->
            rawNames.addAll(quotedStrings(match.groupValues[1]))
        }

        return rawNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { if (it.startsWith(":")) it else ":$it" }
            .distinct()
    }

    fun parsePlugins(buildText: String, catalog: ParsedCatalog?): List<DeclaredPlugin> {
        val stripped = stripComments(buildText)
        val blocks = extractBlocks(stripped, "plugins")
        if (blocks.isEmpty()) {
            return emptyList()
        }

        val pluginText = blocks.joinToString("\n")
        val declared = mutableListOf<DeclaredPlugin>()

        Regex("""\bid\s*\(\s*["']([^"']+)["']\s*\)(?:\s*version\s*["']([^"']+)["'])?""")
            .findAll(pluginText)
            .forEach { match ->
                declared.add(DeclaredPlugin(match.groupValues[1], match.groupValues[2].takeIf { it.isNotBlank() }, ""))
            }

        Regex("""\bkotlin\s*\(\s*["']([^"']+)["']\s*\)(?:\s*version\s*["']([^"']+)["'])?""")
            .findAll(pluginText)
            .forEach { match ->
                val name = match.groupValues[1]
                val id = if (name.startsWith("org.jetbrains.kotlin.")) name else "org.jetbrains.kotlin.$name"
                declared.add(DeclaredPlugin(id, match.groupValues[2].takeIf { it.isNotBlank() }, ""))
            }

        Regex("""\balias\s*\(\s*libs\.plugins\.([A-Za-z0-9_.]+)\s*\)""")
            .findAll(pluginText)
            .forEach { match ->
                val accessor = match.groupValues[1]
                val entry = catalog?.plugins?.firstOrNull { it.normalizedAlias == accessor }
                if (entry != null && !entry.coordinate.isNullOrBlank()) {
                    declared.add(DeclaredPlugin(entry.coordinate, entry.version, ""))
                }
            }

        return declared.distinctBy { Triple(it.id, it.version, it.sourcePath) }
    }

    fun parseDependencyCalls(buildText: String): List<RawDependency> {
        val blocks = extractBlocks(stripComments(buildText), "dependencies")
        val calls = mutableListOf<RawDependency>()

        for (block in blocks) {
            var index = 0
            while (index < block.length) {
                val char = block[index]
                when {
                    char.isWhitespace() || char == ';' || char == ',' -> index++
                    char == '{' -> {
                        val close = findMatchingBrace(block, index)
                        index = if (close < 0) block.length else close + 1
                    }
                    char.isLetter() || char == '_' -> {
                        val start = index
                        while (index < block.length && (block[index].isLetterOrDigit() || block[index] == '_')) {
                            index++
                        }
                        val name = block.substring(start, index)
                        var lookahead = index
                        while (lookahead < block.length && block[lookahead].isWhitespace()) {
                            lookahead++
                        }
                        if (lookahead < block.length && block[lookahead] == '(') {
                            val close = findMatchingParen(block, lookahead)
                            if (close < 0) {
                                index = block.length
                            } else {
                                val expression = block.substring(lookahead + 1, close).trim()
                                if (expression.isNotEmpty()) {
                                    calls.add(RawDependency(name, expression))
                                }
                                index = close + 1
                            }
                        } else if (lookahead < block.length && block[lookahead] == '{') {
                            val close = findMatchingBrace(block, lookahead)
                            index = if (close < 0) block.length else close + 1
                        } else {
                            index = lookahead
                        }
                    }
                    else -> index++
                }
            }
        }

        return calls
    }

    fun parseCatalog(text: String): ParsedCatalog {
        var section = ""
        val versions = linkedMapOf<String, String>()
        val rawLibraries = mutableListOf<Pair<String, String>>()
        val rawPlugins = mutableListOf<Pair<String, String>>()

        for (rawLine in text.lines()) {
            val line = stripTomlComment(rawLine).trim()
            if (line.isEmpty()) {
                continue
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim()
                continue
            }
            val equalsIndex = line.indexOf('=')
            if (equalsIndex <= 0) {
                continue
            }
            val key = line.substring(0, equalsIndex).trim().trim('"', '\'')
            val rawValue = line.substring(equalsIndex + 1).trim()
            when (section) {
                "versions" -> unquote(rawValue)?.let { versions[key] = it }
                "libraries" -> rawLibraries.add(key to rawValue)
                "plugins" -> rawPlugins.add(key to rawValue)
            }
        }

        fun parseEntry(alias: String, rawValue: String, isPlugin: Boolean): ParsedCatalogEntry {
            if (rawValue.startsWith("{")) {
                val fields = parseInlineTable(rawValue) ?: emptyMap()
                val coordinate = if (isPlugin) {
                    fields["id"]
                } else {
                    fields["module"] ?: fields["name"]
                }
                val version = fields["version"] ?: fields["version.ref"]?.let { versions[it] }
                return ParsedCatalogEntry(alias, coordinate, version)
            }
            return when {
                isPlugin -> ParsedCatalogEntry(alias, unquote(rawValue), null)
                else -> {
                    val literal = unquote(rawValue)
                    if (literal == null) {
                        ParsedCatalogEntry(alias, null, null)
                    } else {
                        val parts = literal.split(':')
                        if (parts.size >= 3) {
                            ParsedCatalogEntry(alias, "${parts[0]}:${parts[1]}", parts[2])
                        } else {
                            ParsedCatalogEntry(alias, literal, null)
                        }
                    }
                }
            }
        }

        return ParsedCatalog(
            versions = versions,
            libraries = rawLibraries.map { (alias, value) -> parseEntry(alias, value, isPlugin = false) },
            plugins = rawPlugins.map { (alias, value) -> parseEntry(alias, value, isPlugin = true) },
        )
    }

    private fun extractBlocks(text: String, keyword: String): List<String> {
        val blocks = mutableListOf<String>()
        val pattern = Regex("""\b${Regex.escape(keyword)}\s*\{""")
        var searchFrom = 0
        while (true) {
            val match = pattern.find(text, searchFrom) ?: break
            val openIndex = text.indexOf('{', match.range.first)
            if (openIndex < 0) {
                break
            }
            val closeIndex = findMatchingBrace(text, openIndex)
            if (closeIndex < 0) {
                break
            }
            blocks.add(text.substring(openIndex + 1, closeIndex))
            searchFrom = closeIndex + 1
        }
        return blocks
    }

    private fun findMatchingParen(text: String, openIndex: Int): Int {
        var depth = 0
        var quote: Char? = null
        var index = openIndex
        while (index < text.length) {
            val char = text[index]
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
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) {
                            return index
                        }
                    }
                }
            }
            index++
        }
        return -1
    }

    private fun findMatchingBrace(text: String, openIndex: Int): Int {
        var depth = 0
        var quote: Char? = null
        var index = openIndex
        while (index < text.length) {
            val char = text[index]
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
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return index
                        }
                    }
                }
            }
            index++
        }
        return -1
    }

    private fun quotedStrings(text: String): List<String> =
        Regex("""["']([^"']+)["']""").findAll(text).map { it.groupValues[1] }.toList()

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

    private fun parseInlineTable(value: String): Map<String, String>? {
        val endIndex = value.lastIndexOf('}')
        if (!value.startsWith("{") || endIndex <= 0) {
            return null
        }
        val inner = value.substring(1, endIndex)
        val fields = linkedMapOf<String, String>()
        for (part in splitTopLevel(inner)) {
            val equalsIndex = part.indexOf('=')
            if (equalsIndex <= 0) {
                continue
            }
            val key = part.substring(0, equalsIndex).trim()
            val rawValue = part.substring(equalsIndex + 1).trim()
            fields[key] = unquote(rawValue) ?: rawValue
        }
        return fields
    }

    private fun splitTopLevel(text: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (quote != null) {
                current.append(char)
                if (char == '\\' && index + 1 < text.length) {
                    current.append(text[index + 1])
                    index += 2
                    continue
                }
                if (char == quote) {
                    quote = null
                }
            } else {
                when (char) {
                    '"', '\'' -> {
                        quote = char
                        current.append(char)
                    }
                    ',' -> {
                        parts.add(current.toString())
                        current.clear()
                    }
                    else -> current.append(char)
                }
            }
            index++
        }
        if (current.isNotEmpty()) {
            parts.add(current.toString())
        }
        return parts
    }

    private fun unquote(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.length >= 2) {
            val first = trimmed.first()
            val last = trimmed.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return trimmed.substring(1, trimmed.length - 1)
            }
        }
        return null
    }
}
