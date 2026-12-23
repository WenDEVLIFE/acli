package org.example.acli.engines.dependency

import org.example.acli.core.domain.CatalogLibrary
import org.example.acli.core.domain.CatalogPlugin
import org.example.acli.core.domain.DependencyCatalogReport
import org.example.acli.core.domain.DependencyDeclaration
import org.example.acli.core.domain.DependencyReport
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ModuleDependencyReport
import org.example.acli.core.domain.ModuleSnapshot
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.core.domain.ValidationFinding

/** Builds a read-only dependency report and findings from inspected project facts. */
class DependencyReportBuilder {

    fun build(snapshot: ProjectSnapshot): DependencyReport {
        val findings = mutableListOf<ValidationFinding>()
        val catalog = DependencyCatalogReport(
            present = snapshot.versionCatalog.present,
            versions = snapshot.versionCatalog.versions,
            libraries = snapshot.versionCatalog.libraries,
            plugins = snapshot.versionCatalog.plugins,
        )
        addCatalogFindings(snapshot.versionCatalog.libraries, snapshot.versionCatalog.plugins, findings)

        val modules = snapshot.modules.map { module ->
            addModuleFindings(module, findings)
            ModuleDependencyReport(
                moduleName = module.name,
                directory = module.directory,
                buildScript = module.buildScript,
                dependencies = module.dependencies,
            )
        }
        addCrossModuleDependencyVersionFindings(snapshot.modules, findings)

        return DependencyReport(
            modules = modules,
            catalog = catalog,
            findings = findings.sortedWith(
                compareBy<ValidationFinding> { it.severity.ordinal }
                    .thenBy { it.ruleId }
                    .thenBy { it.file ?: "" }
                    .thenBy { it.message },
            ),
        )
    }

    private fun addCatalogFindings(
        libraries: List<CatalogLibrary>,
        plugins: List<CatalogPlugin>,
        findings: MutableList<ValidationFinding>,
    ) {
        addDuplicateAliasFindings(libraries.map { it.alias }, "library", findings)
        addDuplicateAliasFindings(plugins.map { it.alias }, "plugin", findings)

        libraries.filter { it.module.isNullOrBlank() }.forEach { library ->
            findings.add(
                ValidationFinding(
                    ruleId = "invalid-catalog-entry",
                    severity = FindingSeverity.WARNING,
                    message = "Version Catalog library '${library.alias}' has no module coordinate.",
                    file = CATALOG_FILE,
                    value = library.alias,
                    remediation = "Declare a module (group:artifact) for every [libraries] entry.",
                ),
            )
        }
        plugins.filter { it.id.isNullOrBlank() }.forEach { plugin ->
            findings.add(
                ValidationFinding(
                    ruleId = "invalid-catalog-entry",
                    severity = FindingSeverity.WARNING,
                    message = "Version Catalog plugin '${plugin.alias}' has no plugin id.",
                    file = CATALOG_FILE,
                    value = plugin.alias,
                    remediation = "Declare an id for every [plugins] entry.",
                ),
            )
        }
    }

    private fun addDuplicateAliasFindings(
        aliases: List<String>,
        kind: String,
        findings: MutableList<ValidationFinding>,
    ) {
        aliases.groupingBy { it }.eachCount().filter { it.value > 1 }.forEach { (alias, count) ->
            findings.add(
                ValidationFinding(
                    ruleId = "duplicate-catalog-entry",
                    severity = FindingSeverity.WARNING,
                    message = "Version Catalog declares $kind alias '$alias' $count times.",
                    file = CATALOG_FILE,
                    value = alias,
                    remediation = "Keep a single declaration per Version Catalog alias.",
                ),
            )
        }
    }

    private fun addModuleFindings(
        module: ModuleSnapshot,
        findings: MutableList<ValidationFinding>,
    ) {
        val buildFile = (module.buildScript as? Fact.Detected)?.value
        val seenDeclarations = mutableMapOf<Pair<String, String>, DependencyDeclaration>()

        for (dependency in module.dependencies) {
            val coordinate = dependency.coordinate
            val identity = (coordinate as? Fact.Detected)?.value ?: dependency.declaration
            val duplicateKey = dependency.configuration to identity
            if (seenDeclarations.containsKey(duplicateKey)) {
                findings.add(
                    ValidationFinding(
                        ruleId = "duplicate-dependency",
                        severity = FindingSeverity.WARNING,
                        message = "Module ${module.name} declares ${dependency.configuration} " +
                            "'$identity' more than once.",
                        file = buildFile,
                        value = "${dependency.configuration}(${dependency.declaration})",
                        remediation = "Remove or merge the duplicate dependency declaration.",
                    ),
                )
            } else {
                seenDeclarations[duplicateKey] = dependency
            }

            if (coordinate is Fact.Unknown) {
                addUnresolvedDependencyFinding(module, dependency, coordinate.reason, buildFile, findings)
            }
        }

        addConflictingVersionFindings(module, buildFile, findings)
    }

