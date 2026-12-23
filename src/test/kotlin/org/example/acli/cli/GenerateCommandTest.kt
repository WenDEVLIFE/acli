package org.example.acli.cli

import com.github.ajalt.clikt.testing.test
import org.example.AcliCommand
import org.example.acli.core.application.CreateProjectRequest
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.application.GenerateFeatureService
import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.GenerationPlanBuilder
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenerateCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `generate screen creates Compose screen through CLI`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = AcliCommand().test("generate screen Home --path \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Applied 1 change(s):")
        assertContains(
            result.stdout,
            "create app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt: Add HomeScreen composable",
        )
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `generate screen dry run prints preview without writing`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = AcliCommand().test(
            "generate screen Home --path \"${target.toCliPath()}\" --dry-run",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Dry run: 1 planned change(s):")
        assertContains(result.stdout, "create app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `generate screen XML creates layout activity and manifest update`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.XML, ProjectLanguage.KOTLIN)

        val result = AcliCommand().test("generate screen Settings --path \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Applied 3 change(s):")
        assertContains(result.stdout, "create app/src/main/res/layout/settings.xml: Add settings layout")
        assertContains(result.stdout, "create app/src/main/kotlin/com/example/demo/ui/SettingsActivity.kt: Add SettingsActivity")
        assertContains(result.stdout, "update app/src/main/AndroidManifest.xml: Register SettingsActivity")
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/res/layout/settings.xml")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/ui/SettingsActivity.kt")))
        assertContains(
            Files.readString(target.resolve("app/src/main/AndroidManifest.xml")),
            "android:name=\"com.example.demo.ui.SettingsActivity\"",
        )
    }

    @Test
    fun `generate screen conflicts and invalid inputs use documented exit codes`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val first = AcliCommand().test("generate screen Home --path \"${target.toCliPath()}\"")
        assertEquals(0, first.statusCode)

        val duplicate = AcliCommand().test("generate screen Home --path \"${target.toCliPath()}\"")
        assertEquals(1, duplicate.statusCode)
        assertContains(duplicate.stderr, "already exists")

        val invalidName = AcliCommand().test("generate screen bad-name --path \"${target.toCliPath()}\"")
        assertEquals(2, invalidName.statusCode)
        assertContains(invalidName.stderr, "Invalid screen name")

        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")
        val unsupported = AcliCommand().test("generate screen Home --path \"${nonAndroid.toCliPath()}\"")
        assertEquals(1, unsupported.statusCode)
        assertContains(unsupported.stderr, "not a recognized native Android project")

        val missing = AcliCommand().test("generate screen Home --path \"${temp.resolve("missing").toCliPath()}\"")
        assertEquals(1, missing.statusCode)
        assertContains(missing.stderr, "does not exist")
    }

    @Test
    fun `generate validation reporting and rollback through CLI`() = withTempDir { temp ->
        val passedTarget = newProject(temp.resolve("passed"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val passedCommand = GenerateCommand(
            GenerateFeatureService(
                ProjectInspector(),
                GenerationPlanBuilder(),
                GenerationPlanApplier(),
                FakeBuildValidator(
                    BuildValidationResult.passed(
                        listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
                    ),
                ),
            ),
        )

        val passed = passedCommand.test("screen Home --path \"${passedTarget.toCliPath()}\" --validate")

        assertEquals(0, passed.statusCode)
        assertContains(passed.stdout, "Applied 1 change(s):")
        assertContains(passed.stdout, "Build validation: PASSED")
        assertTrue(Files.isRegularFile(passedTarget.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))

        val failedTarget = newProject(temp.resolve("failed"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val failedCommand = GenerateCommand(
            GenerateFeatureService(
                ProjectInspector(),
                GenerationPlanBuilder(),
                GenerationPlanApplier(),
                FakeBuildValidator(
                    BuildValidationResult.failed(
                        command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
                        exitCode = 1,
                        reason = "Gradle wrapper exited with code 1",
                    ),
                ),
            ),
        )

        val failed = failedCommand.test("screen Home --path \"${failedTarget.toCliPath()}\" --validate")

        assertEquals(1, failed.statusCode)
        assertContains(failed.stdout, "Rolled back 1 change(s) after failed validation:")
        assertContains(failed.stdout, "Build validation: FAILED")
        assertContains(failed.stdout, "Exit code: 1")
        assertContains(failed.stderr, "Build validation failed")
        assertFalse(Files.exists(failedTarget.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `generate help documents commands and options`() {
        val rootHelp = AcliCommand().test("generate --help")
        assertEquals(0, rootHelp.statusCode)
        assertContains(rootHelp.stdout, "screen")

        val screenHelp = AcliCommand().test("generate screen --help")
        assertEquals(0, screenHelp.statusCode)
        assertContains(screenHelp.stdout, "--package")
        assertContains(screenHelp.stdout, "--path")
        assertContains(screenHelp.stdout, "--dry-run")
        assertContains(screenHelp.stdout, "--validate")
    }

    private class FakeBuildValidator(
        private val result: BuildValidationResult,
    ) : BuildValidator {
        override fun validate(targetDirectory: Path): BuildValidationResult = result
    }

    private fun newProject(parent: Path, ui: UiToolkit, language: ProjectLanguage): Path {
        val target = parent.resolve("demo")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo App",
                    packageName = "com.example.demo",
                    applicationId = "com.example.demo",
                    language = language,
                    ui = ui,
                ),
            ),
        )
        return target
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-generate-cli-test-")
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
