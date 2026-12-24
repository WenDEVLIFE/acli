package wendev.acli.engines.generator

import wendev.acli.core.common.ProjectPaths
import wendev.acli.core.domain.GenerationChange
import wendev.acli.core.domain.GenerationChangePlan
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.GenerationCreate
import wendev.acli.core.domain.GenerationDelete
import wendev.acli.core.domain.GenerationUpdate
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Declarative operations accepted by [GenerationPlanBuilder]. */
sealed interface GenerationOperation {
    val relativePath: String
    val description: String

    data class CreateFile(
        override val relativePath: String,
        val content: String,
        override val description: String,
    ) : GenerationOperation

    data class ReplaceText(
        override val relativePath: String,
        val anchor: String,
        val replacement: String,
        override val description: String,
    ) : GenerationOperation

    data class InsertBefore(
        override val relativePath: String,
        val anchor: String,
        val text: String,
        override val description: String,
    ) : GenerationOperation

    data class InsertAfter(
        override val relativePath: String,
        val anchor: String,
        val text: String,
        override val description: String,
    ) : GenerationOperation

    data class DeleteFile(
        override val relativePath: String,
        override val description: String,
    ) : GenerationOperation
}

/**
 * Builds deterministic, conflict-checked generation plans from declarative operations.
 *
 * Multiple text-edit operations on the same existing file are composed sequentially into one
 * update. Existing files are never overwritten by create operations; text edits require a unique
 * anchor and fail on missing/ambiguous anchors or unreadable target files.
 */
class GenerationPlanBuilder {

    fun build(projectRoot: Path, operations: List<GenerationOperation>): GenerationChangePlan {
        val root = projectRoot.toAbsolutePath().normalize()
        val order = linkedSetOf<String>()
        val creates = linkedMapOf<String, GenerationCreate>()
        val deletes = linkedMapOf<String, GenerationDelete>()
        val originals = linkedMapOf<String, String>()
        val current = linkedMapOf<String, String>()
        val descriptions = linkedMapOf<String, MutableList<String>>()

        for (operation in operations) {
            val relative = normalizeRelativePath(operation.relativePath)
            val target = resolveInside(root, relative)
            when (operation) {
                is GenerationOperation.CreateFile -> {
                    if (relative in order) {
                        throw GenerationConflictException("Multiple operations target the same file: $relative")
                    }
                    if (Files.exists(target)) {
                        throw GenerationConflictException("File already exists: $relative")
                    }
                    order.add(relative)
                    creates[relative] = GenerationCreate(
                        relative,
                        operation.content.toByteArray(Charsets.UTF_8),
                        operation.description,
                    )
                }

                is GenerationOperation.DeleteFile -> {
                    if (relative in order) {
                        throw GenerationConflictException("Multiple operations target the same file: $relative")
                    }
                    val original = readExistingText(relative, target)
                    order.add(relative)
                    deletes[relative] = GenerationDelete(relative, original, operation.description)
                }

                is GenerationOperation.ReplaceText,
                is GenerationOperation.InsertBefore,
                is GenerationOperation.InsertAfter,
                -> {
                    if (relative in creates || relative in deletes) {
                        throw GenerationConflictException("Multiple operations target the same file: $relative")
                    }
                    val text = current.getOrPut(relative) {
                        val original = readExistingText(relative, target)
                        order.add(relative)
                        originals[relative] = original
                        original
                    }
                    val updated = applyTextOperation(relative, text, operation)
                    current[relative] = updated
                    descriptions.getOrPut(relative) { mutableListOf() }.add(operation.description)
                }
            }
        }

        val changes: List<GenerationChange> = order.mapNotNull { relative ->
            creates[relative]?.let { return@mapNotNull it }
            deletes[relative]?.let { return@mapNotNull it }
            val original = originals.getValue(relative)
            val updated = current.getValue(relative)
            when {
                updated == original -> null
                else -> GenerationUpdate(
                    relativePath = relative,
                    originalContent = original,
                    newContent = updated,
                    description = descriptions[relative].orEmpty().joinToString("; ").ifEmpty { "Update $relative" },
                )
            }
        }
        return GenerationChangePlan(changes)
    }

