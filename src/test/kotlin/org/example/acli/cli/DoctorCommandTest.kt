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

class DoctorCommandTest {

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
    fun `doctor command reports no diagnostics for clean project`() = withTempDir { temp ->
        val target = newProject(temp)

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "ACLI project diagnostics")
        assertContains(result.stdout, "No project diagnostics.")
    }

    @Test
    fun `doctor command reports warnings and exits zero`() = withTempDir { temp ->
        val target = newProject(temp)
        Files.delete(target.resolve("app/src/main/AndroidManifest.xml"))

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "errors: 0, warnings: 1, info: 0")
        assertContains(result.stdout, "[WARNING] missing-android-manifest")
        assertContains(result.stdout, "evidence: file=app/src/main/AndroidManifest.xml; value=Not found")
        assertContains(result.stdout, "remediation:")
    }

    @Test
    fun `doctor command exits 3 for blocking findings`() = withTempDir { temp ->
        val target = newProject(temp)
        val wrapper = target.resolve("gradle/wrapper/gradle-wrapper.properties")
        Files.writeString(wrapper, Files.readString(wrapper).replace("9.6.0", "9.3.0"))

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\"")

        assertEquals(3, result.statusCode)
        assertContains(result.stdout, "errors: 1, warnings: 0, info: 0")
        assertContains(result.stdout, "[ERROR] gradle-min-for-agp-9.5")
        assertContains(result.stderr, "blocking finding")
    }

    @Test
    fun `doctor command exits 1 for non-Android target`() = withTempDir { temp ->
        val target = temp.resolve("jvm")
        Files.createDirectories(target)
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(target.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "not a recognized native Android project")
    }

    @Test
    fun `doctor command exits 1 for missing target`() = withTempDir { temp ->
        val missing = temp.resolve("missing")

        val result = AcliCommand().test("doctor \"${missing.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "does not exist")
    }

    @Test
    fun `doctor help describes the command`() {
        val result = AcliCommand().test("doctor --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Diagnose project configuration, compatibility, and dependencies (read-only).")
        assertContains(result.stdout, "path")
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        return target
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-doctor-cli-test-")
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
