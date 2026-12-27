package wendev.acli.cli

import com.github.ajalt.clikt.testing.test
import wendev.acli.AcliCommand
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.InitProjectRequest
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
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
    private val initializer = InitProjectService(ProjectInspector(), ProjectFileWriter())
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
        assertContains(result.stdout, "--fix")
        assertContains(result.stdout, "--dry-run")
    }

    @Test
    fun `doctor fix dry run previews supported config mismatch and writes nothing`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val mismatched = Files.readString(config).replace("name: \"Demo App\"", "name: \"Wrong App\"")
        Files.writeString(config, mismatched)

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --fix --dry-run")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Remediation (acli-remediation-catalogue/1)")
        assertContains(result.stdout, "Dry run: 1 planned change(s):")
        assertContains(result.stdout, "align project.name to 'Demo App' (was 'Wrong App')")
        assertContains(result.stdout, "[WARNING] config-mismatch")
        assertEquals(mismatched, Files.readString(config))
    }

    @Test
    fun `doctor fix applies supported config mismatch and becomes clean`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(
            config,
            Files.readString(config).replace("name: \"Demo App\"", "name: \"Wrong App\""),
        )

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --fix")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Applied 1 change(s):")
        assertContains(result.stdout, "align project.name to 'Demo App' (was 'Wrong App')")
        assertContains(result.stdout, "No project diagnostics.")
        assertContains(Files.readString(config), "name: \"Demo App\"")
        assertEquals("", result.stderr.trim())
    }

    @Test
    fun `doctor fix json emits additive remediation document`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(
            config,
            Files.readString(config).replace("name: \"Demo App\"", "name: \"Wrong App\""),
        )

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --fix --json")

        assertEquals(0, result.statusCode)
        assertEquals(1, result.stdout.trimEnd().lines().size)
        assertContains(result.stdout, "\"command\":\"doctor\"")
        assertContains(result.stdout, "\"remediation\":{")
        assertContains(result.stdout, "\"catalogueVersion\":\"acli-remediation-catalogue/1\"")
        assertContains(result.stdout, "\"applied\":true")
        assertContains(result.stdout, "\"field\":\"project.name\"")
        assertContains(result.stdout, "\"status\":\"applied\"")
        assertEquals("", result.stderr.trim())
        assertContains(Files.readString(config), "name: \"Demo App\"")
    }

    @Test
    fun `doctor dry run without fix is a usage error`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val before = Files.readString(target.resolve("acli.yaml"))

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --dry-run")

        assertEquals(2, result.statusCode)
        assertContains(result.stderr, "--dry-run requires --fix")
        assertEquals(before, Files.readString(target.resolve("acli.yaml")))
    }

    @Test
    fun `doctor fix reports no auto fixable findings for clean project`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --fix")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "No auto-fixable findings.")
        assertContains(result.stdout, "No project diagnostics.")
    }

    @Test
    fun `doctor fix applies supported mismatch but exits 3 when blocking finding remains`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(
            config,
            Files.readString(config).replace("name: \"Demo App\"", "name: \"Wrong App\""),
        )
        val wrapper = target.resolve("gradle/wrapper/gradle-wrapper.properties")
        Files.writeString(wrapper, Files.readString(wrapper).replace("9.6.0", "9.3.0"))

        val result = AcliCommand().test("doctor \"${target.toCliPath()}\" --fix")

        assertEquals(3, result.statusCode)
        assertContains(result.stdout, "Applied 1 change(s):")
        assertContains(result.stdout, "Not auto-fixable")
        assertContains(result.stdout, "gradle-min-for-agp-9.5")
        assertContains(result.stderr, "blocking finding")
        assertContains(Files.readString(config), "name: \"Demo App\"")
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        return target
    }

    private fun newProjectWithConfig(parent: Path): Path {
        val target = newProject(parent)
        initializer.initialize(InitProjectRequest(target))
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
