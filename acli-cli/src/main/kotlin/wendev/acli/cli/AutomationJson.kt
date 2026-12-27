package wendev.acli.cli

import wendev.acli.core.application.DependencyEditResult
import wendev.acli.core.application.GenerateResult
import wendev.acli.core.application.MigrateResult
import wendev.acli.core.application.RemediationResult
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.RemediationAction
import wendev.acli.core.domain.CatalogLibrary
import wendev.acli.core.domain.CatalogPlugin
import wendev.acli.core.domain.ConfigMigrationStepInfo
import wendev.acli.core.domain.DependencyChangePlan
import wendev.acli.core.domain.DependencyDeclaration
import wendev.acli.core.domain.Diagnostic
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.FactSource
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.GenerationChange
import wendev.acli.core.domain.GenerationChangePlan
import wendev.acli.core.domain.GenerationCreate
import wendev.acli.core.domain.GenerationDelete
import wendev.acli.core.domain.GenerationUpdate
import wendev.acli.core.domain.ModuleDependencyReport
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.ValidationFinding
import java.nio.file.Path

/** Shared JSON encoders for the CLI automation contract (schema version 1). */
internal object AutomationJson {
    const val SCHEMA_VERSION = 1

    fun targetPath(target: Path): String =
        target.toAbsolutePath().normalize().toString().replace('\\', '/')

    fun sourceJson(source: FactSource): JsonValue =
        Json.obj(
            "path" to Json.str(source.path),
            "detail" to Json.nullableStr(source.detail),
        )

    fun stringFact(fact: Fact<String>): JsonValue = factJson(fact) { Json.str(it) }

    fun intFact(fact: Fact<Int>): JsonValue = factJson(fact) { Json.num(it) }

    fun boolFact(fact: Fact<Boolean>): JsonValue = factJson(fact) { Json.bool(it) }

    private fun <T> factJson(fact: Fact<T>, encode: (T) -> JsonValue): JsonValue = when (fact) {
        is Fact.Detected -> Json.obj(
            "state" to Json.str("detected"),
            "value" to encode(fact.value),
            "source" to sourceJson(fact.source),
            "confidence" to Json.str(fact.confidence.name.lowercase()),
        )
        is Fact.Inferred -> Json.obj(
            "state" to Json.str("inferred"),
            "value" to encode(fact.value),
            "source" to sourceJson(fact.source),
            "reason" to Json.str(fact.reason),
        )
        is Fact.Unknown -> Json.obj(
            "state" to Json.str("unknown"),
            "reason" to Json.str(fact.reason),
        )
    }

    fun diagnosticJson(diagnostic: Diagnostic): JsonValue =
        Json.obj(
            "severity" to Json.str(diagnostic.severity.name),
            "code" to Json.str(diagnostic.code),
            "message" to Json.str(diagnostic.message),
            "source" to sourceJson(diagnostic.source),
            "remediation" to Json.nullableStr(diagnostic.remediation),
        )

    fun findingsArray(findings: List<ValidationFinding>): JsonValue =
        Json.arr(findings.map { findingJson(it) })

    fun findingJson(finding: ValidationFinding): JsonValue =
        Json.obj(
            "severity" to Json.str(finding.severity.name),
            "ruleId" to Json.str(finding.ruleId),
            "message" to Json.str(finding.message),
            "file" to Json.nullableStr(finding.file),
            "value" to Json.nullableStr(finding.value),
            "remediation" to Json.nullableStr(finding.remediation),
        )

    fun findingsSummary(findings: List<ValidationFinding>): JsonValue =
        Json.obj(
            "total" to Json.num(findings.size),
            "errors" to Json.num(findings.count { it.severity == FindingSeverity.ERROR }),
            "warnings" to Json.num(findings.count { it.severity == FindingSeverity.WARNING }),
            "info" to Json.num(findings.count { it.severity == FindingSeverity.INFO }),
        )

