package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ValidateProjectServiceTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val service = ValidateProjectService(ProjectInspector())
    private val spec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `valid generated project has no findings`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))

        val findings = service.validate(target)

        assertTrue(findings.isEmpty(), "Expected no findings but was $findings")
    }

    @Test
    fun `invalid acli yaml produces blocking configuration findings`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        Files.writeString(target.resolve("acli.yaml"), "version: 99\n")

        val findings = service.validate(target)

        assertTrue(findings.isNotEmpty())
        assertTrue(findings.all { it.ruleId == "config-invalid" })
        assertTrue(findings.all { it.severity == FindingSeverity.ERROR })
        assertTrue(findings.any { it.message.contains("Unsupported schema version") })
    }

    @Test
    fun `mismatched acli yaml reports a warning and no blocking findings`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        InitProjectService(ProjectInspector(), ProjectFileWriter()).initialize(InitProjectRequest(target))
        val configFile = target.resolve("acli.yaml")
        Files.writeString(
            configFile,
            Files.readString(configFile).replace("name: \"Demo App\"", "name: \"Other App\""),
        )

        val findings = service.validate(target)

        assertTrue(findings.isNotEmpty())
        assertTrue(findings.none { it.severity == FindingSeverity.ERROR })
        val mismatch = findings.single { it.ruleId == "config-mismatch" }
        assertEquals(FindingSeverity.WARNING, mismatch.severity)
        assertContains(mismatch.message, "project.name")
        assertContains(mismatch.message, "Other App")
        assertContains(mismatch.message, "Demo App")
        assertEquals("settings.gradle.kts", mismatch.file)
        assertFalse(mismatch.remediation.isNullOrBlank())
    }

    @Test
    fun `reports blocking compatibility findings for incompatible project`() = withTempDir { temp ->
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

        val findings = service.validate(target)

        val gradleFinding = findings.single { it.ruleId == "gradle-min-for-agp-9.5" }
        assertEquals(FindingSeverity.ERROR, gradleFinding.severity)
        assertTrue(findings.any { it.severity == FindingSeverity.ERROR })
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-validate-service-test-")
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
