package org.example.acli.core.domain

/** Supported `acli.yaml` schema versions. */
object ConfigSchema {
    const val VERSION_1 = 1
    const val VERSION_2 = 2
    const val CURRENT_VERSION = VERSION_2
    val SUPPORTED_VERSIONS: Set<Int> = linkedSetOf(VERSION_1, VERSION_2)
}

/**
 * Typed representation of `acli.yaml`.
 *
 * Schema version 1 has no `project.namespace` field; schema version 2 requires it. The loader
 * accepts both versions so existing files remain readable until explicitly migrated.
 */
data class AcliConfiguration(
    val version: Int,
    val project: AcliProjectConfig,
    val build: AcliBuildConfig?,
    val android: AcliAndroidConfig?,
    val templates: AcliTemplatesConfig,
    val generation: AcliGenerationConfig,
)

data class AcliProjectConfig(
    val name: String,
    val packageName: String,
    val applicationId: String,
    val language: ProjectLanguage,
    val ui: UiToolkit,
    val namespace: String? = null,
)

data class AcliBuildConfig(
    val gradle: String? = null,
    val agp: String? = null,
    val kotlin: String? = null,
    val jdk: String? = null,
)

data class AcliAndroidConfig(
    val compileSdk: Int? = null,
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
)

data class AcliTemplatesConfig(val set: String = "default")

data class AcliGenerationConfig(val tests: Boolean = true)
