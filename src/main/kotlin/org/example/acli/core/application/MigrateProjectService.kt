package org.example.acli.core.application

import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.configuration.AcliConfigLoader
import org.example.acli.core.configuration.ConfigLoadResult
import org.example.acli.core.domain.ConfigMigrationPlan
import org.example.acli.core.domain.ConfigMigrationStepInfo
import org.example.acli.core.domain.GenerationChangePlan
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.MigrationConflictException
import org.example.acli.engines.generator.GenerationOperation
import org.example.acli.engines.generator.GenerationPlanBuilder
import org.example.acli.engines.migration.ConfigMigrationEngine
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

data class MigrateResult(
    val plan: ConfigMigrationPlan,
    val changePlan: GenerationChangePlan,
    val dryRun: Boolean,
    val applied: Boolean,
    val rolledBack: Boolean,
    val backupRelativePath: String?,
    val validationErrors: List<String>,
) {
    val alreadyCurrent: Boolean get() = !plan.required
}

/** Validates the written migration output after apply (empty list means valid). */
fun interface MigrationPostApplyValidator {
    fun validate(root: Path, plan: ConfigMigrationPlan): List<String>
}

class ConfigFilePostApplyValidator(
    private val loader: AcliConfigLoader = AcliConfigLoader(),
) : MigrationPostApplyValidator {
    override fun validate(root: Path, plan: ConfigMigrationPlan): List<String> =
        when (val loaded = loader.loadFile(root.resolve(ConfigMigrationPlan.CONFIG_FILE_NAME))) {
            is ConfigLoadResult.Valid -> if (loaded.configuration.version == plan.targetVersion) {
                emptyList()
            } else {
                listOf(
                    "Migrated acli.yaml declares schema version ${loaded.configuration.version}; " +
                        "expected ${plan.targetVersion}.",
                )
            }
            is ConfigLoadResult.Invalid -> loaded.errors.map { error ->
                if (error.path.isEmpty()) error.message else "${error.path}: ${error.message}"
            }
            is ConfigLoadResult.Missing -> listOf("Migrated acli.yaml is missing.")
        }
}

/**
 * Applies versioned `acli.yaml` migrations through the generation change-plan boundary.
 *
 * A pre-migration backup (`acli.yaml.v<from>.bak`) is created atomically with the migrated file;
 * preflight conflicts (for example an existing backup) refuse the migration without writes. If
 * post-apply validation fails, the change plan is restored (original file restored, backup
 * removed) and the result reports the rollback and validation errors.
 */
class MigrateProjectService(
    private val planBuilder: GenerationPlanBuilder = GenerationPlanBuilder(),
    private val applier: GenerationPlanApplier = GenerationPlanApplier(),
    private val engine: ConfigMigrationEngine = ConfigMigrationEngine(),
    private val postApplyValidator: MigrationPostApplyValidator = ConfigFilePostApplyValidator(),
) {
    val steps: List<ConfigMigrationStepInfo> get() = engine.steps
    val latestVersion: Int get() = engine.latestVersion

    fun migrate(target: Path, dryRun: Boolean): MigrateResult {
        val root = target.toAbsolutePath().normalize()
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw MigrationConflictException("Target directory does not exist or is not a directory: $target")
        }
        val configFile = root.resolve(ConfigMigrationPlan.CONFIG_FILE_NAME)
        if (!Files.isRegularFile(configFile)) {
            throw MigrationConflictException("acli.yaml not found in $root. Run `acli init` first.")
        }
        val content = try {
            Files.readString(configFile)
        } catch (error: IOException) {
            throw MigrationConflictException("Could not read acli.yaml: ${error.message}")
        }
        val plan = engine.plan(content)
        if (!plan.required) {
            return MigrateResult(
                plan = plan,
                changePlan = GenerationChangePlan(emptyList()),
                dryRun = dryRun,
                applied = false,
                rolledBack = false,
                backupRelativePath = null,
                validationErrors = emptyList(),
            )
        }

        val backupRelative = plan.backupRelativePath
            ?: throw MigrationConflictException("Migration plan is missing a backup path.")
        val stepTitles = plan.steps.joinToString(", ") { it.title }
        val operations = listOf(
            GenerationOperation.CreateFile(
                relativePath = backupRelative,
                content = plan.originalContent,
                description = "Back up acli.yaml before migration",
            ),
            GenerationOperation.ReplaceText(
                relativePath = ConfigMigrationPlan.CONFIG_FILE_NAME,
                anchor = plan.originalContent,
                replacement = plan.migratedContent,
                description = "Migrate acli.yaml v${plan.currentVersion} -> v${plan.targetVersion} ($stepTitles)",
            ),
        )
        val changePlan = try {
            planBuilder.build(root, operations)
        } catch (error: GenerationConflictException) {
            throw MigrationConflictException("Migration conflict: ${error.message}")
        }
        if (dryRun) {
            return MigrateResult(
                plan = plan,
                changePlan = changePlan,
                dryRun = true,
                applied = false,
                rolledBack = false,
                backupRelativePath = backupRelative,
                validationErrors = emptyList(),
            )
        }
        try {
            applier.apply(root, changePlan)
        } catch (error: GenerationConflictException) {
            throw MigrationConflictException("Migration conflict: ${error.message}")
        } catch (error: IOException) {
            throw MigrationConflictException("Could not write migration changes: ${error.message}")
        }

        val validationErrors = postApplyValidator.validate(root, plan)
        if (validationErrors.isNotEmpty()) {
            try {
                applier.restore(root, changePlan)
            } catch (error: Exception) {
                throw MigrationConflictException(
                    "Migration validation failed and changes could not be rolled back: ${error.message}",
                )
            }
            return MigrateResult(
                plan = plan,
                changePlan = changePlan,
                dryRun = false,
                applied = false,
                rolledBack = true,
                backupRelativePath = null,
                validationErrors = validationErrors,
            )
        }
        return MigrateResult(
            plan = plan,
            changePlan = changePlan,
            dryRun = false,
            applied = true,
            rolledBack = false,
            backupRelativePath = backupRelative,
            validationErrors = emptyList(),
        )
    }
}
