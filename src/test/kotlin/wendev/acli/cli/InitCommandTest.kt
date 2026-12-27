package wendev.acli.cli

import com.github.ajalt.clikt.testing.test
import wendev.acli.AcliCommand
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InitCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation is not used in init tests") },
    )

    @Test
    fun `init command creates acli yaml and prints its content`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo App",
                    packageName = "com.example.demo",
                    applicationId = "com.example.demo",
                    language = ProjectLanguage.KOTLIN,
                    ui = UiToolkit.COMPOSE,
                ),
            ),
        )

        val result = AcliCommand().test("init \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Created ACLI project configuration")
        assertContains(result.stdout, "version: 4")
        assertContains(result.stdout, "structure:")
        assertContains(result.stdout, "  database: none")
        assertContains(result.stdout, "  stateManagement: none")
        assertContains(result.stdout, "  backend: none")
        assertContains(result.stdout, "namespace: \"com.example.demo\"")
        assertContains(result.stdout, "name: \"Demo App\"")
        val config = target.resolve("acli.yaml")
        assertTrue(Files.isRegularFile(config))
        assertContains(Files.readString(config), "language: kotlin")
    }

    @Test
    fun `init command refuses existing config and supports force`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo App",
                    packageName = "com.example.demo",
                    applicationId = "com.example.demo",
                    language = ProjectLanguage.KOTLIN,
                    ui = UiToolkit.XML,
                ),
            ),
        )
        val config = target.resolve("acli.yaml")
        Files.writeString(config, "version: 1\n# keep\n")

        val conflict = AcliCommand().test("init \"${target.toCliPath()}\"")

        assertEquals(1, conflict.statusCode)
        assertContains(conflict.stderr, "already exists")
        assertEquals("version: 1\n# keep\n", Files.readString(config))

        val forced = AcliCommand().test("init \"${target.toCliPath()}\" --force")

        assertEquals(0, forced.statusCode)
        assertContains(forced.stdout, "Overwrote ACLI project configuration")
        assertContains(Files.readString(config), "name: \"Demo App\"")
    }

    @Test
    fun `init command fails with exit code 1 for non-Android project`() = withTempRoot { temp ->
        val target = temp.resolve("jvm")
        Files.createDirectories(target)
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(target.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")

        val result = AcliCommand().test("init \"${target.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "not a recognized native Android project")
        assertFalse(Files.exists(target.resolve("acli.yaml")))
    }

    @Test
    fun `init command applies explicit overrides`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo App",
                    packageName = "com.example.demo",
                    applicationId = "com.example.demo",
                    language = ProjectLanguage.KOTLIN,
                    ui = UiToolkit.COMPOSE,
                ),
            ),
        )

        val result = AcliCommand().test(
            "init \"${target.toCliPath()}\" --name \"Custom\" --package com.custom.app --application-id com.custom.id --language java --ui xml",
        )

        assertEquals(0, result.statusCode)
        val content = Files.readString(target.resolve("acli.yaml"))
        assertContains(content, "name: \"Custom\"")
        assertContains(content, "package: \"com.custom.app\"")
        assertContains(content, "applicationId: \"com.custom.id\"")
        assertContains(content, "language: java")
        assertContains(content, "ui: xml")
    }

    @Test
    fun `init help documents options`() {
        val result = AcliCommand().test("init --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "--name")
        assertContains(result.stdout, "--package")
        assertContains(result.stdout, "--application-id")
        assertContains(result.stdout, "--language")
        assertContains(result.stdout, "--ui")
        assertContains(result.stdout, "--force")
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempRoot(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-init-cli-test-")
        try {
            block(root)
        } finally {
            deleteRecursively(root)
        }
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
