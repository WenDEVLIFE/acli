package org.example.acli.core.domain

enum class FindingSeverity { ERROR, WARNING, INFO }

/** A read-only validation or compatibility finding with evidence and optional remediation. */
data class ValidationFinding(
    val ruleId: String,
    val severity: FindingSeverity,
    val message: String,
    val file: String? = null,
    val value: String? = null,
    val remediation: String? = null,
)
