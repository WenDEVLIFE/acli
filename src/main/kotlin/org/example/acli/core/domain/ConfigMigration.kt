package org.example.acli.core.domain

/** Descriptor for one versioned `acli.yaml` migration step. */
data class ConfigMigrationStepInfo(
    val id: String,
    val fromVersion: Int,
    val toVersion: Int,
    val title: String,
    val description: String,
)

/** Planned migration from a file's declared schema version to the latest supported version. */
data class ConfigMigrationPlan(
    val currentVersion: Int,
    val targetVersion: Int,
    val steps: List<ConfigMigrationStepInfo>,
    val originalContent: String,
    val migratedContent: String,
) {
    val required: Boolean get() = steps.isNotEmpty()

    /** Deterministic backup path relative to the project root, or null when no migration is needed. */
    val backupRelativePath: String?
        get() = if (required) "$CONFIG_FILE_NAME.v$currentVersion.bak" else null

    companion object {
        const val CONFIG_FILE_NAME = "acli.yaml"
    }
}

class UnsupportedSchemaVersionException(message: String) : RuntimeException(message)

class InvalidMigrationSourceException(message: String) : RuntimeException(message)

class MigrationValidationException(message: String) : RuntimeException(message)

class MigrationConflictException(message: String) : RuntimeException(message)
