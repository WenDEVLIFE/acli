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
import org.example.acli.engines.generator.TemplateVersions
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class DepsCommandTest {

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
    fun `deps command prints dependency report for a valid project`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))

        val result = AcliCommand().test("deps \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "ACLI dependency report")
        assertContains(result.stdout, "Version catalog: present")
        assertContains(result.stdout, "library androidx-compose-bom:")
        assertContains(result.stdout, "Modules (1):")
        assertContains(result.stdout, "implementation: androidx.core:core-ktx:${TemplateVersions.CORE_KTX}")
        assertContains(result.stdout, "[declared as libs.androidx.core.ktx]")
        assertContains(result.stdout, "Dependency findings: none")
    }

    @Test
    fun `deps command prints findings for missing alias and unresolved dependency`() = withTempDir { temp ->
        val target = temp.resolve("notes")
        Files.createDirectories(target)
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"notes\"\n")
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        Files.createDirectories(catalogFile.parent)
        Files.writeString(
            catalogFile,
            "[libraries]\nexisting = { module = \"com.example:existing\", version = \"1.0\" }\n",
        )
        Files.writeString(
            target.resolve("build.gradle.kts"),
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation(libs.missing.alias)
                implementation(someVariable)
            }
            """.trimIndent(),
        )

        val result = AcliCommand().test("deps \"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "[WARNING] missing-catalog-alias")
        assertContains(result.stdout, "[INFO] unresolved-dependency")
        assertContains(result.stdout, "evidence: file=build.gradle.kts")
        assertContains(result.stdout, "remediation:")
    }

    @Test
    fun `deps command exits with code 1 for missing target`() = withTempDir { temp ->
        val missing = temp.resolve("missing")

        val result = AcliCommand().test("deps \"${missing.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "does not exist")
    }

    @Test
    fun `deps help describes the command`() {
        val result = AcliCommand().test("deps --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Inspect or safely modify declared dependencies and Version Catalog entries")
        assertContains(result.stdout, "path")
        assertContains(result.stdout, "add")
        assertContains(result.stdout, "catalog")
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-deps-cli-test-")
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
