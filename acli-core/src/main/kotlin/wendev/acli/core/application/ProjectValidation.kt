package wendev.acli.core.application

import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.UiToolkit

internal object ProjectValidation {

    private val PROJECT_NAME_REGEX = Regex("""^[A-Za-z0-9][A-Za-z0-9 ._-]*$""")
    private val PACKAGE_NAME_REGEX = Regex("""^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$""")
    private val APPLICATION_ID_REGEX = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")

    fun requireValidProjectName(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) {
            throw InvalidProjectRequestException("Project name must not be blank.")
        }
        if (value.length > 100) {
            throw InvalidProjectRequestException("Project name must be 100 characters or fewer.")
        }
        if (!PROJECT_NAME_REGEX.matches(value)) {
            throw InvalidProjectRequestException(
                "Project name may contain only letters, digits, spaces, '.', '_' and '-' and must start with a letter or digit.",
            )
        }
        return value
    }

    fun requireValidPackageName(raw: String): String {
        val value = raw.trim()
        if (!PACKAGE_NAME_REGEX.matches(value)) {
            throw InvalidProjectRequestException(
                "Package name must be a dotted Java-style identifier (for example com.example.app): $value",
            )
        }
        val reserved = value.split('.').firstOrNull { it in RESERVED_KEYWORDS }
        if (reserved != null) {
            throw InvalidProjectRequestException(
                "Package name must not use reserved keyword '$reserved': $value",
            )
        }
        return value
    }

    fun requireValidApplicationId(raw: String): String {
        val value = raw.trim()
        if (!APPLICATION_ID_REGEX.matches(value)) {
            throw InvalidProjectRequestException(
                "Application ID must be dotted segments starting with a letter (for example com.example.app): $value",
            )
        }
        return value
    }

    fun requireSupportedCreateCombination(language: ProjectLanguage, ui: UiToolkit) {
        if (language == ProjectLanguage.JAVA && ui == UiToolkit.COMPOSE) {
            throw InvalidProjectRequestException(
                "Java with Jetpack Compose is not supported. Choose Kotlin with Compose, or use XML Views.",
            )
        }
    }

    /** Java keywords and Kotlin hard keywords, none of which may be used as a package segment. */
    private val RESERVED_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
        "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
        "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
        "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
        "volatile", "while", "true", "false", "null",
        "as", "fun", "in", "is", "object", "typealias", "typeof", "val", "var", "when",
    )
}
