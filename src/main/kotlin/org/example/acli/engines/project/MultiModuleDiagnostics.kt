package org.example.acli.engines.project

import org.example.acli.core.domain.Diagnostic
import org.example.acli.core.domain.DiagnosticSeverity
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.FactSource
import org.example.acli.core.domain.ModuleSnapshot

/**
 * Read-only cross-module consistency analysis for multi-module projects.
 *
 * Only literal/detected facts are compared: unknown facts from partial or unreadable modules are
 * ignored so incomplete fixtures do not create false mismatches. Single-module projects produce no
 * cross-module findings.
 */
class MultiModuleDiagnostics {

    fun analyze(modules: List<ModuleSnapshot>): List<Diagnostic> {
        if (modules.size < 2) {
            return emptyList()
        }
        val diagnostics = mutableListOf<Diagnostic>()
        addMissingModuleNamespaceDiagnostics(modules, diagnostics)
        addDuplicateNamespaceDiagnostics(modules, diagnostics)
        addSdkConsistencyDiagnostics(modules, diagnostics)
        addJdkConsistencyDiagnostics(modules, diagnostics)
        addPluginVersionConsistencyDiagnostics(modules, diagnostics)
        return diagnostics.sortedWith(
            compareBy<Diagnostic> { it.severity.ordinal }
                .thenBy { it.code }
                .thenBy { it.source.path }
                .thenBy { it.message },
        )
    }

    private fun addMissingModuleNamespaceDiagnostics(
        modules: List<ModuleSnapshot>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        modules.forEach { module ->
            val androidPlugins = module.pluginIds.filter { it in ANDROID_PLUGIN_IDS }
            if (androidPlugins.isEmpty()) {
                return@forEach
            }
            val namespace = module.namespace
            if (namespace !is Fact.Unknown) {
                return@forEach
            }
            val reason = namespace.reason
            if (reason.startsWith("Conflicting")) {
                // Already reported as conflicting-module-configuration by inspection.
                return@forEach
            }
            if (reason.contains("No build script", ignoreCase = true) ||
                reason.contains("Module directory", ignoreCase = true)
            ) {
                return@forEach
            }
            diagnostics.add(
                Diagnostic(
                    severity = DiagnosticSeverity.WARNING,
                    code = "missing-module-namespace",
                    message = "Module ${module.name} declares Android plugin(s) " +
                        "(${androidPlugins.joinToString()}) without a literal namespace.",
                    source = FactSource(moduleBuildFile(module), reason),
                    remediation = "Declare a unique namespace for ${module.name} in its android block.",
                ),
            )
        }
    }

    private fun addDuplicateNamespaceDiagnostics(
        modules: List<ModuleSnapshot>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        modules
            .mapNotNull { module -> detected(module.namespace)?.let { it to module } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size > 1 }
            .forEach { (namespace, group) ->
                val sorted = group.sortedBy { it.name }
                val evidence = sorted.joinToString(", ") { "${it.name}=${moduleBuildFile(it)}" }
                diagnostics.add(
                    Diagnostic(
                        severity = DiagnosticSeverity.ERROR,
                        code = "duplicate-module-namespace",
                        message = "Modules ${sorted.map { it.name }.joinToString()} declare the same Android " +
                            "namespace '$namespace'.",
                        source = FactSource(moduleBuildFile(sorted.first()), "namespace=$namespace ($evidence)"),
                        remediation = "Assign a unique Android namespace to each module.",
                    ),
                )
            }
    }

    private fun addSdkConsistencyDiagnostics(
        modules: List<ModuleSnapshot>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        addLevelConsistency(
            modules = modules,
            field = "compileSdk",
            code = "cross-module-compile-sdk-mismatch",
            severity = DiagnosticSeverity.WARNING,
            remediation = "Align compileSdk across Android modules or confirm the difference is intentional.",
            selector = { it.androidSdk.compileSdk },
            diagnostics = diagnostics,
        )
        addLevelConsistency(
            modules = modules,
            field = "targetSdk",
            code = "cross-module-target-sdk-mismatch",
            severity = DiagnosticSeverity.WARNING,
            remediation = "Align targetSdk across Android modules or confirm the difference is intentional.",
            selector = { it.androidSdk.targetSdk },
            diagnostics = diagnostics,
        )
        addLevelConsistency(
            modules = modules,
            field = "minSdk",
            code = "cross-module-min-sdk-difference",
            severity = DiagnosticSeverity.INFO,
            remediation = "Confirm differing minSdk values are intentional (libraries may support lower API levels).",
            selector = { it.androidSdk.minSdk },
            diagnostics = diagnostics,
        )
    }