    fun remediationJson(result: RemediationResult): JsonValue =
        Json.obj(
            "enabled" to Json.bool(true),
            "dryRun" to Json.bool(result.dryRun),
            "catalogueVersion" to Json.str(result.catalogueVersion),
            "applied" to Json.bool(result.applied),
            "rolledBack" to Json.bool(result.rolledBack),
            "failureMessage" to Json.nullableStr(result.failureMessage),
            "actions" to Json.arr(result.actions.map { remediationActionJson(it) }),
            "changes" to Json.arr(result.changes.map { Json.str(it) }),
        )

    private fun remediationActionJson(action: RemediationAction): JsonValue =
        Json.obj(
            "ruleId" to Json.str(action.ruleId),
            "field" to Json.str(action.field),
            "configured" to Json.nullableStr(action.configured),
            "detected" to Json.nullableStr(action.detected),
            "detectedSource" to Json.nullableStr(action.detectedSource),
            "status" to Json.str(action.status.name.lowercase().replace('_', '-')),
            "reason" to Json.nullableStr(action.reason),
        )

    fun catalogJson(
        present: Fact<Boolean>,
        versions: Map<String, String>,
        libraries: List<CatalogLibrary>,
        plugins: List<CatalogPlugin>,
    ): JsonValue =
        Json.obj(
            "present" to boolFact(present),
            "versions" to Json.obj(versions.toSortedMap().map { (key, value) -> key to Json.str(value) }),
            "libraries" to Json.arr(
                libraries.sortedBy { it.alias }.map { library ->
                    Json.obj(
                        "alias" to Json.str(library.alias),
                        "module" to Json.nullableStr(library.module),
                        "version" to Json.nullableStr(library.version),
                    )
                },
            ),
            "plugins" to Json.arr(
                plugins.sortedBy { it.alias }.map { plugin ->
                    Json.obj(
                        "alias" to Json.str(plugin.alias),
                        "id" to Json.nullableStr(plugin.id),
                        "version" to Json.nullableStr(plugin.version),
                    )
                },
            ),
        )

    fun dependencyJson(dependency: DependencyDeclaration): JsonValue =
        Json.obj(
            "configuration" to Json.str(dependency.configuration),
            "declaration" to Json.str(dependency.declaration),
            "coordinate" to stringFact(dependency.coordinate),
        )

    fun inspectModuleJson(module: ModuleSnapshot): JsonValue =
        Json.obj(
            "name" to Json.str(module.name),
            "directory" to Json.str(module.directory),
            "buildScript" to stringFact(module.buildScript),
            "pluginIds" to Json.arr(module.pluginIds.map { Json.str(it) }),
            "pluginVersions" to Json.obj(
                module.pluginVersions.toSortedMap().map { (key, value) -> key to Json.str(value) },
            ),
            "applicationId" to stringFact(module.applicationId),
            "namespace" to stringFact(module.namespace),
            "languages" to Json.obj(
                "kotlin" to boolFact(module.languages.kotlin),
                "java" to boolFact(module.languages.java),
            ),
            "ui" to Json.obj(
                "compose" to boolFact(module.ui.compose),
                "xmlLayoutCount" to intFact(module.ui.xmlLayoutCount),
            ),
            "androidSdk" to Json.obj(
                "compileSdk" to intFact(module.androidSdk.compileSdk),
                "minSdk" to intFact(module.androidSdk.minSdk),
                "targetSdk" to intFact(module.androidSdk.targetSdk),
            ),
            "manifest" to stringFact(module.manifest),
            "jdkVersion" to intFact(module.jdkVersion),
            "dependencies" to Json.arr(module.dependencies.map { dependencyJson(it) }),
        )

    fun dependencyModuleJson(module: ModuleDependencyReport): JsonValue =
        Json.obj(
            "name" to Json.str(module.moduleName),
            "directory" to Json.str(module.directory),
            "buildScript" to stringFact(module.buildScript),
            "dependencies" to Json.arr(module.dependencies.map { dependencyJson(it) }),
        )

    fun buildValidationJson(result: BuildValidationResult?): JsonValue {
        if (result == null) {
            return Json.nullValue
        }
        return Json.obj(
            "status" to Json.str(result.status.name),
            "command" to Json.arr(result.command.map { Json.str(it) }),
            "exitCode" to Json.nullableNum(result.exitCode),
            "reason" to Json.nullableStr(result.reason),
        )
    }

