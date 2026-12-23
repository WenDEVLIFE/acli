package org.example.acli.cli

import com.github.ajalt.clikt.testing.test
import org.example.AcliCommand
import org.example.acli.core.application.CreateProjectRequest
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ValidateCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val spec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `validate command reports no findings for a compatible project`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))

        val result = AcliCommand().test("validate \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "ACLI validation")
        assertContains(result.stdout, "No compatibility findings.")
    }

    @Test
    fun `validate command exits 3 for blocking findings`() = withTempDir { temp ->
        val target = temp.resolve("bad")
        Files.createDirectories(target)
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"bad\"\n")
        Files.writeString(
            target.resolve("build.gradle.kts"),
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            android {
                namespace = "com.example.bad"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.bad"
                    minSdk = 24
                    targetSdk = 36
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
            """.trimIndent(),
        )
        Files.createDirectories(target.resolve("gradle/wrapper"))
        Files.writeString(
            target.resolve("gradle/wrapper/gradle-wrapper.properties"),
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )

        val result = AcliCommand().test("validate \"${target.toCliPath()}\"")

        assertEquals(3, result.statusCode)
        assertContains(result.stdout, "[ERROR] gradle-min-for-agp-9.5")
        assertContains(result.stdout, "evidence: file=gradle/wrapper/gradle-wrapper.properties")
        assertContains(result.stdout, "remediation:")
        assertContains(result.stderr, "blocking finding")
    }

    @Test
    fun `validate command reports config-invalid findings with exit 3`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        Files.writeString(target.resolve("acli.yaml"), "version: 99\n")

        val result = AcliCommand().test("validate \"${target.toCliPath()}\"")

        assertEquals(3, result.statusCode)
        assertContains(result.stdout, "[ERROR] config-invalid")
        assertContains(result.stderr, "blocking finding")
    }

    @Test
    fun `validate command exits 1 for missing target`() = withTempDir { temp ->
        val missing = temp.resolve("missing")

        val result = AcliCommand().test("validate \"${missing.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "does not exist")
    }

    @Test
    fun `validate help describes the command`() {
        val result = AcliCommand().test("validate --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Validate Kotlin, JDK, Gradle, AGP, and Android SDK compatibility")
        assertContains(result.stdout, "path")
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-validate-cli-test-")
        try {
            block(root)
        } finally {
            if (Files.exists(root)) {
                Files.walk(root).use { stream ->
                    stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
        }
    }
}