    private fun addJdkConsistencyDiagnostics(
        modules: List<ModuleSnapshot>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        addLevelConsistency(
            modules = modules,
            field = "JDK target",
            code = "cross-module-jdk-version-mismatch",
            severity = DiagnosticSeverity.WARNING,
            remediation = "Align Java/JDK target versions across modules or confirm the difference is intentional.",
            selector = { it.jdkVersion },
            diagnostics = diagnostics,
        )
    }

    private fun <T> addLevelConsistency(
        modules: List<ModuleSnapshot>,
        field: String,
        code: String,
        severity: DiagnosticSeverity,
        remediation: String,
        selector: (ModuleSnapshot) -> Fact<T>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        val entries = modules
            .mapNotNull { module -> detected(selector(module))?.let { module to it } }
            .sortedBy { it.first.name }
        if (entries.map { it.second }.distinct().size <= 1) {
            return
        }
        val details = entries.joinToString(", ") { "${it.first.name}=${it.second}" }
        diagnostics.add(
            Diagnostic(
                severity = severity,
                code = code,
                message = "Modules declare different $field values: $details.",
                source = FactSource(moduleBuildFile(entries.first().first), "$field=$details"),
                remediation = remediation,
            ),
        )
    }

    private fun addPluginVersionConsistencyDiagnostics(
        modules: List<ModuleSnapshot>,
        diagnostics: MutableList<Diagnostic>,
    ) {
        val usagesByPlugin = linkedMapOf<String, MutableList<PluginUsage>>()
        modules.forEach { module ->
            val buildFile = moduleBuildFile(module)
            module.pluginVersions.forEach { (pluginId, version) ->
                if (pluginId in GLOBALLY_REPORTED_PLUGIN_IDS) {
                    return@forEach
                }
                usagesByPlugin.getOrPut(pluginId) { mutableListOf() }
                    .add(PluginUsage(version = version, moduleName = module.name, buildFile = buildFile))
            }
        }
        usagesByPlugin.forEach { (pluginId, usages) ->
            if (usages.map { it.version }.distinct().size <= 1) {
                return@forEach
            }
            val sorted = usages.sortedWith(compareBy({ it.moduleName }, { it.version }))
            val details = sorted.joinToString(", ") { "${it.moduleName}=${it.version}" }
            diagnostics.add(
                Diagnostic(
                    severity = DiagnosticSeverity.ERROR,
                    code = "cross-module-plugin-version-mismatch",
                    message = "Modules declare different versions of plugin '$pluginId': $details.",
                    source = FactSource(sorted.first().buildFile, "plugin=$pluginId ($details)"),
                    remediation = "Align the '$pluginId' plugin version across modules (root plugins block or Version Catalog).",
                ),
            )
        }
    }

    private fun moduleBuildFile(module: ModuleSnapshot): String =
        (module.buildScript as? Fact.Detected)?.value
            ?: module.directory.takeIf { it.isNotEmpty() && it != "." }?.let { "$it/build.gradle.kts" }
            ?: "build.gradle.kts"

    private fun <T> detected(fact: Fact<T>): T? = (fact as? Fact.Detected)?.value

    private data class PluginUsage(
        val version: String,
        val moduleName: String,
        val buildFile: String,
    )

    private companion object {
        val ANDROID_PLUGIN_IDS = setOf(
            "com.android.application",
            "com.android.library",
            "com.android.dynamic-feature",
            "com.android.test",
        )

        val KOTLIN_PLATFORM_PLUGIN_IDS = setOf(
            "org.jetbrains.kotlin.jvm",
            "org.jetbrains.kotlin.android",
            "org.jetbrains.kotlin.multiplatform",
            "org.jetbrains.kotlin.js",
            "org.jetbrains.kotlin.native",
            "org.jetbrains.kotlin.wasm",
        )

        /** AGP/Kotlin versions are already checked globally by ProjectInspector. */
        val GLOBALLY_REPORTED_PLUGIN_IDS = ANDROID_PLUGIN_IDS + KOTLIN_PLATFORM_PLUGIN_IDS
    }
}