    fun dependencyChangesJson(plan: DependencyChangePlan): JsonValue =
        Json.arr(
            plan.edits.map { edit ->
                Json.obj(
                    "path" to Json.str(edit.relativePath),
                    "description" to Json.str(edit.description),
                )
            },
        )

    fun generationChangesJson(plan: GenerationChangePlan): JsonValue =
        Json.arr(plan.changes.map { changeJson(it) })

    private fun changeJson(change: GenerationChange): JsonValue {
        val action = when (change) {
            is GenerationCreate -> "create"
            is GenerationUpdate -> "update"
            is GenerationDelete -> "delete"
        }
        return Json.obj(
            "action" to Json.str(action),
            "path" to Json.str(change.relativePath),
            "description" to Json.str(change.description),
        )
    }

    fun dependencyEditResultJson(command: String, result: DependencyEditResult): JsonValue {
        val resultLabel = resultLabel(result.dryRun, result.rolledBack)
        return Json.obj(
            "schemaVersion" to Json.num(SCHEMA_VERSION),
            "command" to Json.str(command),
            "result" to Json.str(resultLabel),
            "dryRun" to Json.bool(result.dryRun),
            "applied" to Json.bool(result.applied),
            "rolledBack" to Json.bool(result.rolledBack),
            "changes" to dependencyChangesJson(result.plan),
            "buildValidation" to buildValidationJson(result.buildValidation),
        )
    }

    fun generateResultJson(command: String, result: GenerateResult): JsonValue {
        val resultLabel = resultLabel(result.dryRun, result.rolledBack)
        return Json.obj(
            "schemaVersion" to Json.num(SCHEMA_VERSION),
            "command" to Json.str(command),
            "result" to Json.str(resultLabel),
            "dryRun" to Json.bool(result.dryRun),
            "applied" to Json.bool(result.applied),
            "rolledBack" to Json.bool(result.rolledBack),
            "changes" to generationChangesJson(result.plan),
            "buildValidation" to buildValidationJson(result.buildValidation),
        )
    }

    fun migrateStepJson(step: ConfigMigrationStepInfo): JsonValue =
        Json.obj(
            "id" to Json.str(step.id),
            "fromVersion" to Json.num(step.fromVersion),
            "toVersion" to Json.num(step.toVersion),
            "title" to Json.str(step.title),
            "description" to Json.str(step.description),
        )

    fun migrateListJson(latestVersion: Int, steps: List<ConfigMigrationStepInfo>): JsonValue =
        Json.obj(
            "schemaVersion" to Json.num(SCHEMA_VERSION),
            "command" to Json.str("migrate"),
            "action" to Json.str("list"),
            "latestVersion" to Json.num(latestVersion),
            "steps" to Json.arr(steps.map { migrateStepJson(it) }),
        )

    fun migrateResultJson(result: MigrateResult): JsonValue {
        val resultLabel = when {
            result.alreadyCurrent -> "already-current"
            result.dryRun -> "dry-run"
            result.rolledBack -> "rolled-back"
            else -> "applied"
        }
        return Json.obj(
            "schemaVersion" to Json.num(SCHEMA_VERSION),
            "command" to Json.str("migrate"),
            "result" to Json.str(resultLabel),
            "alreadyCurrent" to Json.bool(result.alreadyCurrent),
            "dryRun" to Json.bool(result.dryRun),
            "applied" to Json.bool(result.applied),
            "rolledBack" to Json.bool(result.rolledBack),
            "currentVersion" to Json.num(result.plan.currentVersion),
            "targetVersion" to Json.num(result.plan.targetVersion),
            "steps" to Json.arr(result.plan.steps.map { migrateStepJson(it) }),
            "changes" to generationChangesJson(result.changePlan),
            "backup" to Json.nullableStr(result.backupRelativePath),
            "validationErrors" to Json.arr(result.validationErrors.map { Json.str(it) }),
        )
    }

    private fun resultLabel(dryRun: Boolean, rolledBack: Boolean): String = when {
        dryRun -> "dry-run"
        rolledBack -> "rolled-back"
        else -> "applied"
    }
}
