package org.example.acli.core.application

import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.UiToolkit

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
}
