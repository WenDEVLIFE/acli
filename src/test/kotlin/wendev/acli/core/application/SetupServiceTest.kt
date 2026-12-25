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

    @Test
    fun `adds each extended state management option to an existing project`() = withTempDir { temp ->
        for (expectation in STATE_EXPECTATIONS) {
            val target = newProject(temp.resolve(expectation.option.id))
            val selections = AcliStructureConfig(stateManagement = expectation.option)

            val result = service.execute(target, selections)

            assertEquals("applied", result.result, expectation.option.id)
            val source = target.resolve(
                "app/src/main/kotlin/com/example/demo/presentation/${expectation.className}.kt",
            )
            assertTrue(Files.isRegularFile(source), expectation.option.id)
            val content = Files.readString(source)
            assertContains(content, "package com.example.demo.presentation")
            assertContains(content, "message: String = \"Ready\"")
            assertContains(content, expectation.declaration)
            expectation.extraSymbol?.let { assertContains(content, it) }
            val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
            for (line in expectation.catalogLines) {
                assertContains(catalog, line, message = expectation.option.id)
            }
            val build = Files.readString(target.resolve("app/build.gradle.kts"))
            for (dependency in expectation.dependencies) {
                assertContains(build, dependency, message = expectation.option.id)
            }
            assertContains(
                Files.readString(target.resolve("acli.yaml")),
                "  stateManagement: ${expectation.option.id}",
            )
            assertEquals(selections, currentSelections(target))
        }
    }

    @Test
    fun `creates new projects with each state management option and reruns as no-op`() = withTempDir { temp ->
        for (expectation in STATE_EXPECTATIONS) {
            val packageName = "com.example.${expectation.option.id}"
            val target = temp.resolve("fresh-${expectation.option.id}")
            val spec = ProjectSpec(
                projectName = "Fresh ${expectation.option.id}",
                packageName = packageName,
                applicationId = packageName,
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.COMPOSE,
            )
            val selections = AcliStructureConfig(stateManagement = expectation.option)

            val result = service.execute(target, selections, createSpec = spec)

            assertEquals("applied", result.result, expectation.option.id)
            assertEquals("create", result.mode)
            val source = target.resolve(
                "app/src/main/kotlin/${packageName.replace('.', '/')}/presentation/${expectation.className}.kt",
            )
            assertTrue(Files.isRegularFile(source), expectation.option.id)
            assertContains(Files.readString(source), "package $packageName.presentation")
            val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
            for (line in expectation.catalogLines) {
                assertContains(catalog, line, message = expectation.option.id)
            }
            val build = Files.readString(target.resolve("app/build.gradle.kts"))
            for (dependency in expectation.dependencies) {
                assertContains(build, dependency, message = expectation.option.id)
            }
            assertContains(
                Files.readString(target.resolve("acli.yaml")),
                "  stateManagement: ${expectation.option.id}",
            )
            assertEquals(selections, currentSelections(target))

            val before = snapshotTree(target)
            val rerun = service.execute(target, selections)
            assertEquals("no-op", rerun.result, expectation.option.id)
            assertTrue(rerun.changes.isEmpty())
            assertEquals(before, snapshotTree(target))
        }
    }

    @Test
    fun `switches state management across extended options retaining shared dependencies`() = withTempDir { temp ->
        val target = newProject(temp)
        val sourceDir = target.resolve("app/src/main/kotlin/com/example/demo/presentation")
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        val buildFile = target.resolve("app/build.gradle.kts")

        fun apply(option: StateManagementOption) =
            service.execute(target, AcliStructureConfig(stateManagement = option))

        fun summary() = Triple(
            Files.readString(catalogFile),
            Files.readString(buildFile),
            Files.readString(target.resolve("acli.yaml")),
        )

        assertEquals("applied", apply(StateManagementOption.VIEWMODEL).result)
        assertTrue(Files.isRegularFile(sourceDir.resolve("AppViewModel.kt")))
        assertContains(summary().first, "lifecycle-viewmodel-ktx")
        assertContains(summary().first, "kotlinx-coroutines-android")
        assertContains(summary().second, "implementation(libs.lifecycle.viewmodel.ktx)")
        assertContains(summary().second, "implementation(libs.kotlinx.coroutines.android)")
        assertEquals("no-op", apply(StateManagementOption.VIEWMODEL).result)

        assertEquals("applied", apply(StateManagementOption.ORBIT).result)
        assertFalse(Files.exists(sourceDir.resolve("AppViewModel.kt")))
        assertTrue(Files.isRegularFile(sourceDir.resolve("AppOrbitViewModel.kt")))
        var catalog = summary().first
        assertContains(catalog, """orbit-viewmodel = { module = "org.orbit-mvi:orbit-viewmodel", version = "12.0.1" }""")
        assertContains(catalog, """orbit-compose = { module = "org.orbit-mvi:orbit-compose", version = "12.0.1" }""")
        assertEquals(1, Regex("(?m)^lifecycle-viewmodel-ktx\\s*=").findAll(catalog).count())
        assertEquals(1, Regex("(?m)^kotlinx-coroutines-android\\s*=").findAll(catalog).count())
        var build = summary().second
        assertContains(build, "implementation(libs.orbit.viewmodel)")
        assertContains(build, "implementation(libs.orbit.compose)")
        assertContains(build, "implementation(libs.lifecycle.viewmodel.ktx)")
        assertContains(build, "implementation(libs.kotlinx.coroutines.android)")
        assertContains(summary().third, "  stateManagement: orbit")
        assertEquals("no-op", apply(StateManagementOption.ORBIT).result)

        assertEquals("applied", apply(StateManagementOption.MOLECULE).result)
        assertFalse(Files.exists(sourceDir.resolve("AppOrbitViewModel.kt")))
        assertTrue(Files.isRegularFile(sourceDir.resolve("AppPresenter.kt")))
        catalog = summary().first
        assertFalse(catalog.contains("orbit-viewmodel"))
        assertFalse(catalog.contains("orbit-compose"))
        assertFalse(catalog.contains("lifecycle-viewmodel-ktx"))
        assertContains(catalog, """molecule-runtime = { module = "app.cash.molecule:molecule-runtime", version = "2.3.0" }""")
        assertContains(catalog, "kotlinx-coroutines-android")
        build = summary().second
        assertFalse(build.contains("libs.orbit."))
        assertFalse(build.contains("libs.lifecycle.viewmodel.ktx"))
        assertContains(build, "implementation(libs.molecule.runtime)")
        assertContains(build, "implementation(libs.kotlinx.coroutines.android)")
        assertContains(summary().third, "  stateManagement: molecule")
        assertEquals("no-op", apply(StateManagementOption.MOLECULE).result)

        assertEquals("applied", apply(StateManagementOption.BALLAST).result)
        assertFalse(Files.exists(sourceDir.resolve("AppPresenter.kt")))
        assertTrue(Files.isRegularFile(sourceDir.resolve("AppBallastViewModel.kt")))
        catalog = summary().first
        assertFalse(catalog.contains("molecule-runtime"))
        assertContains(catalog, """ballast-core = { module = "io.github.copper-leaf:ballast-core", version = "5.1.0" }""")
        assertContains(catalog, "lifecycle-viewmodel-ktx")
        assertContains(catalog, "kotlinx-coroutines-android")
        build = summary().second
        assertFalse(build.contains("libs.molecule.runtime"))
        assertContains(build, "implementation(libs.ballast.core)")
        assertContains(build, "implementation(libs.lifecycle.viewmodel.ktx)")
        assertContains(build, "implementation(libs.kotlinx.coroutines.android)")
        assertContains(summary().third, "  stateManagement: ballast")
        assertEquals("no-op", apply(StateManagementOption.BALLAST).result)

        assertEquals("applied", apply(StateManagementOption.NONE).result)
        assertFalse(Files.exists(sourceDir.resolve("AppBallastViewModel.kt")))
        catalog = summary().first
        assertFalse(catalog.contains("ballast-core"))
        assertFalse(catalog.contains("lifecycle-viewmodel-ktx"))
        assertFalse(catalog.contains("kotlinx-coroutines-android"))
        build = summary().second
        assertFalse(build.contains("libs.ballast.core"))
        assertFalse(build.contains("libs.lifecycle.viewmodel.ktx"))
        assertFalse(build.contains("libs.kotlinx.coroutines.android"))
        assertContains(summary().third, "  stateManagement: none")
        assertEquals("no-op", apply(StateManagementOption.NONE).result)
    }

    @Test
    fun `refuses to switch when a generated state scaffold was hand edited`() = withTempDir { temp ->
        val target = newProject(temp)
        service.execute(target, AcliStructureConfig(stateManagement = StateManagementOption.ORBIT))
        val scaffold = target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppOrbitViewModel.kt")
        Files.writeString(scaffold, Files.readString(scaffold) + "// hand-edited\n")
        val before = snapshotTree(target)

        val switchError = assertFailsWith<GenerationConflictException> {
            service.execute(target, AcliStructureConfig(stateManagement = StateManagementOption.MOLECULE))
        }
        assertContains(switchError.message.orEmpty(), "modified")
        assertEquals(before, snapshotTree(target))

        assertFailsWith<GenerationConflictException> {
            service.execute(target, AcliStructureConfig())
        }
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `refuses state options conflicting with existing catalog entries or build accessors`() = withTempDir { temp ->
        val aliasTarget = newProject(temp.resolve("alias"))
        val aliasCatalog = aliasTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            aliasCatalog,
            Files.readString(aliasCatalog).replace(
                "[plugins]",
                "orbit-viewmodel = { module = \"com.example:orbit-viewmodel\", version = \"1.0.0\" }\n\n[plugins]",
            ),
        )
        val aliasBefore = snapshotTree(aliasTarget)
        val aliasError = assertFailsWith<GenerationConflictException> {
            service.execute(aliasTarget, AcliStructureConfig(stateManagement = StateManagementOption.ORBIT))
        }
        assertContains(aliasError.message.orEmpty(), "orbit-viewmodel")
        assertEquals(aliasBefore, snapshotTree(aliasTarget))

        val coordinateTarget = newProject(temp.resolve("coordinate"))
        val coordinateCatalog = coordinateTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            coordinateCatalog,
            Files.readString(coordinateCatalog).replace(
                "[plugins]",
                "custom-molecule = { module = \"app.cash.molecule:molecule-runtime\", version = \"2.3.0\" }\n\n[plugins]",
            ),
        )
        val coordinateBefore = snapshotTree(coordinateTarget)
        val coordinateError = assertFailsWith<GenerationConflictException> {
            service.execute(coordinateTarget, AcliStructureConfig(stateManagement = StateManagementOption.MOLECULE))
        }
        assertContains(coordinateError.message.orEmpty(), "custom-molecule")
        assertEquals(coordinateBefore, snapshotTree(coordinateTarget))

        val sharedTarget = newProject(temp.resolve("shared"))
        val sharedCatalog = sharedTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            sharedCatalog,
            Files.readString(sharedCatalog).replace(
                "[plugins]",
                "kotlinx-coroutines-android = { module = \"com.example:coroutines\", version = \"1.0.0\" }\n\n[plugins]",
            ),
        )
        val sharedBefore = snapshotTree(sharedTarget)
        val sharedError = assertFailsWith<GenerationConflictException> {
            service.execute(sharedTarget, AcliStructureConfig(stateManagement = StateManagementOption.BALLAST))
        }
        assertContains(sharedError.message.orEmpty(), "kotlinx-coroutines-android")
        assertEquals(sharedBefore, snapshotTree(sharedTarget))

        val buildTarget = newProject(temp.resolve("build"))
        val buildFile = buildTarget.resolve("app/build.gradle.kts")
        Files.writeString(
            buildFile,
            Files.readString(buildFile).replace(
                "dependencies {",
                "dependencies {\n    implementation(libs.ballast.core)",
            ),
        )
        val buildBefore = snapshotTree(buildTarget)
        val buildError = assertFailsWith<GenerationConflictException> {
            service.execute(buildTarget, AcliStructureConfig(stateManagement = StateManagementOption.BALLAST))
        }
        assertContains(buildError.message.orEmpty(), "libs.ballast.core")
        assertEquals(buildBefore, snapshotTree(buildTarget))
    }

    @Test
    fun `rolls back a state management switch when validation fails`() = withTempDir { temp ->
        val target = newProject(temp)
        service.execute(target, AcliStructureConfig(stateManagement = StateManagementOption.VIEWMODEL))
        val before = snapshotTree(target)
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Simulated build failure",
        )

        val result = service.execute(
            target,
            AcliStructureConfig(stateManagement = StateManagementOption.ORBIT),
            validate = true,
        )

        assertEquals("rolled-back", result.result)
        assertTrue(result.rolledBack)
        assertEquals(BuildValidationStatus.FAILED, result.buildValidation?.status)
        assertEquals(before, snapshotTree(target))
        assertEquals(StateManagementOption.VIEWMODEL, currentSelections(target).stateManagement)
    }

    @Test
    fun `refuses molecule for Kotlin XML projects without writing`() = withTempDir { temp ->
        val xmlSpec = ProjectSpec(
            projectName = "Xml Demo",
            packageName = "com.example.xmldemo",
            applicationId = "com.example.xmldemo",
            language = ProjectLanguage.KOTLIN,
            ui = UiToolkit.XML,
        )
        val newTarget = temp.resolve("new-xml")
        val newError = assertFailsWith<SetupUnsupportedException> {
            service.execute(
                newTarget,
                AcliStructureConfig(stateManagement = StateManagementOption.MOLECULE),
                createSpec = xmlSpec,
            )
        }
        assertContains(newError.message.orEmpty(), "Compose")
        assertFalse(Files.exists(newTarget))

        val existing = temp.resolve("existing-xml")
        creator.create(CreateProjectRequest(existing, xmlSpec))
        initializer.initialize(InitProjectRequest(existing))
        val before = snapshotTree(existing)
        val existingError = assertFailsWith<SetupUnsupportedException> {
            service.execute(existing, AcliStructureConfig(stateManagement = StateManagementOption.MOLECULE))
        }
        assertContains(existingError.message.orEmpty(), "Compose")
        assertEquals(before, snapshotTree(existing))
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

    private data class StateExpectation(
        val option: StateManagementOption,
        val className: String,
        val declaration: String,
        val extraSymbol: String? = null,
        val catalogLines: List<String>,
        val dependencies: List<String>,
    )

    private companion object {
        val STATE_EXPECTATIONS = listOf(
            StateExpectation(
                option = StateManagementOption.VIEWMODEL,
                className = "AppViewModel",
                declaration = "class AppViewModel : ViewModel()",
                catalogLines = listOf(
                    """lifecycle-viewmodel-ktx = { module = "androidx.lifecycle:lifecycle-viewmodel-ktx", version = "2.9.4" }""",
                    """kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version = "1.10.2" }""",
                ),
                dependencies = listOf(
                    "implementation(libs.lifecycle.viewmodel.ktx)",
                    "implementation(libs.kotlinx.coroutines.android)",
                ),
            ),
            StateExpectation(
                option = StateManagementOption.ORBIT,
                className = "AppOrbitViewModel",
                declaration = "class AppOrbitViewModel : ViewModel(), OrbitContainerHost<AppState, AppState, Nothing>",
                extraSymbol = "fun updateMessage(message: String)",
                catalogLines = listOf(
                    """orbit-viewmodel = { module = "org.orbit-mvi:orbit-viewmodel", version = "12.0.1" }""",
                    """orbit-compose = { module = "org.orbit-mvi:orbit-compose", version = "12.0.1" }""",
                    """lifecycle-viewmodel-ktx = { module = "androidx.lifecycle:lifecycle-viewmodel-ktx", version = "2.9.4" }""",
                    """kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version = "1.10.2" }""",
                ),
                dependencies = listOf(
                    "implementation(libs.orbit.viewmodel)",
                    "implementation(libs.orbit.compose)",
                    "implementation(libs.lifecycle.viewmodel.ktx)",
                    "implementation(libs.kotlinx.coroutines.android)",
                ),
            ),
            StateExpectation(
                option = StateManagementOption.MOLECULE,
                className = "AppPresenter",
                declaration = "fun AppPresenter(): AppUiState",
                extraSymbol = "launchMolecule(mode = RecompositionMode.Immediate)",
                catalogLines = listOf(
                    """molecule-runtime = { module = "app.cash.molecule:molecule-runtime", version = "2.3.0" }""",
                    """kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version = "1.10.2" }""",
                ),
                dependencies = listOf(
                    "implementation(libs.molecule.runtime)",
                    "implementation(libs.kotlinx.coroutines.android)",
                ),
            ),
            StateExpectation(
                option = StateManagementOption.BALLAST,
                className = "AppBallastViewModel",
                declaration = "class AppBallastViewModel : AndroidViewModel<AppInput, Nothing, AppUiState>",
                extraSymbol = "fun updateMessage(message: String)",
                catalogLines = listOf(
                    """ballast-core = { module = "io.github.copper-leaf:ballast-core", version = "5.1.0" }""",
                    """lifecycle-viewmodel-ktx = { module = "androidx.lifecycle:lifecycle-viewmodel-ktx", version = "2.9.4" }""",
                    """kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version = "1.10.2" }""",
                ),
                dependencies = listOf(
                    "implementation(libs.ballast.core)",
                    "implementation(libs.lifecycle.viewmodel.ktx)",
                    "implementation(libs.kotlinx.coroutines.android)",
                ),
            ),
        )
    }
}
