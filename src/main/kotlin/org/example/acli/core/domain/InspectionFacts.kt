package org.example.acli.core.domain

/** How strongly a reported fact is supported by the inspected project files. */
enum class Confidence { HIGH, MEDIUM, LOW }

/** Where a fact was found, relative to the inspected project root. */
data class FactSource(val path: String, val detail: String? = null)

/**
 * A fact discovered by read-only project inspection.
 *
 * Values are never guessed silently: each fact is either explicitly detected, inferred with a
 * stated reason, or unknown with the reason it could not be determined.
 */
sealed interface Fact<out T> {
    data class Detected<T>(
        val value: T,
        val source: FactSource,
        val confidence: Confidence = Confidence.HIGH,
    ) : Fact<T>

    data class Inferred<T>(
        val value: T,
        val source: FactSource,
        val reason: String,
    ) : Fact<T>

    data class Unknown(val reason: String) : Fact<Nothing>
}

data class CatalogSnapshot(
    val present: Fact<Boolean>,
    val versions: Map<String, String>,
    val libraries: List<CatalogLibrary>,
    val plugins: List<CatalogPlugin>,
)

data class CatalogLibrary(val alias: String, val module: String?, val version: String?)

data class CatalogPlugin(val alias: String, val id: String?, val version: String?)

data class DependencyDeclaration(
    val configuration: String,
    val declaration: String,
    val coordinate: Fact<String>,
)

enum class DiagnosticSeverity { ERROR, WARNING, INFO }

data class Diagnostic(
    val severity: DiagnosticSeverity,
    val code: String,
    val message: String,
    val source: FactSource,
    val remediation: String? = null,
)

data class ModuleSnapshot(
    val name: String,
    val directory: String,
    val buildScript: Fact<String>,
    val pluginIds: List<String>,
    val pluginVersions: Map<String, String> = emptyMap(),
    val applicationId: Fact<String>,
    val namespace: Fact<String>,
    val languages: LanguageFacts,
    val ui: UiFacts,
    val androidSdk: AndroidSdkFacts,
    val manifest: Fact<String>,
    val jdkVersion: Fact<Int>,
    val dependencies: List<DependencyDeclaration>,
)

data class LanguageFacts(val kotlin: Fact<Boolean>, val java: Fact<Boolean>)

data class UiFacts(val compose: Fact<Boolean>, val xmlLayoutCount: Fact<Int>)

data class AndroidSdkFacts(
    val compileSdk: Fact<Int>,
    val minSdk: Fact<Int>,
    val targetSdk: Fact<Int>,
)

data class ProjectSnapshot(
    val projectName: Fact<String>,
    val androidProject: Fact<Boolean>,
    val modules: List<ModuleSnapshot>,
    val gradleWrapperVersion: Fact<String>,
    val agpVersion: Fact<String>,
    val kotlinPluginVersion: Fact<String>,
    val versionCatalog: CatalogSnapshot,
    val diagnostics: List<Diagnostic>,
)
