import org.gradle.api.publish.maven.MavenPublication

plugins {
    alias(libs.plugins.kotlin.jvm)
    `maven-publish`
    signing
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":acli-core"))
    implementation(libs.clikt)
    implementation(libs.mordant)

    testImplementation(libs.kotlin.test)
}

kotlin {
    jvmToolchain(21)
}

java {
    withSourcesJar()
    withJavadocJar()
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    filesMatching("acli.properties") {
        expand("version" to project.version)
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "acli-cli"
        }
    }
}
