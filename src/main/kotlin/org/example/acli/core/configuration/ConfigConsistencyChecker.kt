package org.example.acli.core.configuration

import org.example.acli.core.domain.AcliConfiguration
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.core.domain.UiToolkit

data class ConfigMismatch(
    val field: String,
    val configured: String,
    val detected: String,
    val detectedSource: String? = null,
)

/** Compares `acli.yaml` values with detected project facts without modifying either side. */
class ConfigConsistencyChecker {

    fun compare(config: AcliConfiguration, snapshot: ProjectSnapshot): List<ConfigMismatch> {
        val mismatches = mutableListOf<ConfigMismatch>()

        compareFact("project.name", config.project.name, snapshot.projectName, mismatches)

        val primaryModule = snapshot.modules.firstOrNull { it.applicationId is Fact.Detected }
            ?: snapshot.modules.firstOrNull { it.namespace is Fact.Detected }
            ?: snapshot.modules.firstOrNull()
        if (primaryModule != null) {
            if (config.project.namespace != null) {
                compareFact("project.namespace", config.project.namespace, primaryModule.namespace, mismatches)
            } else {
                // Schema version 1 files have no explicit namespace; package was the namespace proxy.
                compareFact("project.package", config.project.packageName, primaryModule.namespace, mismatches)
            }
            compareFact("project.applicationId", config.project.applicationId, primaryModule.applicationId, mismatches)
            compareFact("android.compileSdk", config.android?.compileSdk, primaryModule.androidSdk.compileSdk, mismatches)
            compareFact("android.minSdk", config.android?.minSdk, primaryModule.androidSdk.minSdk, mismatches)
            compareFact("android.targetSdk", config.android?.targetSdk, primaryModule.androidSdk.targetSdk, mismatches)
        }

        val detectedLanguage = detectLanguage(snapshot)
        if (detectedLanguage != null && detectedLanguage != config.project.language) {
            mismatches.add(
                ConfigMismatch(
                    field = "project.language",
                    configured = config.project.language.label(),
                    detected = detectedLanguage.label(),
                ),
            )
        }
        val detectedUi = detectUi(snapshot)
        if (detectedUi != null && detectedUi != config.project.ui) {
            mismatches.add(
                ConfigMismatch(
                    field = "project.ui",
                    configured = config.project.ui.label(),
                    detected = detectedUi.label(),
                ),
            )
        }

        config.build?.let { build ->
            compareFact("build.gradle", build.gradle, snapshot.gradleWrapperVersion, mismatches)
            compareFact("build.agp", build.agp, snapshot.agpVersion, mismatches)
            compareFact("build.kotlin", build.kotlin, snapshot.kotlinPluginVersion, mismatches)
        }

        return mismatches
    }

    private fun <T> compareFact(
        field: String,
        configured: T?,
        fact: Fact<T>,
        mismatches: MutableList<ConfigMismatch>,
    ) {
        if (configured == null) {
            return
        }
        val detected = fact as? Fact.Detected ?: return
        if (detected.value != configured) {
            mismatches.add(
                ConfigMismatch(
                    field = field,
                    configured = configured.toString(),
                    detected = detected.value.toString(),
                    detectedSource = detected.source.path,
                ),
            )
        }
    }

    private fun detectLanguage(snapshot: ProjectSnapshot): ProjectLanguage? {
        if (snapshot.modules.any { it.languages.kotlin is Fact.Detected && it.languages.kotlin.value }) {
            return ProjectLanguage.KOTLIN
        }
        if (snapshot.modules.any { it.languages.java is Fact.Detected && it.languages.java.value }) {
            return ProjectLanguage.JAVA
        }
        return null
    }

    private fun detectUi(snapshot: ProjectSnapshot): UiToolkit? {
        if (snapshot.modules.any { it.ui.compose is Fact.Detected && it.ui.compose.value }) {
            return UiToolkit.COMPOSE
        }
        val xmlLayouts = snapshot.modules.sumOf { module ->
            ((module.ui.xmlLayoutCount as? Fact.Detected)?.value ?: 0)
        }
        return if (xmlLayouts > 0) UiToolkit.XML else null
    }

    private fun ProjectLanguage.label(): String = name.lowercase()

    private fun UiToolkit.label(): String = name.lowercase()
}
