package wendev.acli.core.common

import wendev.acli.core.domain.BuildValidationResult
import java.nio.file.Path

/** Contract for optional post-create build validation of a generated project. */
fun interface BuildValidator {
    fun validate(targetDirectory: Path): BuildValidationResult
}
