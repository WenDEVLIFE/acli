package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetupServiceTest {

    private val inspector = ProjectInspector()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation is not used in setup tests") },
    )
    private val initializer = InitProjectService(inspector, ProjectFileWriter())
    private val validator = FakeBuildValidator()
    private val service = SetupService(inspector = inspector, buildValidator = validator)

    @Test
    fun `reconfigures existing project with shared KSP and safe switch removals`() = withTempDir { temp ->
        val target = newProject(temp)
        val targetSelections = AcliStructureConfig(database = DatabaseOption.ROOM, di = DiOption.HILT)

        val dryRun = service.execute(target, targetSelections, dryRun = true)

        assertEquals("dry-run", dryRun.result)
        assertTrue(dryRun.changes.isNotEmpty())
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertEquals(AcliStructureConfig(), currentSelections(target))

        val applied = service.execute(target, targetSelections)

        assertEquals("applied", applied.result)
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/AppApplication.kt")))
        assertContains(
            Files.readString(target.resolve("app/src/main/AndroidManifest.xml")),
            "android:name=\"com.example.demo.AppApplication\"",
        )
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertEquals(1, Regex("""(?m)^ksp\s*=""").findAll(catalog).count())
        assertEquals(1, Regex("""(?m)^hilt\s*=""").findAll(catalog).count())
        assertEquals(targetSelections, currentSelections(target))

        val rerun = service.execute(target, targetSelections)
        assertEquals("no-op", rerun.result)
        assertTrue(rerun.changes.isEmpty())

        val switched = service.execute(target, targetSelections.copy(database = DatabaseOption.DATASTORE))

        assertEquals("applied", switched.result)
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/local/UserPreferences.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/AppApplication.kt")))
        val switchedCatalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertFalse(switchedCatalog.contains("room-runtime"))
        assertEquals(1, Regex("""(?m)^ksp\s*=""").findAll(switchedCatalog).count())
        assertEquals(
            targetSelections.copy(database = DatabaseOption.DATASTORE),
            currentSelections(target),
        )
    }

    @Test
    fun `adds and removes ViewModel state management`() = withTempDir { temp ->
        val target = newProject(temp)
        val withViewModel = AcliStructureConfig(stateManagement = StateManagementOption.VIEWMODEL)

        val added = service.execute(target, withViewModel)

        assertEquals("applied", added.result)
        val source = target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppViewModel.kt")
        assertTrue(Files.isRegularFile(source))
        assertContains(Files.readString(source), "class AppViewModel : ViewModel()")
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, "lifecycle-viewmodel-ktx")
        assertContains(catalog, "kotlinx-coroutines-android")
        assertContains(Files.readString(target.resolve("app/build.gradle.kts")), "libs.lifecycle.viewmodel.ktx")

        val removed = service.execute(target, AcliStructureConfig())

        assertEquals("applied", removed.result)
        assertFalse(Files.exists(source))
        val removedCatalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertFalse(removedCatalog.contains("lifecycle-viewmodel-ktx"))
        assertFalse(removedCatalog.contains("kotlinx-coroutines-android"))
    }

    @Test
    fun `rolls back existing project changes when build validation fails`() = withTempDir { temp ->
        val target = newProject(temp)
        val before = snapshotTree(target)
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Gradle wrapper exited with code 1",
        )

        val result = service.execute(
            target,
            AcliStructureConfig(database = DatabaseOption.ROOM),
            validate = true,
        )

        assertEquals("rolled-back", result.result)
        assertTrue(result.rolledBack)
        assertEquals(BuildValidationStatus.FAILED, result.buildValidation?.status)
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `refuses unsafe targets Java projects outdated schema and hand edited generated files`() = withTempDir { temp ->
        val nonAndroid = temp.resolve("not-android")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("readme.txt"), "hello\n")
        val nonAndroidError = assertFailsWith<SetupConflictException> {
            service.inspectTarget(nonAndroid)
        }
        assertContains(nonAndroidError.message.orEmpty(), "not a native Android project")

        val javaTarget = temp.resolve("java-demo")
        creator.create(
            CreateProjectRequest(
                javaTarget,
                ProjectSpec(
                    projectName = "Java Demo",
                    packageName = "com.example.javad",
                    applicationId = "com.example.javad",
                    language = ProjectLanguage.JAVA,
                    ui = UiToolkit.XML,
                ),
            ),
        )
        initializer.initialize(InitProjectRequest(javaTarget))
        val javaState = service.inspectTarget(javaTarget) as SetupTargetState.ExistingAndroid
        assertEquals(ProjectLanguage.JAVA, javaState.language)
        assertFailsWith<SetupUnsupportedException> {
            service.execute(javaTarget, AcliStructureConfig(), null)
        }

        val outdated = newProject(temp.resolve("outdated"))
        Files.writeString(
            outdated.resolve("acli.yaml"),
            """
            version: 2
            project:
              name: "Demo App"
              package: "com.example.demo"
              namespace: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose
            """.trimIndent() + "\n",
        )
        val outdatedError = assertFailsWith<SetupConflictException> { service.inspectTarget(outdated) }
        assertContains(outdatedError.message.orEmpty(), "acli migrate")

        val edited = newProject(temp.resolve("edited"))
        service.execute(edited, AcliStructureConfig(database = DatabaseOption.ROOM))
        Files.writeString(
            edited.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt"),
            "// hand-edited\n",
        )
        val before = snapshotTree(edited)
        assertFailsWith<GenerationConflictException> {
            service.execute(edited, AcliStructureConfig(database = DatabaseOption.DATASTORE))
        }
        assertEquals(before, snapshotTree(edited))
    }

    @Test
    fun `creates new project with selections and schema v3 config and cleans up on failed validation`() = withTempDir { temp ->
        val spec = ProjectSpec(
            projectName = "Fresh Setup",
            packageName = "com.example.fresh",
            applicationId = "com.example.fresh",
            language = ProjectLanguage.KOTLIN,
            ui = UiToolkit.COMPOSE,
        )
        val target = temp.resolve("fresh")
        val selections = AcliStructureConfig(
            database = DatabaseOption.DATASTORE,
            stateManagement = StateManagementOption.VIEWMODEL,
        )

        val dryRun = service.execute(target, selections, createSpec = spec, dryRun = true)
        assertEquals("create", dryRun.mode)
        assertEquals("dry-run", dryRun.result)
        assertFalse(Files.exists(target))

        val applied = service.execute(target, selections, createSpec = spec)
        assertEquals("create", applied.mode)
        assertEquals("applied", applied.result)
        assertTrue(Files.isRegularFile(target.resolve("acli.yaml")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/fresh/data/local/UserPreferences.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/fresh/presentation/AppViewModel.kt")))
        assertEquals(selections, currentSelections(target))

        val failedTarget = temp.resolve("fresh-failed")
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Simulated build failure",
        )
        val failed = service.execute(failedTarget, AcliStructureConfig(), createSpec = spec, validate = true)
        assertEquals("rolled-back", failed.result)
        assertFalse(Files.exists(failedTarget.resolve("acli.yaml")))
        assertFalse(Files.exists(failedTarget.resolve("settings.gradle.kts")))
    }

    private fun newProject(temp: Path): Path {
        val target = temp.resolve("demo")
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
        initializer.initialize(InitProjectRequest(target))
        return target
    }

    private fun currentSelections(target: Path): AcliStructureConfig {
        val loaded = loader.loadFile(target.resolve("acli.yaml"))
        val config = (loaded as ConfigLoadResult.Valid).configuration
        return config.structure ?: AcliStructureConfig()
    }

    private val loader = AcliConfigLoader()

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    val relative = root.relativize(file).toString().replace('\\', '/')
                    relative to Files.readAllBytes(file).joinToString("") { "%02x".format(it) }
                }
        }

    private class FakeBuildValidator : BuildValidator {
        var result: BuildValidationResult = BuildValidationResult.passed(emptyList())
        override fun validate(targetDirectory: Path): BuildValidationResult = result
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-setup-service-test-")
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
