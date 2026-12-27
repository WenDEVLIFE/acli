package wendev.acli.core.domain

/** Supported `acli.yaml` schema versions. */
object ConfigSchema {
    const val VERSION_1 = 1
    const val VERSION_2 = 2
    const val VERSION_3 = 3
    const val VERSION_4 = 4
    const val CURRENT_VERSION = VERSION_4
    val SUPPORTED_VERSIONS: Set<Int> = linkedSetOf(VERSION_1, VERSION_2, VERSION_3, VERSION_4)
}

enum class DatabaseOption(val id: String) {
    NONE("none"),
    ROOM("room"),
    DATASTORE("datastore");

    companion object {
        fun fromId(raw: String): DatabaseOption? = entries.firstOrNull { it.id == raw }
    }
}

enum class NetworkingOption(val id: String) {
    NONE("none"),
    RETROFIT("retrofit"),
    KTOR("ktor");

    companion object {
        fun fromId(raw: String): NetworkingOption? = entries.firstOrNull { it.id == raw }
    }
}

enum class DiOption(val id: String) {
    NONE("none"),
    HILT("hilt"),
    KOIN("koin");

    companion object {
        fun fromId(raw: String): DiOption? = entries.firstOrNull { it.id == raw }
    }
}

enum class StateManagementOption(val id: String) {
    NONE("none"),
    VIEWMODEL("viewmodel"),
    ORBIT("orbit"),
    MOLECULE("molecule"),
    BALLAST("ballast");

    companion object {
        fun fromId(raw: String): StateManagementOption? = entries.firstOrNull { it.id == raw }
    }
}

enum class BackendOption(val id: String) {
    NONE("none"),
    FIREBASE("firebase"),
    SUPABASE("supabase");

    companion object {
        fun fromId(raw: String): BackendOption? = entries.firstOrNull { it.id == raw }
    }
}

data class AcliStructureConfig(
    val database: DatabaseOption = DatabaseOption.NONE,
    val networking: NetworkingOption = NetworkingOption.NONE,
    val di: DiOption = DiOption.NONE,
    val stateManagement: StateManagementOption = StateManagementOption.NONE,
    val backend: BackendOption = BackendOption.NONE,
)

/**
 * Typed representation of `acli.yaml`.
 *
 * Schema version 1 has no `project.namespace` field; schema version 2 requires it; schema version
 * 3 additionally requires the 4-field `structure` block; schema version 4 requires the 5-field
 * `structure` block including `backend`. The loader accepts all four versions so existing files
 * remain readable until explicitly migrated.
 */
data class AcliConfiguration(
    val version: Int,
    val project: AcliProjectConfig,
    val build: AcliBuildConfig?,
    val android: AcliAndroidConfig?,
    val templates: AcliTemplatesConfig,
    val generation: AcliGenerationConfig,
    val structure: AcliStructureConfig? = null,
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
