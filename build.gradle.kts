import java.security.MessageDigest
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

plugins {
    application
}

group = "io.github.wendevlife"

val releaseVersion = providers.gradleProperty("releaseVersion")
if (releaseVersion.isPresent) {
    val pattern = Regex("""^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$""")
    require(pattern.matches(releaseVersion.get())) {
        "releaseVersion must be a semantic version (for example 1.0.0); got '${releaseVersion.get()}'"
    }
}
version = releaseVersion.orElse("1.0-SNAPSHOT").get()

allprojects {
    group = rootProject.group
    version = rootProject.version

    tasks.withType<org.gradle.api.tasks.bundling.AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}

subprojects {
    plugins.withId("maven-publish") {
        extensions.configure<PublishingExtension>("publishing") {
            publications.withType<MavenPublication>().configureEach {
                pom {
                    name.set(project.name)
                    description.set("ACLI — Android Command Line Interface.")
                    url.set("https://github.com/WenDEVLIFE/acli")
                    licenses {
                        license {
                            name.set("The Apache License, Version 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        }
                    }
                    developers {
                        developer {
                            id.set("WenDEVLIFE")
                            name.set("WenDEVLIFE")
                            email.set("117834496+WenDEVLIFE@users.noreply.github.com")
                            url.set("https://github.com/WenDEVLIFE")
                        }
                    }
                    scm {
                        connection.set("scm:git:https://github.com/WenDEVLIFE/acli.git")
                        developerConnection.set("scm:git:ssh://git@github.com/WenDEVLIFE/acli.git")
                        url.set("https://github.com/WenDEVLIFE/acli")
                    }
                }
            }
        }
    }
    plugins.withId("signing") {
        val signingKey = providers.environmentVariable("SIGNING_KEY")
            .orElse(providers.gradleProperty("signingKey"))
        val signingPassword = providers.environmentVariable("SIGNING_PASSWORD")
            .orElse(providers.gradleProperty("signingPassword"))
        if (signingKey.isPresent && signingPassword.isPresent) {
            extensions.configure<SigningExtension>("signing") {
                useInMemoryPgpKeys(signingKey.get(), signingPassword.get())
                sign(extensions.getByType(PublishingExtension::class.java).publications)
            }
        } else {
            tasks.withType<org.gradle.plugins.signing.Sign>().configureEach {
                isEnabled = false
            }
        }
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":acli-cli"))
}

application {
    mainClass.set("wendev.acli.MainKt")
}

distributions {
    main {
        contents {
            from("LICENSE")
            from("NOTICE")
        }
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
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
