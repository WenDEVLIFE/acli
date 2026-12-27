plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    // Settings plugins cannot resolve Version Catalog aliases; inline versions are documented exceptions.
    id("com.gradleup.nmcp.settings") version "1.6.2"
}

rootProject.name = "acli"

include(":acli-core", ":acli-cli", ":acli-gradle-plugin")

nmcpSettings {
    centralPortal {
        username = System.getenv("MAVEN_CENTRAL_USERNAME") ?: ""
        password = System.getenv("MAVEN_CENTRAL_PASSWORD") ?: ""
        publishingType = "AUTOMATIC"
        publicationName = "acli ${System.getenv("GITHUB_REF_NAME") ?: "local"}"
    }
}
