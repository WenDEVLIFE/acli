package org.example.acli.core.application

import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.generator.TemplateVersions
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CreateProjectServiceTest {

    private val service = CreateProjectService(ProjectGenerator(), ProjectFileWriter())

    private val kotlinComposeSpec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `creates project files and generated project is detected by inspector`() = withTempRoot { temp ->
        val target = temp.resolve("demo")

        val result = service.create(CreateProjectRequest(target, kotlinComposeSpec))

        assertFalse(result.dryRun)
        assertEquals(target.toAbsolutePath().normalize(), result.targetDirectory)
        assertTrue(result.files.contains("settings.gradle.kts"))
        assertTrue(result.files.contains("app/src/main/kotlin/com/example/demo/MainActivity.kt"))
        assertTrue(Files.isRegularFile(target.resolve("gradle/wrapper/gradle-wrapper.jar")))
        assertTrue(Files.isRegularFile(target.resolve("app/build.gradle.kts")))

        val snapshot = ProjectInspector().inspect(target)
        assertEquals(true, (snapshot.androidProject as Fact.Detected).value)
        assertEquals(TemplateVersions.GRADLE, (snapshot.gradleWrapperVersion as Fact.Detected).value)
        assertEquals(TemplateVersions.AGP, (snapshot.agpVersion as Fact.Detected).value)
        assertEquals("2.5.0", (snapshot.kotlinPluginVersion as Fact.Detected).value)
        val module = snapshot.modules.single()
        assertEquals("com.example.demo", (module.applicationId as Fact.Detected).value)
        assertEquals("com.example.demo", (module.namespace as Fact.Detected).value)
        assertEquals(true, (module.languages.kotlin as Fact.Detected).value)
        assertEquals(true, (module.ui.compose as Fact.Detected).value)
        assertEquals(36, (module.androidSdk.compileSdk as Fact.Detected).value)
        assertTrue((snapshot.versionCatalog.present as Fact.Detected).value)
        assertTrue(module.dependencies.isNotEmpty())
    }

    @Test
    fun `creates project in an existing empty directory`() = withTempRoot { temp ->
        val target = Files.createDirectories(temp.resolve("empty"))

        val result = service.create(CreateProjectRequest(target, kotlinComposeSpec))

        assertTrue(result.files.isNotEmpty())
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle.kts")))
    }

    @Test
    fun `refuses to write into a non-empty target without changing it`() = withTempRoot { temp ->
        val target = Files.createDirectories(temp.resolve("existing"))
        val existingFile = target.resolve("README.txt")
        Files.writeString(existingFile, "keep me")

        val error = assertFailsWith<TargetConflictException> {
            service.create(CreateProjectRequest(target, kotlinComposeSpec))
        }

        assertEquals(listOf("README.txt"), error.conflicts)
        assertEquals("keep me", Files.readString(existingFile))
        assertFalse(Files.exists(target.resolve("settings.gradle.kts")))
        val remaining = Files.list(target).use { stream -> stream.map { it.fileName.toString() }.toList() }
        assertEquals(listOf("README.txt"), remaining)
    }

    @Test
    fun `dry run reports planned files without writing`() = withTempRoot { temp ->
        val target = temp.resolve("dry")

        val result = service.create(CreateProjectRequest(target, kotlinComposeSpec, dryRun = true))

        assertTrue(result.dryRun)
        assertTrue(result.files.contains("settings.gradle.kts"))
        assertFalse(Files.exists(target))
    }

    @Test
    fun `rejects invalid project inputs`() = withTempRoot { temp ->
        val target = temp.resolve("invalid")
        val invalidSpecs = listOf(
            kotlinComposeSpec.copy(projectName = " "),
            kotlinComposeSpec.copy(projectName = "bad/name"),
            kotlinComposeSpec.copy(packageName = "nopackage"),
            kotlinComposeSpec.copy(packageName = "com.1example.app"),
            kotlinComposeSpec.copy(applicationId = "1com.example.app"),
            kotlinComposeSpec.copy(language = ProjectLanguage.JAVA, ui = UiToolkit.COMPOSE),
        )

        invalidSpecs.forEach { spec ->
            val error = assertFailsWith<InvalidProjectRequestException> {
                service.create(CreateProjectRequest(target, spec))
            }
            assertTrue(error.message?.isNotBlank() == true)
        }
        assertFalse(Files.exists(target))
    }

    @Test
    fun `java compose combination error explains supported alternatives`() = withTempRoot { temp ->
        val error = assertFailsWith<InvalidProjectRequestException> {
            service.create(
                CreateProjectRequest(
                    temp.resolve("java-compose"),
                    kotlinComposeSpec.copy(language = ProjectLanguage.JAVA, ui = UiToolkit.COMPOSE),
                ),
            )
        }
        assertContains(error.message.orEmpty(), "not supported")
        assertContains(error.message.orEmpty(), "Kotlin")
    }

    private fun withTempRoot(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-create-service-test-")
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
