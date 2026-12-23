import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

group = "org.example"

val releaseVersion = providers.gradleProperty("releaseVersion")
if (releaseVersion.isPresent) {
    val pattern = Regex("""^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$""")
    require(pattern.matches(releaseVersion.get())) {
        "releaseVersion must be a semantic version (for example 1.0.0); got '${releaseVersion.get()}'"
    }
}
version = releaseVersion.orElse("1.0-SNAPSHOT").get()

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.clikt)
    implementation(libs.mordant)

    testImplementation(libs.kotlin.test)
}

application {
    mainClass.set("org.example.MainKt")
}

distributions {
    main {
        contents {
            from("LICENSE")
            from("NOTICE")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    filesMatching("acli.properties") {
        expand("version" to project.version)
    }
}

tasks.withType<org.gradle.api.tasks.bundling.AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

val releaseChecksums by tasks.registering {
    group = "distribution"
    description = "Writes SHA-256 checksums for zip/tar distribution archives in build/distributions."
    dependsOn(tasks.named("distZip"), tasks.named("distTar"))
    doLast {
        val distributionsDir = layout.buildDirectory.dir("distributions").get().asFile
        val archives = listOf("${project.name}-${project.version}.tar", "${project.name}-${project.version}.zip")
            .map { name ->
                distributionsDir.resolve(name).also { file ->
                    require(file.isFile) { "Missing distribution archive: $file" }
                }
            }
            .sortedBy { it.name }
        val lines = archives.map { archive ->
            val digest = MessageDigest.getInstance("SHA-256").digest(archive.readBytes())
            digest.joinToString("") { "%02x".format(it) } + "  " + archive.name
        }
        distributionsDir.resolve("SHA256SUMS").writeText(lines.joinToString("\n") + "\n")
    }
}

tasks.register("releaseArtifacts") {
    group = "distribution"
    description = "Builds zip/tar distributions and SHA256SUMS (use -PreleaseVersion=X.Y.Z)."
    dependsOn("distZip", "distTar", "releaseChecksums")
}