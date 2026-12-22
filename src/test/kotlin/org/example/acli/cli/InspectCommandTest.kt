package org.example.acli.cli

import com.github.ajalt.clikt.testing.test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class InspectCommandTest {

    @Test
    fun `inspect command prints detected project facts`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"demo\"\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            android {
                namespace = "com.example.demo"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.example.demo"
                    minSdk = 24
                    targetSdk = 35
                }
            }

            dependencies {
                implementation("com.example:lib:1.0")
            }
            """.trimIndent(),
        )
        write(
            root,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )
        write(root, "src/main/kotlin/com/example/demo/MainActivity.kt", "package com.example.demo\n")

        val result = org.example.AcliCommand().test("inspect \"${root.toInspectPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Android project: detected")
        assertContains(result.stdout, "Gradle wrapper: 9.3.0")
        assertContains(result.stdout, "Android Gradle Plugin: 8.7.3")
        assertContains(result.stdout, "Kotlin plugin: 2.4.10")
        assertContains(result.stdout, "Application ID: com.example.demo")
        assertContains(result.stdout, "Source languages: Kotlin=yes")
        assertContains(result.stdout, "Java=no")
        assertContains(result.stdout, "Android SDK: compileSdk=35")
        assertContains(result.stdout, "minSdk=24")
        assertContains(result.stdout, "targetSdk=35")
        assertContains(result.stdout, "Dependencies: 1")
        assertContains(result.stdout, "implementation: com.example:lib:1.0")
        assertContains(result.stdout, "Diagnostics (1):")
        assertContains(result.stdout, "missing-android-manifest")
    }

    @Test
    fun `inspect command fails with exit code 1 for missing directory`() = withTempProject { root ->
        val missing = root.resolve("missing")

        val result = org.example.AcliCommand().test("inspect \"${missing.toInspectPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "does not exist")
    }

    private fun Path.toInspectPath(): String = toString().replace('\\', '/')

    private fun withTempProject(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-inspect-cli-test-")
        try {
            block(root)
        } finally {
            deleteRecursively(root)
        }
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) {
            return
        }
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
