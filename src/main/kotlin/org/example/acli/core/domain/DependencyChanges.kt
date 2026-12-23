package org.example.acli.core.domain

/** A single planned replacement of an existing text file. */
data class PlannedEdit(
    val relativePath: String,
    val originalContent: String,
    val newContent: String,
    val description: String,
)

/** Deterministic set of edits computed before any file is written. */
data class DependencyChangePlan(
    val edits: List<PlannedEdit>,
) {
    fun summary(): List<String> = edits.map { "${it.relativePath}: ${it.description}" }
}

class DependencyEditConflictException(message: String) : RuntimeException(message)

class InvalidDependencyInputException(message: String) : RuntimeException(message)
