package org.example.acli.core.configuration

import org.example.acli.core.application.CreateProjectRequest
import org.example.acli.core.application.CreateProjectService
import org.example.acli.core.application.InitProjectRequest
import org.example.acli.core.application.InitProjectService
import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.AcliAndroidConfig
import org.example.acli.core.domain.AcliBuildConfig
import org.example.acli.core.domain.AcliConfiguration
import org.example.acli.core.domain.AcliGenerationConfig
import org.example.acli.core.domain.AcliProjectConfig
import org.example.acli.core.domain.AcliTemplatesConfig
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ConfigConsistencyCheckerTest {

    private val checker = ConfigConsistencyChecker()
    private val loader = AcliConfigLoader()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `matching generated project configuration reports no mismatches`() = withTempDir { temp ->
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
        InitProjectService(ProjectInspector(), ProjectFileWriter()).initialize(InitProjectRequest(target))
        val config = loadConfig(target)
        val snapshot = ProjectInspector().inspect(target)

        assertTrue(checker.compare(config, snapshot).isEmpty())
    }

    @Test
    fun `reports mismatches against detected project facts`() = withTempDir { temp ->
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
        InitProjectService(ProjectInspector(), ProjectFileWriter()).initialize(InitProjectRequest(target))
        val config = loadConfig(target)
        val snapshot = ProjectInspector().inspect(target)

        val mismatched = config.copy(
            project = config.project.copy(
                name = "Other Name",
                packageName = "com.other.app",
                namespace = "com.other.app",
                applicationId = "com.other.app",
                language = ProjectLanguage.JAVA,
                ui = UiToolkit.XML,
            ),
            build = AcliBuildConfig(
                gradle = config.build?.gradle,
                agp = "9.0.0",
                kotlin = "2.4.0",
            ),
            android = AcliAndroidConfig(compileSdk = 99, minSdk = 1, targetSdk = 99),
        )

        val byField = checker.compare(mismatched, snapshot).associateBy { it.field }

        assertEquals("Other Name", byField.getValue("project.name").configured)
        assertEquals("Demo App", byField.getValue("project.name").detected)
        assertEquals("settings.gradle.kts", byField.getValue("project.name").detectedSource)
        assertEquals("com.other.app", byField.getValue("project.namespace").configured)
        assertEquals("com.example.demo", byField.getValue("project.namespace").detected)
        assertEquals("com.other.app", byField.getValue("project.applicationId").configured)
        assertEquals("java", byField.getValue("project.language").configured)
        assertEquals("kotlin", byField.getValue("project.language").detected)
        assertEquals("xml", byField.getValue("project.ui").configured)
        assertEquals("compose", byField.getValue("project.ui").detected)
        assertEquals("9.0.0", byField.getValue("build.agp").configured)
        assertEquals("2.4.0", byField.getValue("build.kotlin").configured)
        assertEquals("99", byField.getValue("android.compileSdk").configured)
        assertEquals("36", byField.getValue("android.compileSdk").detected)
        assertEquals("1", byField.getValue("android.minSdk").configured)
        assertEquals("99", byField.getValue("android.targetSdk").configured)
        assertFalse(byField.containsKey("build.gradle"))
    }

    @Test
    fun `does not report mismatches for unknown detected facts`() = withTempDir { temp ->
        val target = temp.resolve("partial")
        Files.createDirectories(target)
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"Known\"\n")
        Files.writeString(
            target.resolve("build.gradle.kts"),
            """
            plugins {
                id("com.android.application") version "8.7.3"
            }
            """.trimIndent(),
        )
        val snapshot = ProjectInspector().inspect(target)
        val config = AcliConfiguration(
            version = 1,
            project = AcliProjectConfig(
                name = "Known",
                packageName = "com.example.known",
                applicationId = "com.example.known",
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.COMPOSE,
            ),
            build = AcliBuildConfig(gradle = "9.6.0", agp = "8.7.3", kotlin = "2.5.0", jdk = "21"),
            android = AcliAndroidConfig(compileSdk = 36),
            templates = AcliTemplatesConfig(),
            generation = AcliGenerationConfig(),
        )

        val mismatches = checker.compare(config, snapshot)

        // Gradle wrapper, Android SDK, language, UI, and Kotlin version are unknown in the snapshot,
        // so only facts that were actually detected are compared (and name/AGP match).
        assertTrue(mismatches.isEmpty(), "Expected no mismatches but was $mismatches")
        assertNotNull(snapshot)
    }

    private fun loadConfig(target: Path): AcliConfiguration {
        val result = loader.load(target)
        return (result as ConfigLoadResult.Valid).configuration
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-config-consistency-test-")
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
