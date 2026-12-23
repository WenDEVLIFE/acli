package org.example.acli.cli

import com.github.ajalt.clikt.testing.test
import org.example.AcliCommand
import org.example.acli.core.application.CreateProjectRequest
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.application.DependenciesReportService
import org.example.acli.core.application.DependencyEditService
import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileEditor
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.dependency.DependencyEditPlanner
import org.example.acli.engines.dependency.DependencyReportBuilder
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DepsEditCommandTest {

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
    fun `add update and remove literal dependency through CLI`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")

        val add = AcliCommand().test("deps add com.example:extra:1.0 --path \"${target.toCliPath()}\"")
        assertEquals(0, add.statusCode)
        assertContains(add.stdout, "Applied 1 change(s):")
        assertContains(add.stdout, "Add implementation(\"com.example:extra:1.0\")")
        assertContains(Files.readString(buildFile), "implementation(\"com.example:extra:1.0\")")

        val update = AcliCommand().test(
            "deps update com.example:extra --version 1.1 --path \"${target.toCliPath()}\"",
        )
        assertEquals(0, update.statusCode)
        assertContains(update.stdout, "Update com.example:extra from 1.0 to 1.1")
        assertContains(Files.readString(buildFile), "implementation(\"com.example:extra:1.1\")")

        val remove = AcliCommand().test("deps remove com.example:extra:1.1 --path \"${target.toCliPath()}\"")
        assertEquals(0, remove.statusCode)
        assertContains(remove.stdout, "Remove implementation(\"com.example:extra:1.1\")")
        assertFalse(Files.readString(buildFile).contains("com.example:extra"))
    }

    @Test
    fun `dry run reports plan without writing`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val original = Files.readString(buildFile)

        val result = AcliCommand().test(
            "deps add com.example:extra:1.0 --path \"${target.toCliPath()}\" --dry-run",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Dry run: 1 planned change(s):")
        assertContains(result.stdout, "Add implementation(\"com.example:extra:1.0\")")
        assertEquals(original, Files.readString(buildFile))
    }

    @Test
    fun `conflicts exit 1 and invalid input exits 2`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val add = AcliCommand().test("deps add com.example:extra:1.0 --path \"${target.toCliPath()}\"")
        assertEquals(0, add.statusCode)
        val afterAdd = Files.readString(buildFile)

        val duplicate = AcliCommand().test("deps add com.example:extra:1.0 --path \"${target.toCliPath()}\"")
        assertEquals(1, duplicate.statusCode)
        assertContains(duplicate.stderr, "already declares")
        assertEquals(afterAdd, Files.readString(buildFile))

        val invalid = AcliCommand().test("deps add not-a-coordinate --path \"${target.toCliPath()}\"")
        assertEquals(2, invalid.statusCode)
        assertContains(invalid.stderr, "Invalid literal dependency coordinate")
        assertEquals(afterAdd, Files.readString(buildFile))
    }

    @Test
    fun `catalog add update and remove through CLI`() = withTempDir { temp ->
        val target = newProject(temp)
        val catalogFile = target.resolve("gradle/libs.versions.toml")

        val add = AcliCommand().test(
            "deps catalog add com.example:extra:1.2.3 --alias extraLib --path \"${target.toCliPath()}\"",
        )
        assertEquals(0, add.statusCode)
        assertContains(add.stdout, "Applied 1 change(s):")
        assertContains(add.stdout, "Add Version Catalog library 'extraLib'")
        assertContains(Files.readString(catalogFile), "extraLib = { module = \"com.example:extra\", version = \"1.2.3\" }")

        val update = AcliCommand().test(
            "deps catalog update extraLib --version 1.2.4 --path \"${target.toCliPath()}\"",
        )
        assertEquals(0, update.statusCode)
        assertContains(update.stdout, "Update Version Catalog entry 'extraLib' from 1.2.3 to 1.2.4")
        assertContains(Files.readString(catalogFile), "version = \"1.2.4\"")

        val remove = AcliCommand().test(
            "deps catalog remove extraLib --path \"${target.toCliPath()}\"",
        )
        assertEquals(0, remove.statusCode)
        assertContains(remove.stdout, "Remove Version Catalog entry 'extraLib'")
        assertFalse(Files.readString(catalogFile).contains("extraLib"))
    }

    @Test
    fun `validation reporting and rollback through CLI`() = withTempDir { temp ->
        val passedTarget = newProject(temp.resolve("passed"))
        val passedValidator = FakeBuildValidator(
            BuildValidationResult.passed(listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain")),
        )
        val passedCommand = DepsCommand(
            DependenciesReportService(ProjectInspector(), DependencyReportBuilder()),
            DependencyEditService(
                ProjectInspector(),
                DependencyEditPlanner(),
                ProjectFileEditor(),
                passedValidator,
            ),
        )

        val passed = passedCommand.test(
            "add com.example:extra:1.0 --path \"${passedTarget.toCliPath()}\" --validate",
        )

        assertEquals(0, passed.statusCode)
        assertContains(passed.stdout, "Applied 1 change(s):")
        assertContains(passed.stdout, "Build validation: PASSED")
        assertContains(passed.stdout, "Command: gradlew.bat assembleDebug testDebugUnitTest --console=plain")
        assertContains(Files.readString(passedTarget.resolve("app/build.gradle.kts")), "com.example:extra:1.0")

        val failedTarget = newProject(temp.resolve("failed"))
        val failedBuild = failedTarget.resolve("app/build.gradle.kts")
        val original = Files.readString(failedBuild)
        val failedValidator = FakeBuildValidator(
            BuildValidationResult.failed(
                command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
                exitCode = 1,
                reason = "Gradle wrapper exited with code 1",
            ),
        )
        val failedCommand = DepsCommand(
            DependenciesReportService(ProjectInspector(), DependencyReportBuilder()),
            DependencyEditService(
                ProjectInspector(),
                DependencyEditPlanner(),
                ProjectFileEditor(),
                failedValidator,
            ),
        )

        val failed = failedCommand.test(
            "add com.example:extra:1.0 --path \"${failedTarget.toCliPath()}\" --validate",
        )

        assertEquals(1, failed.statusCode)
        assertContains(failed.stdout, "Rolled back 1 change(s) after failed validation:")
        assertContains(failed.stdout, "Build validation: FAILED")
        assertContains(failed.stdout, "Exit code: 1")
        assertContains(failed.stderr, "Build validation failed")
        assertEquals(original, Files.readString(failedBuild))
    }

    @Test
    fun `edit subcommand help documents options`() {
        val addHelp = AcliCommand().test("deps add --help")
        assertEquals(0, addHelp.statusCode)
        assertContains(addHelp.stdout, "--module")
        assertContains(addHelp.stdout, "--configuration")
        assertContains(addHelp.stdout, "--dry-run")
        assertContains(addHelp.stdout, "--validate")
        assertContains(addHelp.stdout, "--path")

        val catalogHelp = AcliCommand().test("deps catalog add --help")
        assertEquals(0, catalogHelp.statusCode)
        assertContains(catalogHelp.stdout, "--alias")
        assertContains(catalogHelp.stdout, "--dry-run")
        assertContains(catalogHelp.stdout, "--validate")
    }

    private class FakeBuildValidator(
        private val result: BuildValidationResult,
    ) : BuildValidator {
        override fun validate(targetDirectory: Path): BuildValidationResult = result
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        return target
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-deps-edit-cli-test-")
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
