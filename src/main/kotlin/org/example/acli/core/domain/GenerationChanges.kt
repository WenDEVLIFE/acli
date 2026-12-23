package org.example.acli.core.domain

/** A single planned file change produced by a generation request. */
sealed interface GenerationChange {
    val relativePath: String
    val description: String
}

class GenerationCreate(
    override val relativePath: String,
    val content: ByteArray,
    override val description: String,
) : GenerationChange {
    fun text(): String = content.toString(Charsets.UTF_8)
}

data class GenerationUpdate(
    override val relativePath: String,
    val originalContent: String,
    val newContent: String,
    override val description: String,
) : GenerationChange

data class GenerationDelete(
    override val relativePath: String,
    val originalContent: String,
    override val description: String,
) : GenerationChange

/** Deterministic set of creates, updates, and deletes computed before any file is written. */
data class GenerationChangePlan(val changes: List<GenerationChange>) {
    init {
        require(changes.map { it.relativePath }.distinct().size == changes.size) {
            "Generation plan contains duplicate file paths."
        }
    }

    /** Deterministic human-readable preview lines for dry-run output. */
    fun preview(): List<String> = changes.map { change ->
        val verb = when (change) {
            is GenerationCreate -> "create"
            is GenerationUpdate -> "update"
            is GenerationDelete -> "delete"
        }
        "$verb ${change.relativePath}: ${change.description}"
    }
}

class GenerationConflictException(message: String) : RuntimeException(message)

class InvalidGenerationInputException(message: String) : RuntimeException(message)
