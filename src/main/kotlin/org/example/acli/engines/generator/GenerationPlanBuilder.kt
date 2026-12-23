package org.example.acli.engines.generator

import org.example.acli.core.domain.GenerationChange
import org.example.acli.core.domain.GenerationChangePlan
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.GenerationCreate
import org.example.acli.core.domain.GenerationDelete
import org.example.acli.core.domain.GenerationUpdate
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
 * Existing files are never overwritten by create operations; text edits require a unique anchor
 * and fail on missing/ambiguous anchors or unreadable target files.
 */
class GenerationPlanBuilder {

    fun build(projectRoot: Path, operations: List<GenerationOperation>): GenerationChangePlan {
        val root = projectRoot.toAbsolutePath().normalize()
        val seenPaths = mutableSetOf<String>()
        val changes = mutableListOf<GenerationChange>()

        for (operation in operations) {
            val relative = normalizeRelativePath(operation.relativePath)
            if (!seenPaths.add(relative)) {
                throw GenerationConflictException("Multiple operations target the same file: $relative")
            }
            val target = resolveInside(root, relative)
            changes.add(
                when (operation) {
                    is GenerationOperation.CreateFile -> buildCreate(relative, target, operation)
                    is GenerationOperation.ReplaceText -> buildReplace(relative, target, operation)
                    is GenerationOperation.InsertBefore -> buildInsert(relative, target, operation, before = true)
                    is GenerationOperation.InsertAfter -> buildInsert(relative, target, operation, before = false)
                    is GenerationOperation.DeleteFile -> buildDelete(relative, target, operation)
                },
            )
        }
        return GenerationChangePlan(changes)
    }

    private fun buildCreate(
        relative: String,
        target: Path,
        operation: GenerationOperation.CreateFile,
    ): GenerationChange {
        if (Files.exists(target)) {
            throw GenerationConflictException("File already exists: $relative")
        }
        return GenerationCreate(relative, operation.content.toByteArray(Charsets.UTF_8), operation.description)
    }

    private fun buildReplace(
        relative: String,
        target: Path,
        operation: GenerationOperation.ReplaceText,
    ): GenerationChange {
        val original = readExistingText(relative, target)
        requireUniqueAnchor(relative, original, operation.anchor)
        if (operation.replacement == operation.anchor) {
            throw GenerationConflictException("Replacement is identical to the anchor in $relative.")
        }
        val updated = original.replaceFirst(operation.anchor, operation.replacement)
        return GenerationUpdate(relative, original, updated, operation.description)
    }

    private fun buildInsert(
        relative: String,
        target: Path,
        operation: GenerationOperation,
        before: Boolean,
    ): GenerationChange {
        val original = readExistingText(relative, target)
        val anchor = when (operation) {
            is GenerationOperation.InsertBefore -> operation.anchor
            is GenerationOperation.InsertAfter -> operation.anchor
            else -> error("unreachable")
        }
        val text = when (operation) {
            is GenerationOperation.InsertBefore -> operation.text
            is GenerationOperation.InsertAfter -> operation.text
        }
        requireUniqueAnchor(relative, original, anchor)
        if (text.isEmpty()) {
            throw GenerationConflictException("Inserted text must not be empty for $relative.")
        }
        val replacement = if (before) text + anchor else anchor + text
        val updated = original.replaceFirst(anchor, replacement)
        return GenerationUpdate(relative, original, updated, operation.description)
    }

    private fun buildDelete(
        relative: String,
        target: Path,
        operation: GenerationOperation.DeleteFile,
    ): GenerationChange {
        val original = readExistingText(relative, target)
        return GenerationDelete(relative, original, operation.description)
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

    private fun resolveInside(root: Path, relative: String): Path {
        val target = root.resolve(relative).normalize()
        if (!target.startsWith(root) || target == root) {
            throw GenerationConflictException("Planned path escapes the project root: $relative")
        }
        return target
    }
}
