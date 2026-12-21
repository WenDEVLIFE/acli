package org.example

object AcliVersion {
    val current: String by lazy {
        val properties = java.util.Properties()

        AcliVersion::class.java
            .getResourceAsStream("/acli.properties")
            ?.use { properties.load(it) }
            ?: error("Unable to load ACLI version information.")

        properties.getProperty("version")
            ?: error("ACLI version is missing.")
    }
}