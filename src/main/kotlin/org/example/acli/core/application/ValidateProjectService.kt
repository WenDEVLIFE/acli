package org.example.acli.core.application

import org.example.acli.core.configuration.AcliConfigLoader
import org.example.acli.core.configuration.ConfigConsistencyChecker
import org.example.acli.core.configuration.ConfigLoadResult
import org.example.acli.core.domain.AcliConfiguration
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.core.domain.ValidationFinding
import org.example.acli.engines.compatibility.CompatibilityValidator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Path

/** Orchestrates read-only compatibility validation across inspection facts and `acli.yaml`. */
class ValidateProjectService(
    private val inspector: ProjectInspector,
    private val compatibilityValidator: CompatibilityValidator = CompatibilityValidator(),
    private val configLoader: AcliConfigLoader = AcliConfigLoader(),
    private val consistencyChecker: ConfigConsistencyChecker = ConfigConsistencyChecker(),
) {

    fun validate(target: Path): List<ValidationFinding> {
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        return validateSnapshot(root, snapshot)
    }

    internal fun validateSnapshot(root: Path, snapshot: ProjectSnapshot): List<ValidationFinding> {
        val findings = mutableListOf<ValidationFinding>()

        val configuration: AcliConfiguration? = when (val loaded = configLoader.loadFile(root.resolve(CONFIG_FILE_NAME))) {
            is ConfigLoadResult.Missing -> null
            is ConfigLoadResult.Invalid -> {
                loaded.errors.forEach { error ->
                    val location = error.path.ifEmpty { CONFIG_FILE_NAME }
                    val lineSuffix = error.line?.let { " (line $it)" }.orEmpty()
                    findings.add(
                        ValidationFinding(
                            ruleId = "config-invalid",
                            severity = FindingSeverity.ERROR,
                            message = "$location$lineSuffix: ${error.message}",
                            file = CONFIG_FILE_NAME,
                            value = error.path.ifEmpty { null },
                            remediation = "Fix acli.yaml according to docs/specifications/project-configuration.md.",
                        ),
                    )
                }
                null
            }
            is ConfigLoadResult.Valid -> loaded.configuration
        }

        if (configuration != null) {
            consistencyChecker.compare(configuration, snapshot).forEach { mismatch ->
                findings.add(
                    ValidationFinding(
                        ruleId = "config-mismatch",
                        severity = FindingSeverity.WARNING,
                        message = "acli.yaml field '${mismatch.field}' is '${mismatch.configured}' " +
                            "but the project declares '${mismatch.detected}'.",
                        file = mismatch.detectedSource ?: CONFIG_FILE_NAME,
                        value = "${mismatch.field}=${mismatch.configured}",
                        remediation = "Update acli.yaml or the project declaration so they agree; ACLI does not rewrite either side.",
                    ),
                )
            }
        }

        findings.addAll(compatibilityValidator.validate(snapshot, configuration))
        return findings.sortedWith(
            compareBy<ValidationFinding> { it.severity.ordinal }
                .thenBy { it.ruleId }
                .thenBy { it.message },
        )
    }

    private companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
    }
}
