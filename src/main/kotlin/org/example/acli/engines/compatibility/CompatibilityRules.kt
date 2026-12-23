package org.example.acli.engines.compatibility

import org.example.acli.core.domain.FindingSeverity

/** Numeric dotted version used by the compatibility rule engine. */
data class ToolVersion(val parts: List<Int>, val raw: String) : Comparable<ToolVersion> {

    override fun compareTo(other: ToolVersion): Int {
        val size = maxOf(parts.size, other.parts.size)
        for (index in 0 until size) {
            val left = parts.getOrElse(index) { 0 }
            val right = other.parts.getOrElse(index) { 0 }
            if (left != right) {
                return left.compareTo(right)
            }
        }
        return 0
    }

    companion object {
        private val PATTERN = Regex("""^\d+(\.\d+)*$""")

        fun parse(raw: String): ToolVersion? {
            val trimmed = raw.trim()
            if (!PATTERN.matches(trimmed)) {
                return null
            }
            val parts = trimmed.split('.').map { it.toIntOrNull() ?: return null }
            return ToolVersion(parts, trimmed)
        }
    }
}

enum class CompatibilityComponent(val label: String) {
    GRADLE("Gradle"),
    AGP("Android Gradle Plugin"),
    KOTLIN("Kotlin"),
    JDK("JDK"),
}

data class VersionRange(
    val minInclusive: ToolVersion? = null,
    val maxExclusive: ToolVersion? = null,
) {
    fun contains(version: ToolVersion): Boolean =
        (minInclusive == null || version >= minInclusive) &&
            (maxExclusive == null || version < maxExclusive)
}

data class VersionCondition(
    val component: CompatibilityComponent,
    val range: VersionRange,
)

data class VersionRequirement(
    val component: CompatibilityComponent,
    val minimum: ToolVersion,
    /**
     * When the component is unknown for this reason substring, skip the rule instead of reporting
     * an informational unknown finding (for example Kotlin is absent from a Java-only project).
     */
    val absentWhenReasonContains: String? = null,
)

/**
 * Declarative minimum-version rule: when all [conditions] hold for detected versions, each
 * [requirements] component must be at least the given minimum version.
 */
data class MinimumVersionRule(
    val id: String,
    val description: String,
    val severity: FindingSeverity,
    val conditions: List<VersionCondition>,
    val requirements: List<VersionRequirement>,
    val remediation: String,
)

data class SdkOrderingRule(
    val id: String,
    val severity: FindingSeverity,
    val remediation: String,
)

data class CompatibilityRuleSet(
    val id: String,
    val minimumVersionRules: List<MinimumVersionRule>,
    val sdkOrderingRule: SdkOrderingRule? = null,
)

/** Versioned compatibility rule data. Rules are data; the engine only evaluates them. */
object CompatibilityRules {

    private fun version(raw: String): ToolVersion = requireNotNull(ToolVersion.parse(raw)) {
        "Invalid rule version literal: $raw"
    }

    private fun atLeast(raw: String): VersionRange = VersionRange(minInclusive = version(raw))

    private fun between(minInclusive: String, maxExclusive: String): VersionRange =
        VersionRange(minInclusive = version(minInclusive), maxExclusive = version(maxExclusive))

    /**
     * Rule set version 1. Sources for bounds:
     * - AGP 9.5.x minimum Gradle 9.6.0 and AGP 9.3.0 minimum Gradle 9.5.0: observed from AGP
     *   plugin version-check failures during ACLI template verification (2026-12-22).
     * - AGP 9.0.x minimum Gradle 9.1.0 and minimum JDK 17: AGP 9.0 compatibility documentation.
     * - Built-in Kotlin requires Kotlin Gradle plugin 2.2.10+ with AGP 9.x: Android documentation
     *   for built-in Kotlin.
     */
    val V1: CompatibilityRuleSet = CompatibilityRuleSet(
        id = "acli-compatibility-rules/1",
        minimumVersionRules = listOf(
            MinimumVersionRule(
                id = "gradle-min-for-agp-9.5",
                description = "Android Gradle Plugin 9.5+ requires Gradle 9.6.0 or newer",
                severity = FindingSeverity.ERROR,
                conditions = listOf(VersionCondition(CompatibilityComponent.AGP, atLeast("9.5.0"))),
                requirements = listOf(VersionRequirement(CompatibilityComponent.GRADLE, version("9.6.0"))),
                remediation = "Update gradle/wrapper/gradle-wrapper.properties to Gradle 9.6.0 or newer, " +
                    "or use an Android Gradle Plugin version compatible with the current Gradle version.",
            ),
            MinimumVersionRule(
                id = "gradle-min-for-agp-9.3",
                description = "Android Gradle Plugin 9.3–9.4 requires Gradle 9.5.0 or newer",
                severity = FindingSeverity.ERROR,
                conditions = listOf(
                    VersionCondition(CompatibilityComponent.AGP, between("9.3.0", "9.5.0")),
                ),
                requirements = listOf(VersionRequirement(CompatibilityComponent.GRADLE, version("9.5.0"))),
                remediation = "Update gradle/wrapper/gradle-wrapper.properties to Gradle 9.5.0 or newer, " +
                    "or use an Android Gradle Plugin version compatible with the current Gradle version.",
            ),
            MinimumVersionRule(
                id = "gradle-min-for-agp-9.0",
                description = "Android Gradle Plugin 9.0.x requires Gradle 9.1.0 or newer",
                severity = FindingSeverity.ERROR,
                conditions = listOf(
                    VersionCondition(CompatibilityComponent.AGP, between("9.0.0", "9.1.0")),
                ),
                requirements = listOf(VersionRequirement(CompatibilityComponent.GRADLE, version("9.1.0"))),
                remediation = "Update gradle/wrapper/gradle-wrapper.properties to Gradle 9.1.0 or newer, " +
                    "or use an Android Gradle Plugin version compatible with the current Gradle version.",
            ),
            MinimumVersionRule(
                id = "jdk-min-for-agp-9",
                description = "Android Gradle Plugin 9.x requires JDK 17 or newer",
                severity = FindingSeverity.ERROR,
                conditions = listOf(VersionCondition(CompatibilityComponent.AGP, atLeast("9.0.0"))),
                requirements = listOf(VersionRequirement(CompatibilityComponent.JDK, version("17"))),
                remediation = "Set compileOptions/toolchain and the build runtime to JDK 17 or newer.",
            ),
            MinimumVersionRule(
                id = "kotlin-min-for-agp-9",
                description = "Android Gradle Plugin 9.x requires Kotlin Gradle plugin 2.2.10 or newer when Kotlin is used",
                severity = FindingSeverity.ERROR,
                conditions = listOf(VersionCondition(CompatibilityComponent.AGP, atLeast("9.0.0"))),
                requirements = listOf(
                    VersionRequirement(
                        component = CompatibilityComponent.KOTLIN,
                        minimum = version("2.2.10"),
                        absentWhenReasonContains = "No Kotlin plugin declaration found",
                    ),
                ),
                remediation = "Use Kotlin Gradle plugin 2.2.10 or newer with Android Gradle Plugin 9.x.",
            ),
        ),
        sdkOrderingRule = SdkOrderingRule(
            id = "sdk-level-order",
            severity = FindingSeverity.ERROR,
            remediation = "Keep Android SDK levels consistent per module: minSdk <= targetSdk <= compileSdk.",
        ),
    )
}
