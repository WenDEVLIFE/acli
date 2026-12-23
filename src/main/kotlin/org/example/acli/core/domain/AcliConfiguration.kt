package org.example.acli.core.domain

/** Typed representation of `acli.yaml` schema version 1. */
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
