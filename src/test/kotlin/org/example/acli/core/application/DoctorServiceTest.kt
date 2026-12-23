package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DoctorServiceTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val service = DoctorService(ProjectInspector(), ValidateProjectService(ProjectInspector()))
    private val spec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `clean generated project has no diagnostics`() = withTempDir { temp ->
        val target = newProject(temp)

        val findings = service.diagnose(target)

        assertTrue(findings.isEmpty(), "Expected no findings but was $findings")
    }

    @Test
    fun `warning-only project reports non-blocking diagnostic`() = withTempDir { temp ->
        val target = newProject(temp)
        Files.delete(target.resolve("app/src/main/AndroidManifest.xml"))

        val findings = service.diagnose(target)

        assertEquals(listOf("missing-android-manifest"), findings.map { it.ruleId })
        assertEquals(FindingSeverity.WARNING, findings.single().severity)
        assertEquals("app/src/main/AndroidManifest.xml", findings.single().file)
        assertTrue(findings.none { it.severity == FindingSeverity.ERROR })
    }

    @Test
    fun `blocking compatibility problem reports error`() = withTempDir { temp ->
        val target = newProject(temp)
        val wrapper = target.resolve("gradle/wrapper/gradle-wrapper.properties")
        Files.writeString(wrapper, Files.readString(wrapper).replace("9.6.0", "9.3.0"))

        val findings = service.diagnose(target)

        val error = findings.single { it.ruleId == "gradle-min-for-agp-9.5" }
        assertEquals(FindingSeverity.ERROR, error.severity)
        assertContains(error.value.orEmpty(), "gradle=9.3.0")
        assertTrue(findings.any { it.severity == FindingSeverity.ERROR })
    }

    @Test
    fun `consolidates inspection config and dependency findings ordered by severity`() = withTempDir { temp ->
        val target = newProject(temp)
        Files.delete(target.resolve("app/src/main/AndroidManifest.xml"))
        Files.writeString(target.resolve("acli.yaml"), "version: 99\n")
        val buildFile = target.resolve("app/build.gradle.kts")
        Files.writeString(
            buildFile,
            Files.readString(buildFile).replaceFirst(
                "dependencies {",
                "dependencies {\n    implementation(libs.missing.alias)",
            ),
        )

        val findings = service.diagnose(target)
        val ruleIds = findings.map { it.ruleId }.toSet()

        assertTrue(ruleIds.containsAll(setOf("missing-android-manifest", "config-invalid", "missing-catalog-alias")))
        assertEquals(FindingSeverity.ERROR, findings.first().severity)
        val severities = findings.map { it.severity.ordinal }
        assertEquals(severities.sorted(), severities)
    }

    @Test
    fun `rejects non-Android and missing targets`() = withTempDir { temp ->
        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")

        val error = assertFailsWith<UnsupportedProjectException> {
            service.diagnose(nonAndroid)
        }
        assertContains(error.message.orEmpty(), "not a recognized native Android project")

        assertFailsWith<ProjectInspectionException> {
            service.diagnose(temp.resolve("missing"))
        }
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        return target
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-doctor-service-test-")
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
