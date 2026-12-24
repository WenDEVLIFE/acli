package wendev.acli.engines.compatibility

import wendev.acli.core.domain.AcliConfiguration
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.ModuleSnapshot
import wendev.acli.core.domain.ProjectSnapshot
import wendev.acli.core.domain.ValidationFinding

/**
 * Evaluates declared project versions against the versioned compatibility rules catalogue.
 *
 * The engine is read-only: it consumes inspection facts and an optional parsed `acli.yaml`
 * configuration, never executes target project code, and never modifies the project.
 */
class CompatibilityValidator(
    private val ruleSet: CompatibilityRuleSet = CompatibilityRules.V1,
) {

    fun validate(
        snapshot: ProjectSnapshot,
        configuration: AcliConfiguration? = null,
    ): List<ValidationFinding> {
        val findings = mutableListOf<ValidationFinding>()
        val components = collectComponents(snapshot, configuration)
        evaluateMinimumRules(components, findings)
        evaluateSdkOrdering(snapshot, findings)
        return findings.sortedWith(
            compareBy<ValidationFinding> { it.severity.ordinal }
                .thenBy { it.ruleId }
                .thenBy { it.message },
        )
    }

    private fun collectComponents(
        snapshot: ProjectSnapshot,
        configuration: AcliConfiguration?,
    ): Map<CompatibilityComponent, ComponentFact> {
        val components = mutableMapOf<CompatibilityComponent, ComponentFact>(
            CompatibilityComponent.GRADLE to fromStringFact(snapshot.gradleWrapperVersion),
            CompatibilityComponent.AGP to fromStringFact(snapshot.agpVersion),
            CompatibilityComponent.KOTLIN to fromStringFact(snapshot.kotlinPluginVersion),
            CompatibilityComponent.JDK to fromJdk(snapshot),
        )
        configuration?.build?.let { build ->
            applyFallback(components, CompatibilityComponent.GRADLE, build.gradle)
            applyFallback(components, CompatibilityComponent.AGP, build.agp)
            applyFallback(components, CompatibilityComponent.KOTLIN, build.kotlin)
            applyFallback(components, CompatibilityComponent.JDK, build.jdk)
        }
        return components
    }

    private fun fromStringFact(fact: Fact<String>): ComponentFact = when (fact) {
        is Fact.Detected -> parseKnown(fact.value, fact.source.path)
        is Fact.Inferred -> parseKnown(fact.value, fact.source.path)
        is Fact.Unknown -> ComponentFact(raw = null, version = null, file = null, unknownReason = fact.reason)
    }

    private fun parseKnown(raw: String, file: String): ComponentFact {
        val version = ToolVersion.parse(raw)
        return ComponentFact(
            raw = raw,
            version = version,
            file = file,
            unknownReason = if (version == null) {
                "version '$raw' could not be parsed as a numeric dotted version"
            } else {
                null
            },
        )
    }

    private fun fromJdk(snapshot: ProjectSnapshot): ComponentFact {
        val detected = snapshot.modules.mapNotNull { module ->
            (module.jdkVersion as? Fact.Detected)?.let { it.value to it.source.path }
        }
        if (detected.isEmpty()) {
            val reason = snapshot.modules.firstOrNull()?.let { (it.jdkVersion as? Fact.Unknown)?.reason }
                ?: "No Java/JDK target version is declared"
            return ComponentFact(raw = null, version = null, file = null, unknownReason = reason)
        }
        val distinct = detected.map { it.first }.distinct()
        if (distinct.size > 1) {
            return ComponentFact(
                raw = null,
                version = null,
                file = null,
                unknownReason = "Conflicting Java/JDK target declarations across modules: ${distinct.sorted().joinToString()}",
            )
        }
        val value = distinct.single()
        val raw = value.toString()
        val file = detected.first().second
        val version = ToolVersion.parse(raw)
        return ComponentFact(
            raw = raw,
            version = version,
            file = file,
            unknownReason = if (version == null) "JDK version '$raw' could not be parsed" else null,
        )
    }

    private fun applyFallback(
        components: MutableMap<CompatibilityComponent, ComponentFact>,
        component: CompatibilityComponent,
        configuredValue: String?,
    ) {
        if (configuredValue == null) {
            return
        }
        if (components[component]?.version != null) {
            return
        }
        components[component] = parseKnown(configuredValue, "acli.yaml")
    }

    private fun evaluateMinimumRules(
        components: Map<CompatibilityComponent, ComponentFact>,
        findings: MutableList<ValidationFinding>,
    ) {
        val agp = components[CompatibilityComponent.AGP]
        if (agp == null || agp.version == null) {
            val reason = agp?.unknownReason ?: "Android Gradle Plugin version is unknown"
            findings.add(
                ValidationFinding(
                    ruleId = "agp-unknown",
                    severity = FindingSeverity.INFO,
                    message = "Android Gradle Plugin version is unknown ($reason); AGP compatibility rules were not evaluated.",
                    file = agp?.file,
                    value = "agp=${agp?.raw ?: "unknown"}",
                    remediation = "Declare the Android Gradle Plugin version in the plugins block or Version Catalog to enable compatibility checks.",
                ),
            )
            return
        }

        var anyRuleApplied = false
        for (rule in ruleSet.minimumVersionRules) {
            val applies = rule.conditions.all { condition ->
                val version = components[condition.component]?.version
                version != null && condition.range.contains(version)
            }
            if (!applies) {
                continue
            }
            anyRuleApplied = true
            for (requirement in rule.requirements) {
                val target = components[requirement.component]
                if (target == null || target.version == null) {
                    val reason = target?.unknownReason ?: "not detected"
                    val absentAllowed = requirement.absentWhenReasonContains?.let { expected ->
                        reason.contains(expected, ignoreCase = true)
                    } ?: false
                    if (absentAllowed) {
                        continue
                    }
                    findings.add(
                        ValidationFinding(
                            ruleId = "${rule.id}-unknown-${requirement.component.name.lowercase()}",
                            severity = FindingSeverity.INFO,
                            message = "Could not evaluate rule '${rule.id}' (${rule.description}): " +
                                "${requirement.component.label} version is unknown ($reason).",
                            file = target?.file,
                            value = "${requirement.component.name.lowercase()}=unknown",
                            remediation = "Declare the ${requirement.component.label} version or make its source readable to enable this compatibility check.",
                        ),
                    )
                    continue
                }
                if (target.version < requirement.minimum) {
                    val sources = rule.conditions.joinToString("; ") { condition ->
                        val fact = components[condition.component]
                        "${condition.component.label} ${fact?.raw ?: "unknown"} (${fact?.file ?: "unknown source"})"
                    }
                    findings.add(
                        ValidationFinding(
                            ruleId = rule.id,
                            severity = rule.severity,
                            message = "${rule.description}: requires ${requirement.component.label} " +
                                "${requirement.minimum.raw} or newer, but ${requirement.component.label} " +
                                "${target.raw ?: "unknown"} is declared with $sources.",
                            file = target.file ?: components[rule.conditions.first().component]?.file,
                            value = "${requirement.component.name.lowercase()}=${target.raw}, " +
                                "required>=${requirement.minimum.raw}",
                            remediation = rule.remediation,
                        ),
                    )
                }
            }
        }
        if (!anyRuleApplied) {
            val raw = agp.raw ?: "unknown"
            findings.add(
                ValidationFinding(
                    ruleId = "agp-no-rule",
                    severity = FindingSeverity.INFO,
                    message = "No compatibility rule in ${ruleSet.id} applies to Android Gradle Plugin $raw; " +
                        "AGP compatibility checks were not evaluated.",
                    file = agp.file,
                    value = "agp=$raw",
                    remediation = "Review Android Gradle Plugin, Gradle, and JDK compatibility manually, or add a rule to the catalogue.",
                ),
            )
        }
    }

    private fun evaluateSdkOrdering(
        snapshot: ProjectSnapshot,
        findings: MutableList<ValidationFinding>,
    ) {
        val rule = ruleSet.sdkOrderingRule ?: return
        for (module in snapshot.modules) {
            val min = detectedInt(module.androidSdk.minSdk)
            val target = detectedInt(module.androidSdk.targetSdk)
            val compile = detectedInt(module.androidSdk.compileSdk)
            if (min != null && target != null && min > target) {
                findings.add(
                    ValidationFinding(
                        ruleId = rule.id,
                        severity = rule.severity,
                        message = "Module ${module.name} declares minSdk $min greater than targetSdk $target.",
                        file = moduleBuildFile(module),
                        value = "minSdk=$min, targetSdk=$target",
                        remediation = rule.remediation,
                    ),
                )
            }
            if (target != null && compile != null && target > compile) {
                findings.add(
                    ValidationFinding(
                        ruleId = rule.id,
                        severity = rule.severity,
                        message = "Module ${module.name} declares targetSdk $target greater than compileSdk $compile.",
                        file = moduleBuildFile(module),
                        value = "targetSdk=$target, compileSdk=$compile",
                        remediation = rule.remediation,
                    ),
                )
            }
            // When targetSdk is not declared, minSdk > compileSdk would otherwise go unreported.
            if (target == null && min != null && compile != null && min > compile) {
                findings.add(
                    ValidationFinding(
                        ruleId = rule.id,
                        severity = rule.severity,
                        message = "Module ${module.name} declares minSdk $min greater than compileSdk $compile.",
                        file = moduleBuildFile(module),
                        value = "minSdk=$min, compileSdk=$compile",
                        remediation = rule.remediation,
                    ),
                )
            }
        }
    }

    private fun detectedInt(fact: Fact<Int>): Int? = (fact as? Fact.Detected)?.value

    private fun moduleBuildFile(module: ModuleSnapshot): String? =
        (module.buildScript as? Fact.Detected)?.value

    private data class ComponentFact(
        val raw: String?,
        val version: ToolVersion?,
        val file: String?,
        val unknownReason: String?,
    )
}
