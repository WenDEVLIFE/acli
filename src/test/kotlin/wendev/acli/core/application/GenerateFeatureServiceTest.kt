package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.InvalidGenerationInputException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.GenerationPlanBuilder
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import wendev.acli.engines.project.ProjectInspectionException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GenerateFeatureServiceTest {

    private val validator = FakeBuildValidator()
    private val service = GenerateFeatureService(
        ProjectInspector(),
        GenerationPlanBuilder(),
        GenerationPlanApplier(),
        validator,
    )
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `generates Compose screen deterministically for Kotlin project`() = withTempDir { temp ->
        val target = newProject(temp.resolve("one"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val other = newProject(temp.resolve("two"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val dryRun = service.generateScreen(target, "Home", null, dryRun = true, validate = false)

        assertTrue(dryRun.dryRun)
        assertFalse(dryRun.applied)
        assertEquals(
            listOf("create app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt: Add HomeScreen composable"),
            dryRun.plan.preview(),
        )
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))

        val result = service.generateScreen(target, "Home", null, dryRun = false, validate = false)
        val otherResult = service.generateScreen(other, "Home", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertEquals(1, result.plan.changes.size)
        val file = target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")
        assertTrue(Files.isRegularFile(file))
        val content = Files.readString(file)
        assertContains(content, "package com.example.demo.ui")
        assertContains(content, "@Composable")
        assertContains(content, "fun HomeScreen(modifier: Modifier = Modifier)")
        assertContains(content, "text = \"Home\"")
        assertEquals(content, Files.readString(other.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
        assertEquals(result.plan.preview(), otherResult.plan.preview())
    }

    @Test
    fun `generates screen for kotlin project with sources under src main java`() = withTempDir { temp ->
        val target = newProject(temp.resolve("java-layout"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val source = target.resolve("app/src/main/kotlin/com/example/demo/MainActivity.kt")
        val javaRootSource = target.resolve("app/src/main/java/com/example/demo/MainActivity.kt")
        Files.createDirectories(javaRootSource.parent)
        Files.move(source, javaRootSource)

        val result = service.generateScreen(target, "Home", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `generates XML layout and Activity for Kotlin project`() = withTempDir { temp ->
        val target = newProject(temp.resolve("kotlin-xml"), UiToolkit.XML, ProjectLanguage.KOTLIN)

        val result = service.generateScreen(target, "Settings", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertEquals(3, result.plan.changes.size)
        assertEquals(
            listOf(
                "create app/src/main/res/layout/settings.xml: Add settings layout",
                "create app/src/main/kotlin/com/example/demo/ui/SettingsActivity.kt: Add SettingsActivity",
                "update app/src/main/AndroidManifest.xml: Register SettingsActivity in AndroidManifest.xml",
            ),
            result.plan.preview(),
        )
        val layout = Files.readString(target.resolve("app/src/main/res/layout/settings.xml"))
        assertContains(layout, "android:text=\"Settings\"")
        val activity = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/ui/SettingsActivity.kt"))
        assertContains(activity, "package com.example.demo.ui")
        assertContains(activity, "import com.example.demo.R")
        assertContains(activity, "class SettingsActivity : AppCompatActivity()")
        assertContains(activity, "setContentView(R.layout.settings)")
        val manifest = Files.readString(target.resolve("app/src/main/AndroidManifest.xml"))
        assertContains(manifest, "android:name=\"com.example.demo.ui.SettingsActivity\"")
        assertContains(manifest, "android:exported=\"false\"")
        assertContains(manifest, "</application>")
        assertContains(manifest, "android:name=\".MainActivity\"")
    }

    @Test
    fun `generates Java XML screen with Java Activity`() = withTempDir { temp ->
        val target = newProject(temp.resolve("java-xml"), UiToolkit.XML, ProjectLanguage.JAVA)

        val result = service.generateScreen(target, "Profile", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        val activityFile = target.resolve("app/src/main/java/com/example/demo/ui/ProfileActivity.java")
        assertTrue(Files.isRegularFile(activityFile))
        val activity = Files.readString(activityFile)
        assertContains(activity, "package com.example.demo.ui;")
        assertContains(activity, "import com.example.demo.R;")
        assertContains(activity, "public class ProfileActivity extends AppCompatActivity")
        assertContains(activity, "setContentView(R.layout.profile);")
        assertContains(
            Files.readString(target.resolve("app/src/main/AndroidManifest.xml")),
            "android:name=\"com.example.demo.ui.ProfileActivity\"",
        )
    }

    @Test
    fun `supports package override while keeping namespace R import`() = withTempDir { temp ->
        val target = newProject(temp.resolve("override"), UiToolkit.XML, ProjectLanguage.KOTLIN)

        val result = service.generateScreen(target, "Details", "com.custom.app", dryRun = false, validate = false)

        assertTrue(result.applied)
        val activityFile = target.resolve("app/src/main/kotlin/com/custom/app/ui/DetailsActivity.kt")
        assertTrue(Files.isRegularFile(activityFile))
        val activity = Files.readString(activityFile)
        assertContains(activity, "package com.custom.app.ui")
        assertContains(activity, "import com.example.demo.R")
        assertContains(activity, "setContentView(R.layout.details)")
        assertContains(
            Files.readString(target.resolve("app/src/main/AndroidManifest.xml")),
            "android:name=\"com.custom.app.ui.DetailsActivity\"",
        )
    }

    @Test
    fun `dry run writes nothing and does not validate`() = withTempDir { temp ->
        val target = newProject(temp.resolve("dry"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        validator.calls = 0

        val result = service.generateScreen(target, "Home", null, dryRun = true, validate = true)

        assertTrue(result.dryRun)
        assertFalse(result.applied)
        assertEquals(0, validator.calls)
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `rejects conflicts invalid input and unsupported targets`() = withTempDir { temp ->
        val target = newProject(temp.resolve("conflicts"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        service.generateScreen(target, "Home", null, dryRun = false, validate = false)

        assertConflict("already exists") {
            service.generateScreen(target, "Home", null, dryRun = false, validate = false)
        }
        assertFailsWith<InvalidGenerationInputException> {
            service.generateScreen(target, "bad-name", null, dryRun = false, validate = false)
        }
        assertFailsWith<InvalidProjectRequestException> {
            service.generateScreen(target, "Home", "bad package", dryRun = false, validate = false)
        }
        assertFailsWith<ProjectInspectionException> {
            service.generateScreen(temp.resolve("missing"), "Home", null, dryRun = false, validate = false)
        }

        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")
        assertFailsWith<UnsupportedProjectException> {
            service.generateScreen(nonAndroid, "Home", null, dryRun = false, validate = false)
        }

        val xmlTarget = newProject(temp.resolve("xml-missing-manifest"), UiToolkit.XML, ProjectLanguage.KOTLIN)
        Files.delete(xmlTarget.resolve("app/src/main/AndroidManifest.xml"))
        assertConflict("File not found: app/src/main/AndroidManifest.xml") {
            service.generateScreen(xmlTarget, "Settings", null, dryRun = false, validate = false)
        }

        val invalidConfig = newProject(temp.resolve("bad-config"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        Files.writeString(invalidConfig.resolve("acli.yaml"), "version: 99\n")
        assertConflict("acli.yaml is invalid") {
            service.generateScreen(invalidConfig, "Home", null, dryRun = false, validate = false)
        }

        val javaCompose = temp.resolve("java-compose")
        Files.createDirectories(javaCompose.resolve("src/main/java/com/example/mix"))
        Files.writeString(javaCompose.resolve("settings.gradle.kts"), "rootProject.name = \"mix\"\n")
        Files.writeString(
            javaCompose.resolve("build.gradle.kts"),
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            android {
                namespace = "com.example.mix"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.mix"
                    minSdk = 24
                    targetSdk = 36
                }
                buildFeatures {
                    compose = true
                }
            }
            """.trimIndent(),
        )
        Files.writeString(javaCompose.resolve("src/main/java/com/example/mix/Main.java"), "package com.example.mix;\n")
        val error = assertFailsWith<InvalidGenerationInputException> {
            service.generateScreen(javaCompose, "Home", null, dryRun = false, validate = false)
        }
        assertContains(error.message.orEmpty(), "not supported")
    }

    @Test
    fun `validation failure rolls back generated files`() = withTempDir { temp ->
        val target = newProject(temp.resolve("failed"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Gradle wrapper exited with code 1",
        )
        validator.calls = 0

        val result = service.generateScreen(target, "Home", null, dryRun = false, validate = true)

        assertFalse(result.applied)
        assertTrue(result.rolledBack)
        assertNotNull(result.buildValidation)
        assertEquals(BuildValidationStatus.FAILED, result.buildValidation.status)
        assertEquals(1, validator.calls)
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
    }

    @Test
    fun `validation passes or is not run keeps generated files`() = withTempDir { temp ->
        val passedTarget = newProject(temp.resolve("passed"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        validator.result = BuildValidationResult.passed(listOf("gradlew.bat", "assembleDebug"))
        validator.calls = 0
        val passed = service.generateScreen(passedTarget, "Home", null, dryRun = false, validate = true)
        assertTrue(passed.applied)
        assertFalse(passed.rolledBack)
        assertEquals(BuildValidationStatus.PASSED, passed.buildValidation?.status)
        assertTrue(Files.isRegularFile(passedTarget.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))

        val notRunTarget = newProject(temp.resolve("not-run"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        validator.result = BuildValidationResult.notRun("Android SDK is not configured")
        validator.calls = 0
        val notRun = service.generateScreen(notRunTarget, "Home", null, dryRun = false, validate = true)
        assertTrue(notRun.applied)
        assertFalse(notRun.rolledBack)
        assertEquals(BuildValidationStatus.NOT_RUN, notRun.buildValidation?.status)
        assertTrue(Files.isRegularFile(notRunTarget.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))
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

    private fun assertConflict(expectedMessagePart: String, block: () -> Unit) {
        val error = assertFailsWith<GenerationConflictException> { block() }
        assertContains(error.message.orEmpty(), expectedMessagePart)
    }

    private class FakeBuildValidator : BuildValidator {
        var result: BuildValidationResult = BuildValidationResult.passed(emptyList())
        var calls = 0

        override fun validate(targetDirectory: Path): BuildValidationResult {
            calls++
            return result
        }
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-generate-service-test-")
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
