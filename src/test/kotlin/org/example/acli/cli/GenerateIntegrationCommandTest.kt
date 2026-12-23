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

class GenerateIntegrationCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `generate integration room applies catalog build and source changes through CLI`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = AcliCommand().test("generate integration room --path \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Applied 3 change(s):")
        assertContains(
            result.stdout,
            "update gradle/libs.versions.toml: Add Room libraries to Version Catalog; Add ksp plugin to Version Catalog",
        )
        assertContains(result.stdout, "update app/build.gradle.kts: Apply ksp plugin(s); Add Room dependencies")
        assertContains(
            result.stdout,
            "create app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt: Add Room AppDatabase",
        )
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertContains(
            Files.readString(target.resolve("gradle/libs.versions.toml")),
            "room-runtime = { module = \"androidx.room:room-runtime\", version = \"2.8.5\" }",
        )
    }

    @Test
    fun `generate integration dry run prints preview without writing`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val catalogBefore = Files.readString(target.resolve("gradle/libs.versions.toml"))

        val result = AcliCommand().test(
            "generate integration datastore --path \"${target.toCliPath()}\" --dry-run",
        )

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Dry run: 3 planned change(s):")
        assertContains(result.stdout, "update gradle/libs.versions.toml: Add DataStore libraries to Version Catalog")
        assertEquals(catalogBefore, Files.readString(target.resolve("gradle/libs.versions.toml")))
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/UserPreferences.kt")))
    }

    @Test
    fun `generate integration conflicts and invalid inputs use documented exit codes`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val first = AcliCommand().test("generate integration koin --path \"${target.toCliPath()}\"")
        assertEquals(0, first.statusCode)

        val duplicate = AcliCommand().test("generate integration koin --path \"${target.toCliPath()}\"")
        assertEquals(1, duplicate.statusCode)
        assertContains(duplicate.stderr, "already present")

        val invalidName = AcliCommand().test("generate integration graphql --path \"${target.toCliPath()}\"")
        assertEquals(2, invalidName.statusCode)
        assertContains(invalidName.stderr, "Unsupported integration 'graphql'")

        val javaTarget = newProject(temp.resolve("java"), UiToolkit.XML, ProjectLanguage.JAVA)
        val javaError = AcliCommand().test("generate integration room --path \"${javaTarget.toCliPath()}\"")
        assertEquals(2, javaError.statusCode)
        assertContains(javaError.stderr, "requires a Kotlin project")

        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")
        val unsupported = AcliCommand().test("generate integration room --path \"${nonAndroid.toCliPath()}\"")
        assertEquals(1, unsupported.statusCode)
        assertContains(unsupported.stderr, "not a recognized native Android project")

        val missing = AcliCommand().test("generate integration room --path \"${temp.resolve("missing").toCliPath()}\"")
        assertEquals(1, missing.statusCode)
        assertContains(missing.stderr, "does not exist")
    }

    @Test
    fun `generate integration validation failure rolls back and reports through CLI`() = withTempDir { temp ->
        val target = newProject(temp, UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val command = GenerateCommand(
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

        val result = command.test("integration datastore --path \"${target.toCliPath()}\" --validate")

        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "Rolled back 3 change(s) after failed validation:")
        assertContains(result.stdout, "Build validation: FAILED")
        assertContains(result.stdout, "Exit code: 1")
        assertContains(result.stderr, "Build validation failed")
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/UserPreferences.kt")))
    }

    @Test
    fun `generate integration help documents commands and options`() {
        val rootHelp = AcliCommand().test("generate --help")
        assertEquals(0, rootHelp.statusCode)
        assertContains(rootHelp.stdout, "integration")

        val integrationHelp = AcliCommand().test("generate integration --help")
        assertEquals(0, integrationHelp.statusCode)
        assertContains(integrationHelp.stdout, "room")
        assertContains(integrationHelp.stdout, "datastore")
        assertContains(integrationHelp.stdout, "--package")
        assertContains(integrationHelp.stdout, "--path")
        assertContains(integrationHelp.stdout, "--dry-run")
        assertContains(integrationHelp.stdout, "--validate")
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
        val root = Files.createTempDirectory("acli-generate-integration-cli-test-")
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
