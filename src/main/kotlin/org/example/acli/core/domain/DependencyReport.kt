package org.example.acli.core.domain

data class DependencyCatalogReport(
    val present: Fact<Boolean>,
    val versions: Map<String, String>,
    val libraries: List<CatalogLibrary>,
    val plugins: List<CatalogPlugin>,
)

data class ModuleDependencyReport(
    val moduleName: String,
    val directory: String,
    val buildScript: Fact<String>,
    val dependencies: List<DependencyDeclaration>,
)

data class DependencyReport(
    val modules: List<ModuleDependencyReport>,
    val catalog: DependencyCatalogReport,
    val findings: List<ValidationFinding>,
)
