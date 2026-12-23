package org.example.acli.core.common

import org.example.acli.core.domain.BuildValidationResult
import java.nio.file.Path

/** Contract for optional post-create build validation of a generated project. */
fun interface BuildValidator {
    fun validate(targetDirectory: Path): BuildValidationResult
}