    private fun applyTextOperation(relative: String, text: String, operation: GenerationOperation): String {
        val newline = if (text.contains("\r\n")) "\r\n" else "\n"
        return when (operation) {
            is GenerationOperation.ReplaceText -> {
                requireUniqueAnchor(relative, text, operation.anchor)
                if (operation.replacement == operation.anchor) {
                    throw GenerationConflictException("Replacement is identical to the anchor in $relative.")
                }
                text.replaceFirst(operation.anchor, normalizeNewlines(operation.replacement, newline))
            }
            is GenerationOperation.InsertBefore -> {
                requireUniqueAnchor(relative, text, operation.anchor)
                if (operation.text.isEmpty()) {
                    throw GenerationConflictException("Inserted text must not be empty for $relative.")
                }
                text.replaceFirst(operation.anchor, normalizeNewlines(operation.text, newline) + operation.anchor)
            }
            is GenerationOperation.InsertAfter -> {
                requireUniqueAnchor(relative, text, operation.anchor)
                if (operation.text.isEmpty()) {
                    throw GenerationConflictException("Inserted text must not be empty for $relative.")
                }
                text.replaceFirst(operation.anchor, operation.anchor + normalizeNewlines(operation.text, newline))
            }
            else -> error("Unexpected non-text operation: ${operation::class.simpleName}")
        }
    }

    private fun normalizeNewlines(value: String, newline: String): String {
        val normalized = value.replace("\r\n", "\n")
        return if (newline == "\r\n") normalized.replace("\n", "\r\n") else normalized
    }

    private fun readExistingText(relative: String, target: Path): String {
        if (!Files.exists(target)) {
            throw GenerationConflictException("File not found: $relative")
        }
        if (!Files.isRegularFile(target)) {
            throw GenerationConflictException("Target is not a regular file: $relative")
        }
        return try {
            Files.readString(target)
        } catch (error: IOException) {
            throw GenerationConflictException("Target file is not readable UTF-8 text: $relative (${error.message})")
        }
    }

    private fun requireUniqueAnchor(relative: String, text: String, anchor: String) {
        if (anchor.isEmpty()) {
            throw GenerationConflictException("Anchor must not be empty for $relative.")
        }
        val count = countOccurrences(text, anchor)
        when {
            count == 0 -> throw GenerationConflictException(
                "Anchor not found in $relative: '${anchor.take(60)}'.",
            )
            count > 1 -> throw GenerationConflictException(
                "Ambiguous anchor in $relative: found $count occurrences; use a more specific anchor.",
            )
        }
    }

    private fun countOccurrences(text: String, anchor: String): Int {
        var count = 0
        var index = text.indexOf(anchor)
        while (index >= 0) {
            count++
            index = text.indexOf(anchor, index + anchor.length)
        }
        return count
    }

    private fun normalizeRelativePath(raw: String): String {
        val normalizedSeparators = raw.trim().replace('\\', '/')
        if (normalizedSeparators.isEmpty()) {
            throw GenerationConflictException("Planned path must not be empty.")
        }
        val path = Paths.get(normalizedSeparators)
        if (path.isAbsolute || path.any { it.toString() == ".." }) {
            throw GenerationConflictException("Planned path escapes the project root: $raw")
        }
        val normalized = path.normalize().toString().replace('\\', '/')
        if (normalized.isEmpty() || normalized == ".") {
            throw GenerationConflictException("Planned path must name a file inside the project root: $raw")
        }
        return normalized
    }

    private fun resolveInside(root: Path, relative: String): Path =
        ProjectPaths.resolveInside(root, Paths.get(relative))
            ?: throw GenerationConflictException("Planned path escapes the project root: $relative")
}
