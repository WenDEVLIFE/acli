import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-gradle-plugin`
    `maven-publish`
    alias(libs.plugins.plugin.publish)
    signing
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":acli-core"))

    testImplementation(libs.kotlin.test)
    testImplementation(gradleTestKit())
}

gradlePlugin {
    website = "https://github.com/WenDEVLIFE/acli"
    vcsUrl = "https://github.com/WenDEVLIFE/acli.git"
    plugins {
        create("acli") {
            id = "io.github.wendevlife.acli"
            implementationClass = "wendev.acli.gradle.AcliPlugin"
            displayName = "ACLI Gradle Plugin"
            description = "Android project structure setup, validation, and migration via ACLI."
            tags.set(listOf("android", "acli", "project-setup", "structure"))
        }
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
    withJavadocJar()
}

tasks.test {
    useJUnitPlatform()
}