    private fun addUnresolvedDependencyFinding(
        module: ModuleSnapshot,
        dependency: DependencyDeclaration,
        reason: String,
        buildFile: String?,
        findings: MutableList<ValidationFinding>,
    ) {
        val value = "${dependency.configuration}(${dependency.declaration})"
        when {
            reason.startsWith("Version Catalog alias not found:") -> findings.add(
                ValidationFinding(
                    ruleId = "missing-catalog-alias",
                    severity = FindingSeverity.WARNING,
                    message = "Module ${module.name} (${dependency.configuration}) references a Version Catalog " +
                        "alias that was not found: ${dependency.declaration}.",
                    file = buildFile,
                    value = value,
                    remediation = "Add the missing alias to gradle/libs.versions.toml or fix the dependency declaration.",
                ),
            )
            reason.startsWith("Version Catalog is not present for alias:") -> findings.add(
                ValidationFinding(
                    ruleId = "missing-version-catalog",
                    severity = FindingSeverity.WARNING,
                    message = "Module ${module.name} (${dependency.configuration}) uses Version Catalog alias " +
                        "'${dependency.declaration}' but $CATALOG_FILE is not present.",
                    file = buildFile,
                    value = value,
                    remediation = "Add gradle/libs.versions.toml or use a literal dependency coordinate.",
                ),
            )
            else -> findings.add(
                ValidationFinding(
                    ruleId = "unresolved-dependency",
                    severity = FindingSeverity.INFO,
                    message = "Module ${module.name} (${dependency.configuration}) dependency could not be " +
                        "resolved statically: $reason.",
                    file = buildFile,
                    value = value,
                    remediation = "Declare a literal coordinate or a Version Catalog entry for static resolution.",
                ),
            )
        }
    }

    private fun addConflictingVersionFindings(
        module: ModuleSnapshot,
        buildFile: String?,
        findings: MutableList<ValidationFinding>,
    ) {
        val versionsByArtifact = linkedMapOf<String, MutableMap<String, String>>()
        for (dependency in module.dependencies) {
            val coordinate = (dependency.coordinate as? Fact.Detected)?.value ?: continue
            val parts = coordinate.split(':')
            if (parts.size < 3) {
                continue
            }
            val artifact = "${parts[0]}:${parts[1]}"
            val version = parts[2].trim()
            if (version.isEmpty()) {
                continue
            }
            versionsByArtifact.getOrPut(artifact) { linkedMapOf() }[version] = dependency.declaration
        }
        versionsByArtifact.filter { it.value.keys.size > 1 }.forEach { (artifact, versions) ->
            val sorted = versions.keys.sorted()
            findings.add(
                ValidationFinding(
                    ruleId = "conflicting-dependency-version",
                    severity = FindingSeverity.WARNING,
                    message = "Module ${module.name} declares multiple versions for $artifact: " +
                        sorted.joinToString(),
                    file = buildFile,
                    value = "$artifact=${sorted.joinToString(",")}",
                    remediation = "Align the dependency version declarations for $artifact.",
                ),
            )
        }
    }

    private fun addCrossModuleDependencyVersionFindings(
        modules: List<ModuleSnapshot>,
        findings: MutableList<ValidationFinding>,
    ) {
        if (modules.size < 2) {
            return
        }
        val usagesByArtifact = linkedMapOf<String, MutableList<ModuleUsage>>()
        for (module in modules) {
            val buildFile = (module.buildScript as? Fact.Detected)?.value
            for (dependency in module.dependencies) {
                val coordinate = (dependency.coordinate as? Fact.Detected)?.value ?: continue
                if (coordinate.startsWith("project(")) {
                    continue
                }
                val parts = coordinate.split(':')
                if (parts.size < 3) {
                    continue
                }
                val version = parts[2].trim()
                if (version.isEmpty()) {
                    continue
                }
                val artifact = "${parts[0]}:${parts[1]}"
                usagesByArtifact.getOrPut(artifact) { mutableListOf() }
                    .add(ModuleUsage(module.name, buildFile, version))
            }
        }
        usagesByArtifact.forEach { (artifact, usages) ->
            val distinctVersions = usages.map { it.version }.distinct().sorted()
            if (distinctVersions.size <= 1) {
                return@forEach
            }
            val summary = usages
                .groupBy { it.version }
                .toSortedMap()
                .entries
                .joinToString(", ") { (version, entries) ->
                    "${entries.map { it.moduleName }.distinct().sorted().joinToString("+")}=$version"
                }
            val modulesSummary = usages.map { it.moduleName }.distinct().sorted().joinToString(", ")
            findings.add(
                ValidationFinding(
                    ruleId = "conflicting-module-dependency-version",
                    severity = FindingSeverity.WARNING,
                    message = "Modules declare multiple versions for $artifact: $summary.",
                    file = usages.first().buildFile,
                    value = "$artifact=${distinctVersions.joinToString(",")}, modules=$modulesSummary",
                    remediation = "Align $artifact versions across modules (for example through the Version Catalog).",
                ),
            )
        }
    }

    private data class ModuleUsage(
        val moduleName: String,
        val buildFile: String?,
        val version: String,
    )

    private companion object {
        const val CATALOG_FILE = "gradle/libs.versions.toml"
    }
}
