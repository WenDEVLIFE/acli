package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.TemplateVersions
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InitProjectServiceTest {

    private val inspector = ProjectInspector()
    private val writer = ProjectFileWriter()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        writer,
        BuildValidator { error("validation is not used in init tests") },
    )
    private val service = InitProjectService(inspector, writer)

    private val kotlinComposeSpec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `initializes acli yaml from detected facts without touching other files`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(CreateProjectRequest(target, kotlinComposeSpec))
        val before = snapshotTree(target)

        val result = service.initialize(InitProjectRequest(target))

        assertFalse(result.overwritten)
        assertEquals(target.toAbsolutePath().normalize(), result.targetDirectory)
        assertEquals("acli.yaml", result.configFile.fileName.toString())
        assertTrue(Files.isRegularFile(result.configFile))
        assertEquals(result.content, Files.readString(result.configFile))
        assertContains(result.content, "version: 4")
        assertContains(result.content, "structure:")
        assertContains(result.content, "  database: none")
        assertContains(result.content, "  networking: none")
        assertContains(result.content, "  di: none")
        assertContains(result.content, "  stateManagement: none")
        assertContains(result.content, "  backend: none")
        assertContains(result.content, "name: \"Demo App\"")
        assertContains(result.content, "package: \"com.example.demo\"")
        assertContains(result.content, "namespace: \"com.example.demo\"")
        assertContains(result.content, "applicationId: \"com.example.demo\"")
        assertContains(result.content, "language: kotlin")
        assertContains(result.content, "ui: compose")
        assertContains(result.content, "gradle: \"${TemplateVersions.GRADLE}\"")
        assertContains(result.content, "agp: \"${TemplateVersions.AGP}\"")
        assertContains(result.content, "kotlin: \"${TemplateVersions.KOTLIN}\"")
        assertContains(result.content, "compileSdk: ${TemplateVersions.COMPILE_SDK}")
        assertContains(result.content, "minSdk: ${TemplateVersions.MIN_SDK}")
        assertContains(result.content, "targetSdk: ${TemplateVersions.TARGET_SDK}")
        assertContains(result.content, "set: default")
        assertContains(result.content, "tests: true")

        val after = snapshotTree(target)
        assertEquals(before, after.filterKeys { it != "acli.yaml" })
        assertEquals(before.keys + "acli.yaml", after.keys)
    }

    @Test
    fun `detects kotlin language when sources live under src main java`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(CreateProjectRequest(target, kotlinComposeSpec))
        val source = target.resolve("app/src/main/kotlin/com/example/demo/MainActivity.kt")
        val javaRootSource = target.resolve("app/src/main/java/com/example/demo/MainActivity.kt")
        Files.createDirectories(javaRootSource.parent)
        Files.move(source, javaRootSource)

        val result = service.initialize(InitProjectRequest(target))

        assertContains(result.content, "language: kotlin")
        assertContains(result.content, "ui: compose")
    }

    @Test
    fun `detects java xml project configuration without kotlin build version`() = withTempRoot { temp ->
        val target = temp.resolve("java-xml")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Java Xml App",
                    packageName = "com.example.javaapp",
                    applicationId = "com.example.javaapp",
                    language = ProjectLanguage.JAVA,
                    ui = UiToolkit.XML,
                ),
            ),
        )

        val result = service.initialize(InitProjectRequest(target))

        assertContains(result.content, "name: \"Java Xml App\"")
        assertContains(result.content, "language: java")
        assertContains(result.content, "ui: xml")
        assertContains(result.content, "gradle: \"${TemplateVersions.GRADLE}\"")
        assertContains(result.content, "agp: \"${TemplateVersions.AGP}\"")
        assertFalse(result.content.contains("kotlin:"))
    }

    @Test
    fun `refuses to overwrite existing acli yaml unless forced`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(CreateProjectRequest(target, kotlinComposeSpec))
        val existing = target.resolve("acli.yaml")
        Files.writeString(existing, "version: 1\n# existing user configuration\n")
        val before = snapshotTree(target)

        val conflict = assertFailsWith<ConfigurationConflictException> {
            service.initialize(InitProjectRequest(target))
        }

        assertEquals("acli.yaml", conflict.path)
        assertEquals("version: 1\n# existing user configuration\n", Files.readString(existing))
        assertEquals(before, snapshotTree(target))

        val forced = service.initialize(InitProjectRequest(target, force = true))

        assertTrue(forced.overwritten)
        assertContains(forced.content, "name: \"Demo App\"")
        assertFalse(Files.readString(existing).contains("existing user configuration"))
        assertEquals(before.filterKeys { it != "acli.yaml" }, snapshotTree(target).filterKeys { it != "acli.yaml" })
    }

    @Test
    fun `rejects non-Android projects and missing targets without writing`() = withTempRoot { temp ->
        val nonAndroid = temp.resolve("jvm")
        write(nonAndroid, "settings.gradle.kts", "rootProject.name = \"jvm\"\n")
        write(
            nonAndroid,
            "build.gradle.kts",
            """
            plugins {
                kotlin("jvm") version "2.4.10"
            }
            """.trimIndent(),
        )
        val before = snapshotTree(nonAndroid)

        val nonAndroidError = assertFailsWith<UnsupportedProjectException> {
            service.initialize(InitProjectRequest(nonAndroid))
        }
        assertContains(nonAndroidError.message.orEmpty(), "not a recognized native Android project")
        assertFalse(Files.exists(nonAndroid.resolve("acli.yaml")))
        assertEquals(before, snapshotTree(nonAndroid))

        val missing = temp.resolve("missing")
        assertFailsWith<UnsupportedProjectException> {
            service.initialize(InitProjectRequest(missing))
        }
        assertFalse(Files.exists(missing))
    }

    @Test
    fun `applies explicit overrides and validates them`() = withTempRoot { temp ->
        val target = temp.resolve("android")
        creator.create(CreateProjectRequest(target, kotlinComposeSpec))

        val result = service.initialize(
            InitProjectRequest(
                targetDirectory = target,
                overrides = InitOverrides(
                    projectName = "Custom Name",
                    packageName = "com.custom.app",
                    applicationId = "com.custom.id",
                    language = ProjectLanguage.JAVA,
                    ui = UiToolkit.XML,
                ),
            ),
        )

        assertContains(result.content, "name: \"Custom Name\"")
        assertContains(result.content, "package: \"com.custom.app\"")
        assertContains(result.content, "namespace: \"com.example.demo\"")
        assertContains(result.content, "applicationId: \"com.custom.id\"")
        assertContains(result.content, "language: java")
        assertContains(result.content, "ui: xml")

        val other = temp.resolve("other")
        creator.create(CreateProjectRequest(other, kotlinComposeSpec))
        assertFailsWith<InvalidProjectRequestException> {
            service.initialize(InitProjectRequest(other, overrides = InitOverrides(packageName = "bad package")))
        }
        assertFalse(Files.exists(other.resolve("acli.yaml")))
    }

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    val relative = root.relativize(file).toString().replace('\\', '/')
                    relative to sha256(Files.readAllBytes(file))
                }
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempRoot(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-init-service-test-")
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
