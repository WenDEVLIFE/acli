package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.NetworkingOption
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

    @Test
    fun `adds Firebase backend to existing projects with scaffolds catalog build edits and guidance`() = withTempDir { temp ->
        val target = newProject(temp)
        val baselineConfig = Files.readString(target.resolve("acli.yaml"))
        assertContains(baselineConfig, "version: 4")
        assertContains(baselineConfig, "  backend: none")

        val result = service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE))

        assertEquals("applied", result.result)
        val backendDir = target.resolve("app/src/main/kotlin/com/example/demo/data/backend")
        val provider = backendDir.resolve("FirebaseProvider.kt")
        val repository = backendDir.resolve("FirebaseSampleRepository.kt")
        assertTrue(Files.isRegularFile(provider))
        assertTrue(Files.isRegularFile(repository))
        val providerContent = Files.readString(provider)
        assertContains(providerContent, "package com.example.demo.data.backend")
        assertContains(providerContent, "object FirebaseProvider")
        assertContains(providerContent, "fun auth(): FirebaseAuth = FirebaseAuth.getInstance()")
        assertContains(providerContent, "fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance()")
        val repositoryContent = Files.readString(repository)
        assertContains(repositoryContent, "class FirebaseSampleRepository(")
        assertContains(repositoryContent, "fun observeSample(id: String): Flow<DocumentSnapshot>")
        assertContains(repositoryContent, """firestore.collection("sample_items").document(id).snapshots()""")
        assertContains(repositoryContent, "fun currentUserId(): String? = auth.currentUser?.uid")

        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, """firebase-bom = { module = "com.google.firebase:firebase-bom", version = "35.3.0" }""")
        assertContains(catalog, """firebase-auth = { module = "com.google.firebase:firebase-auth" }""")
        assertContains(catalog, """firebase-firestore = { module = "com.google.firebase:firebase-firestore" }""")
        assertContains(catalog, """google-services = { id = "com.google.gms.google-services", version = "4.6.0" }""")
        assertFalse(catalog.contains("firebase-auth = { module = \"com.google.firebase:firebase-auth\", version"))
        assertFalse(catalog.contains("firebase-auth-ktx"))
        assertFalse(catalog.contains("firebase-firestore-ktx"))

        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy")
        assertContains(build, "    alias(libs.plugins.google.services)")
        assertContains(
            build,
            "googleServices {\n    missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN\n}",
        )
        assertContains(build, "implementation(platform(libs.firebase.bom))")
        assertContains(build, "implementation(libs.firebase.auth)")
        assertContains(build, "implementation(libs.firebase.firestore)")
        assertFalse(build.contains("google-services.json"))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: firebase")

        assertTrue(result.guidance.any { it.contains("app/google-services.json") })
        assertFalse(Files.exists(target.resolve("app/google-services.json")))
        assertEquals(BackendOption.FIREBASE, currentSelections(target).backend)

        val before = snapshotTree(target)
        val rerun = service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE))
        assertEquals("no-op", rerun.result)
        assertTrue(rerun.changes.isEmpty())
        assertEquals(before, snapshotTree(target))
        assertTrue(rerun.guidance.any { it.contains("app/google-services.json") })

        Files.writeString(target.resolve("app/google-services.json"), "user-supplied placeholder\n")
        val withConfig = service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE))
        assertEquals("no-op", withConfig.result)
        assertTrue(withConfig.guidance.isEmpty())
    }

    @Test
    fun `adds Supabase backend with zero-secret configuration and value-free guidance`() = withTempDir { temp ->
        val target = newProject(temp)
        val result = service.execute(target, AcliStructureConfig(backend = BackendOption.SUPABASE))

        assertEquals("applied", result.result)
        val backendDir = target.resolve("app/src/main/kotlin/com/example/demo/data/backend")
        val provider = backendDir.resolve("SupabaseProvider.kt")
        val repository = backendDir.resolve("SupabaseSampleRepository.kt")
        assertTrue(Files.isRegularFile(provider))
        assertTrue(Files.isRegularFile(repository))
        val providerContent = Files.readString(provider)
        assertContains(providerContent, "package com.example.demo.data.backend")
        assertContains(providerContent, "import com.example.demo.BuildConfig")
        assertContains(providerContent, "class SupabaseProvider(")
        assertContains(providerContent, "url: String = BuildConfig.SUPABASE_URL")
        assertContains(providerContent, "key: String = BuildConfig.SUPABASE_ANON_KEY")
        assertContains(providerContent, "val client: SupabaseClient = createSupabaseClient(url, key) {")
        assertContains(providerContent, "install(Auth)")
        assertContains(providerContent, "install(Postgrest)")
        val repositoryContent = Files.readString(repository)
        assertContains(repositoryContent, "@Serializable")
        assertContains(repositoryContent, "data class SampleItem(")
        assertContains(repositoryContent, "val id: Long? = null")
        assertContains(repositoryContent, "val name: String = \"\"")
        assertContains(repositoryContent, "class SupabaseSampleRepository(private val client: SupabaseClient)")
        assertContains(repositoryContent, """client.postgrest.from("sample_items").select().decodeList<SampleItem>()""")

        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, """supabase-bom = { module = "io.github.jan-tennert.supabase:bom", version = "3.8.0" }""")
        assertContains(catalog, """supabase-auth = { module = "io.github.jan-tennert.supabase:auth-kt" }""")
        assertContains(catalog, """supabase-postgrest = { module = "io.github.jan-tennert.supabase:postgrest-kt" }""")
        assertContains(catalog, """desugar-jdk-libs = { module = "com.android.tools:desugar_jdk_libs", version = "2.1.5" }""")
        assertContains(catalog, """ktor-client-okhttp = { module = "io.ktor:ktor-client-okhttp", version = "3.5.4" }""")
        assertContains(
            catalog,
            """kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version = "2.4.10" }""",
        )

        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "import java.util.Properties")
        assertContains(build, "    alias(libs.plugins.kotlin.serialization)")
        assertContains(build, "fun localProperty(name: String): String {")
        assertContains(build, "val file = rootProject.file(\"local.properties\")")
        assertContains(build, "buildConfigField(\"String\", \"SUPABASE_URL\", \"\\\"\${localProperty(\"supabase.url\")}\\\"\")")
        assertContains(build, "buildConfigField(\"String\", \"SUPABASE_ANON_KEY\", \"\\\"\${localProperty(\"supabase.anonKey\")}\\\"\")")
        assertContains(build, "    buildFeatures {\n        compose = true\n        buildConfig = true\n    }")
        assertContains(build, "        isCoreLibraryDesugaringEnabled = true")
        assertContains(build, "implementation(platform(libs.supabase.bom))")
        assertContains(build, "implementation(libs.supabase.auth)")
        assertContains(build, "implementation(libs.supabase.postgrest)")
        assertContains(build, "implementation(libs.ktor.client.okhttp)")
        assertContains(build, "coreLibraryDesugaring(libs.desugar.jdk.libs)")
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: supabase")

        assertTrue(result.guidance.single().contains("supabase.url"))
        assertTrue(result.guidance.single().contains("supabase.anonKey"))
        assertTrue(result.guidance.single().contains("local.properties"))
        assertFalse(Files.exists(target.resolve("local.properties")))

        val sentinel = "SENTINEL-SECRET-VALUE-123"
        val partialProperties = "supabase.url=https://$sentinel.invalid\n"
        Files.writeString(target.resolve("local.properties"), partialProperties)
        val partial = service.execute(target, AcliStructureConfig(backend = BackendOption.SUPABASE))
        assertEquals("no-op", partial.result)
        assertTrue(partial.guidance.single().contains("supabase.anonKey"))
        assertFalse(partial.guidance.single().contains("supabase.url"))
        assertFalse(partial.guidance.joinToString("\n").contains(sentinel))
        assertEquals(partialProperties, Files.readString(target.resolve("local.properties")))

        val completeProperties = "supabase.url=https://example.supabase.co\nsupabase.anonKey=$sentinel\n"
        Files.writeString(target.resolve("local.properties"), completeProperties)
        val complete = service.execute(target, AcliStructureConfig(backend = BackendOption.SUPABASE))
        assertEquals("no-op", complete.result)
        assertTrue(complete.guidance.isEmpty())
        assertEquals(completeProperties, Files.readString(target.resolve("local.properties")))
        assertFalse(Files.readString(target.resolve("acli.yaml")).contains(sentinel))
        assertFalse(Files.readString(target.resolve("app/build.gradle.kts")).contains(sentinel))
    }

    @Test
    fun `creates new projects with backend selections and guidance`() = withTempDir { temp ->
        for ((option, scaffold) in listOf(
            BackendOption.FIREBASE to "FirebaseProvider.kt",
            BackendOption.SUPABASE to "SupabaseProvider.kt",
        )) {
            val packageName = "com.example.${option.id}backend"
            val target = temp.resolve("fresh-${option.id}")
            val spec = ProjectSpec(
                projectName = "Fresh ${option.id}",
                packageName = packageName,
                applicationId = packageName,
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.COMPOSE,
            )
            val selections = AcliStructureConfig(backend = option)

            val result = service.execute(target, selections, createSpec = spec)

            assertEquals("applied", result.result, option.id)
            assertTrue(
                Files.isRegularFile(
                    target.resolve("app/src/main/kotlin/${packageName.replace('.', '/')}/data/backend/$scaffold"),
                ),
                option.id,
            )
            assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: ${option.id}")
            assertEquals(selections, currentSelections(target))
            assertTrue(result.guidance.isNotEmpty(), option.id)
            assertFalse(Files.exists(target.resolve("local.properties")))
            assertFalse(Files.exists(target.resolve("app/google-services.json")))

            val before = snapshotTree(target)
            val rerun = service.execute(target, selections)
            assertEquals("no-op", rerun.result, option.id)
            assertTrue(rerun.changes.isEmpty(), option.id)
            assertEquals(before, snapshotTree(target))
        }
    }

    @Test
    fun `allows backend options on Kotlin XML projects and creates or restores build script blocks`() = withTempDir { temp ->
        val xmlSpec = ProjectSpec(
            projectName = "Xml Demo",
            packageName = "com.example.xmldemo",
            applicationId = "com.example.xmldemo",
            language = ProjectLanguage.KOTLIN,
            ui = UiToolkit.XML,
        )
        val target = temp.resolve("xml-backend")
        creator.create(CreateProjectRequest(target, xmlSpec))
        initializer.initialize(InitProjectRequest(target))
        val buildFile = target.resolve("app/build.gradle.kts")
        val baselineBuild = Files.readString(buildFile)
        assertFalse(baselineBuild.contains("buildFeatures"))

        val supabase = AcliStructureConfig(backend = BackendOption.SUPABASE)
        val result = service.execute(target, supabase)

        assertEquals("applied", result.result)
        val build = Files.readString(buildFile)
        assertContains(build, "    buildFeatures {\n        buildConfig = true\n    }")
        assertFalse(build.contains("compose = true"))
        assertContains(build, "isCoreLibraryDesugaringEnabled = true")
        assertContains(build, "import java.util.Properties")
        val backendDir = target.resolve("app/src/main/kotlin/com/example/xmldemo/data/backend")
        assertTrue(Files.isRegularFile(backendDir.resolve("SupabaseProvider.kt")))
        assertTrue(Files.isRegularFile(backendDir.resolve("SupabaseSampleRepository.kt")))
        assertEquals(supabase, currentSelections(target))

        assertEquals("applied", service.execute(target, AcliStructureConfig()).result)
        assertEquals(baselineBuild, Files.readString(buildFile))
        assertFalse(Files.exists(backendDir.resolve("SupabaseProvider.kt")))

        val firebase = AcliStructureConfig(backend = BackendOption.FIREBASE)
        assertEquals("applied", service.execute(target, firebase).result)
        val firebaseBuild = Files.readString(buildFile)
        assertContains(
            firebaseBuild,
            "googleServices {\n    missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN\n}",
        )
        assertTrue(Files.isRegularFile(backendDir.resolve("FirebaseProvider.kt")))
        assertEquals(firebase, currentSelections(target))

        assertEquals("applied", service.execute(target, AcliStructureConfig()).result)
        assertEquals(baselineBuild, Files.readString(buildFile))
        assertFalse(Files.exists(backendDir.resolve("FirebaseProvider.kt")))
        assertFalse(Files.exists(backendDir.resolve("SupabaseProvider.kt")))
    }

    @Test
    fun `switches backend providers removing exclusive artifacts and retaining shared Ktor`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        val baselineBuild = Files.readString(buildFile)
        val baselineCatalog = Files.readString(catalogFile)
        val backendDir = target.resolve("app/src/main/kotlin/com/example/demo/data/backend")

        fun apply(selections: AcliStructureConfig) = service.execute(target, selections)

        val firebase = AcliStructureConfig(backend = BackendOption.FIREBASE)
        assertEquals("applied", apply(firebase).result)
        assertEquals("applied", apply(AcliStructureConfig(backend = BackendOption.SUPABASE)).result)
        assertFalse(Files.exists(backendDir.resolve("FirebaseProvider.kt")))
        assertFalse(Files.exists(backendDir.resolve("FirebaseSampleRepository.kt")))
        assertTrue(Files.isRegularFile(backendDir.resolve("SupabaseProvider.kt")))
        var catalog = Files.readString(catalogFile)
        var build = Files.readString(buildFile)
        assertFalse(catalog.contains("firebase"))
        assertFalse(catalog.contains("google-services"))
        assertFalse(build.contains("googleServices"))
        assertFalse(build.contains("MissingGoogleServicesStrategy"))
        assertFalse(build.contains("alias(libs.plugins.google.services)"))
        assertFalse(build.contains("libs.firebase"))
        assertContains(catalog, "supabase-bom")
        assertContains(catalog, "ktor-client-okhttp")
        assertContains(build, "localProperty")

        assertEquals("applied", apply(AcliStructureConfig(backend = BackendOption.NONE)).result)
        assertFalse(Files.exists(backendDir.resolve("SupabaseProvider.kt")))
        assertFalse(Files.exists(backendDir.resolve("SupabaseSampleRepository.kt")))
        assertEquals(baselineBuild, Files.readString(buildFile))
        assertEquals(baselineCatalog, Files.readString(catalogFile))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: none")

        val shared = AcliStructureConfig(networking = NetworkingOption.KTOR, backend = BackendOption.SUPABASE)
        assertEquals("applied", apply(shared).result)
        catalog = Files.readString(catalogFile)
        build = Files.readString(buildFile)
        assertEquals(1, Regex("""(?m)^ktor-client-okhttp\s*=""").findAll(catalog).count())
        assertEquals(1, Regex("""(?m)^\s*implementation\(libs\.ktor\.client\.okhttp\)$""").findAll(build).count())
        assertContains(catalog, "ktor-client-core")
        assertContains(build, "implementation(libs.ktor.client.core)")
        assertContains(build, "alias(libs.plugins.kotlin.serialization)")
        assertContains(build, "buildConfig = true")

        assertEquals("applied", apply(shared.copy(networking = NetworkingOption.NONE)).result)
        catalog = Files.readString(catalogFile)
        build = Files.readString(buildFile)
        assertContains(catalog, "ktor-client-okhttp")
        assertFalse(catalog.contains("ktor-client-core"))
        assertContains(build, "implementation(libs.ktor.client.okhttp)")
        assertFalse(build.contains("libs.ktor.client.core"))
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/remote/HttpClientFactory.kt")))

        assertEquals("applied", apply(shared).result)
        catalog = Files.readString(catalogFile)
        assertEquals(1, Regex("""(?m)^ktor-client-okhttp\s*=""").findAll(catalog).count())
        assertEquals(1, Regex("""(?m)^\s*implementation\(libs\.ktor\.client\.okhttp\)$""").findAll(Files.readString(buildFile)).count())
        assertContains(catalog, "ktor-client-core")

        val ktorOnly = AcliStructureConfig(networking = NetworkingOption.KTOR)
        assertEquals("applied", apply(ktorOnly).result)
        catalog = Files.readString(catalogFile)
        build = Files.readString(buildFile)
        assertFalse(catalog.contains("supabase"))
        assertFalse(catalog.contains("kotlin-serialization"))
        assertFalse(build.contains("localProperty"))
        assertFalse(build.contains("isCoreLibraryDesugaringEnabled"))
        assertContains(catalog, "ktor-client-okhttp")
        assertEquals(1, Regex("""(?m)^ktor-client-okhttp\s*=""").findAll(catalog).count())
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/remote/HttpClientFactory.kt")))

        assertEquals("applied", apply(AcliStructureConfig()).result)
        assertEquals(baselineBuild, Files.readString(buildFile))
        assertEquals(baselineCatalog, Files.readString(catalogFile))
    }

    @Test
    fun `refuses backend conflicts and hand edited generated output without writing`() = withTempDir { temp ->
        val firebase = AcliStructureConfig(backend = BackendOption.FIREBASE)
        val supabase = AcliStructureConfig(backend = BackendOption.SUPABASE)

        val edited = newProject(temp.resolve("edited"))
        service.execute(edited, firebase)
        val provider = edited.resolve("app/src/main/kotlin/com/example/demo/data/backend/FirebaseProvider.kt")
        Files.writeString(provider, Files.readString(provider) + "// hand-edited\n")
        val editedBefore = snapshotTree(edited)
        val switchError = assertFailsWith<GenerationConflictException> { service.execute(edited, supabase) }
        assertContains(switchError.message.orEmpty(), "modified")
        assertEquals(editedBefore, snapshotTree(edited))
        assertFailsWith<GenerationConflictException> { service.execute(edited, AcliStructureConfig()) }
        assertEquals(editedBefore, snapshotTree(edited))

        val scriptEdited = newProject(temp.resolve("script-edited"))
        service.execute(scriptEdited, firebase)
        val scriptFile = scriptEdited.resolve("app/build.gradle.kts")
        Files.writeString(
            scriptFile,
            Files.readString(scriptFile).replace(
                "MissingGoogleServicesStrategy.WARN",
                "MissingGoogleServicesStrategy.ERROR",
            ),
        )
        val scriptBefore = snapshotTree(scriptEdited)
        val scriptError = assertFailsWith<GenerationConflictException> { service.execute(scriptEdited, AcliStructureConfig()) }
        assertContains(scriptError.message.orEmpty(), "modified")
        assertEquals(scriptBefore, snapshotTree(scriptEdited))

        val helperEdited = newProject(temp.resolve("helper-edited"))
        service.execute(helperEdited, supabase)
        val helperFile = helperEdited.resolve("app/build.gradle.kts")
        Files.writeString(
            helperFile,
            Files.readString(helperFile).replace(
                "rootProject.file(\"local.properties\")",
                "file(\"local.properties\")",
            ),
        )
        val helperBefore = snapshotTree(helperEdited)
        val helperError = assertFailsWith<GenerationConflictException> { service.execute(helperEdited, AcliStructureConfig()) }
        assertContains(helperError.message.orEmpty(), "modified")
        assertEquals(helperBefore, snapshotTree(helperEdited))

        val aliasTarget = newProject(temp.resolve("alias"))
        val aliasCatalog = aliasTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            aliasCatalog,
            Files.readString(aliasCatalog).replace(
                "[plugins]",
                "firebase-bom = { module = \"com.example:firebase-bom\", version = \"1.0.0\" }\n\n[plugins]",
            ),
        )
        val aliasBefore = snapshotTree(aliasTarget)
        val aliasError = assertFailsWith<GenerationConflictException> { service.execute(aliasTarget, firebase) }
        assertContains(aliasError.message.orEmpty(), "firebase-bom")
        assertEquals(aliasBefore, snapshotTree(aliasTarget))

        val coordinateTarget = newProject(temp.resolve("coordinate"))
        val coordinateCatalog = coordinateTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            coordinateCatalog,
            Files.readString(coordinateCatalog).replace(
                "[plugins]",
                "custom-auth = { module = \"com.google.firebase:firebase-auth\" }\n\n[plugins]",
            ),
        )
        val coordinateBefore = snapshotTree(coordinateTarget)
        val coordinateError = assertFailsWith<GenerationConflictException> { service.execute(coordinateTarget, firebase) }
        assertContains(coordinateError.message.orEmpty(), "custom-auth")
        assertEquals(coordinateBefore, snapshotTree(coordinateTarget))

        val versionTarget = newProject(temp.resolve("version"))
        val versionCatalog = versionTarget.resolve("gradle/libs.versions.toml")
        Files.writeString(
            versionCatalog,
            Files.readString(versionCatalog).replace(
                "[plugins]",
                "firebase-auth = { module = \"com.google.firebase:firebase-auth\", version = \"25.0.0\" }\n\n[plugins]",
            ),
        )
        val versionBefore = snapshotTree(versionTarget)
        val versionError = assertFailsWith<GenerationConflictException> { service.execute(versionTarget, firebase) }
        assertContains(versionError.message.orEmpty(), "unexpected version")
        assertEquals(versionBefore, snapshotTree(versionTarget))

        val accessorTarget = newProject(temp.resolve("accessor"))
        val accessorFile = accessorTarget.resolve("app/build.gradle.kts")
        Files.writeString(
            accessorFile,
            Files.readString(accessorFile).replace(
                "dependencies {",
                "dependencies {\n    implementation(libs.firebase.auth)",
            ),
        )
        val accessorBefore = snapshotTree(accessorTarget)
        val accessorError = assertFailsWith<GenerationConflictException> { service.execute(accessorTarget, firebase) }
        assertContains(accessorError.message.orEmpty(), "libs.firebase.auth")
        assertEquals(accessorBefore, snapshotTree(accessorTarget))

        val blockTarget = newProject(temp.resolve("block"))
        val blockFile = blockTarget.resolve("app/build.gradle.kts")
        Files.writeString(
            blockFile,
            Files.readString(blockFile).replace(
                "android {",
                "googleServices {\n    missingGoogleServicesStrategy = MissingGoogleServicesStrategy.IGNORE\n}\n\nandroid {",
            ),
        )
        val blockBefore = snapshotTree(blockTarget)
        val blockError = assertFailsWith<GenerationConflictException> { service.execute(blockTarget, firebase) }
        assertContains(blockError.message.orEmpty(), "Google Services")
        assertEquals(blockBefore, snapshotTree(blockTarget))

        val scaffoldTarget = newProject(temp.resolve("scaffold"))
        val scaffoldFile = scaffoldTarget.resolve("app/src/main/kotlin/com/example/demo/data/backend/FirebaseProvider.kt")
        Files.createDirectories(scaffoldFile.parent)
        Files.writeString(scaffoldFile, "// user file\n")
        val scaffoldBefore = snapshotTree(scaffoldTarget)
        val scaffoldError = assertFailsWith<GenerationConflictException> { service.execute(scaffoldTarget, firebase) }
        assertContains(scaffoldError.message.orEmpty(), "already exists")
        assertEquals(scaffoldBefore, snapshotTree(scaffoldTarget))

        val anchorTarget = newProject(temp.resolve("anchor"))
        val anchorFile = anchorTarget.resolve("app/build.gradle.kts")
        Files.writeString(
            anchorFile,
            Files.readString(anchorFile).replace("    compileOptions {", "    javaCompileOptions {"),
        )
        val anchorBefore = snapshotTree(anchorTarget)
        assertFailsWith<GenerationConflictException> { service.execute(anchorTarget, supabase) }
        assertEquals(anchorBefore, snapshotTree(anchorTarget))
    }

    @Test
    fun `rolls back a backend switch when validation fails`() = withTempDir { temp ->
        val target = newProject(temp)
        service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE))
        val before = snapshotTree(target)
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Simulated build failure",
        )

        val result = service.execute(
            target,
            AcliStructureConfig(backend = BackendOption.SUPABASE),
            validate = true,
        )

        assertEquals("rolled-back", result.result)
        assertTrue(result.rolledBack)
        assertEquals(before, snapshotTree(target))
        assertEquals(BackendOption.FIREBASE, currentSelections(target).backend)
        assertTrue(result.guidance.isEmpty())
    }

    @Test
    fun `refuses schema v3 config for setup with migrate guidance and no writes`() = withTempDir { temp ->
        val target = newProject(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(
            config,
            """
            version: 3
            project:
              name: "Demo App"
              package: "com.example.demo"
              namespace: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose
            structure:
              database: none
              networking: none
              di: none
              stateManagement: none
            templates:
              set: default
            generation:
              tests: true
            """.trimIndent() + "\n",
        )
        val before = snapshotTree(target)

        val error = assertFailsWith<SetupConflictException> {
            service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE))
        }

        assertContains(error.message.orEmpty(), "version 4")
        assertContains(error.message.orEmpty(), "acli migrate")
        assertEquals(before, snapshotTree(target))
        assertFailsWith<SetupConflictException> { service.inspectTarget(target) }
    }

    @Test
    fun `dry run previews backend guidance without writing`() = withTempDir { temp ->
        val target = newProject(temp)
        val before = snapshotTree(target)

        val firebasePreview = service.execute(target, AcliStructureConfig(backend = BackendOption.FIREBASE), dryRun = true)
        assertEquals("dry-run", firebasePreview.result)
        assertTrue(firebasePreview.changes.isNotEmpty())
        assertTrue(firebasePreview.guidance.any { it.contains("app/google-services.json") })

        val supabasePreview = service.execute(target, AcliStructureConfig(backend = BackendOption.SUPABASE), dryRun = true)
        assertEquals("dry-run", supabasePreview.result)
        assertTrue(supabasePreview.guidance.single().contains("local.properties"))
        assertTrue(supabasePreview.guidance.single().contains("supabase.url"))
        assertTrue(supabasePreview.guidance.single().contains("supabase.anonKey"))

        assertEquals(before, snapshotTree(target))
        assertFalse(Files.exists(target.resolve("local.properties")))
        assertFalse(Files.exists(target.resolve("app/google-services.json")))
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
