package wendev.acli.cli

import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import wendev.acli.AcliCommand
import wendev.acli.automationExitCode
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.InitProjectRequest
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.application.SetupService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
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

class SetupCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation is not used in setup tests") },
    )
    private val initializer = InitProjectService(ProjectInspector(), ProjectFileWriter())

    @Test
    fun `setup help lists guided selection flags`() {
        val result = AcliCommand().test("setup --help")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "--database")
        assertContains(result.stdout, "--networking")
        assertContains(result.stdout, "--di")
        assertContains(result.stdout, "--state")
        assertContains(result.stdout, "--backend")
        assertContains(result.stdout, "--dry-run")
        assertContains(result.stdout, "--validate")
        assertContains(result.stdout, "--json")
    }

    @Test
    fun `setup non-interactive without selection flags exits 2 and writes nothing`() = withTempDir { temp ->
        val target = newProject(temp)
        val before = snapshotTree(target)

        val result = AcliCommand().test("setup \"${target.toCliPath()}\"")

        assertEquals(2, result.statusCode)
        assertContains(result.stderr, "explicit selection flags")
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `setup dry run apply and JSON output work for existing project`() = withTempDir { temp ->
        val target = newProject(temp)

        val dryRun = AcliCommand().test(
            "setup \"${target.toCliPath()}\" --database room --di hilt --dry-run",
        )

        assertEquals(0, dryRun.statusCode)
        assertContains(dryRun.stdout, "Dry run: 6 planned change(s):")
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  database: none")

        val applied = AcliCommand().test("setup \"${target.toCliPath()}\" --database room --di hilt")

        assertEquals(0, applied.statusCode)
        assertContains(applied.stdout, "Applied 6 change(s):")
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/AppApplication.kt")))
        val config = Files.readString(target.resolve("acli.yaml"))
        assertContains(config, "  database: room")
        assertContains(config, "  di: hilt")

        val noOp = AcliCommand().test("setup \"${target.toCliPath()}\" --database room --json")

        assertEquals(0, noOp.statusCode)
        assertEquals(1, noOp.stdout.trimEnd().lines().size)
        assertFalse(noOp.stdout.contains('\u001b'))
        assertContains(noOp.stdout, "\"command\":\"setup\"")
        assertContains(noOp.stdout, "\"mode\":\"reconfigure\"")
        assertContains(noOp.stdout, "\"result\":\"no-op\"")
        assertContains(noOp.stdout, "\"database\":\"room\"")
        assertContains(noOp.stdout, "\"stateManagement\":\"none\"")
    }

    @Test
    fun `setup creates a new project non-interactively and refuses missing create inputs`() = withTempDir { temp ->
        val target = temp.resolve("fresh")
        val path = target.toCliPath()

        val missing = AcliCommand().test("setup \"$path\" --database room")
        assertEquals(2, missing.statusCode)
        assertContains(missing.stderr, "requires --name, --package, --language, and --ui")
        assertFalse(Files.exists(target))

        val created = AcliCommand().test(
            "setup \"$path\" --name \"Fresh App\" --package com.example.fresh --language kotlin " +
                "--ui compose --database datastore --state viewmodel",
        )

        assertEquals(0, created.statusCode)
        assertTrue(Files.isRegularFile(target.resolve("acli.yaml")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/fresh/data/local/UserPreferences.kt")))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/fresh/presentation/AppViewModel.kt")))
        val config = Files.readString(target.resolve("acli.yaml"))
        assertContains(config, "version: 4")
        assertContains(config, "  database: datastore")
        assertContains(config, "  stateManagement: viewmodel")
        assertContains(config, "  backend: none")
    }

    @Test
    fun `interactive setup confirms or cancels without writing on cancel`() = withTempDir { temp ->
        val cancelTarget = newProject(temp.resolve("cancel"))
        val cancelInput = ArrayDeque(listOf("2", "", "", "", "", "n"))
        val cancelCommand = SetupCommand(
            SetupService(inspector = ProjectInspector(), buildValidator = BuildValidator { error("unused") }),
            interactiveOverride = true,
            readLine = { cancelInput.removeFirstOrNull() },
        )
        val cancelled = cancelCommand.test("\"${cancelTarget.toCliPath()}\"")

        assertEquals(0, cancelled.statusCode)
        assertContains(cancelled.stdout, "Apply these setup changes?")
        assertContains(cancelled.stdout, "Setup cancelled; no changes were written.")
        assertFalse(Files.exists(cancelTarget.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertContains(Files.readString(cancelTarget.resolve("acli.yaml")), "  database: none")

        val applyTarget = newProject(temp.resolve("apply"))
        val applyInput = ArrayDeque(listOf("2", "", "", "", "", "y"))
        val applyCommand = SetupCommand(
            SetupService(inspector = ProjectInspector(), buildValidator = BuildValidator { error("unused") }),
            interactiveOverride = true,
            readLine = { applyInput.removeFirstOrNull() },
        )
        val applied = applyCommand.test("\"${applyTarget.toCliPath()}\"")

        assertEquals(0, applied.statusCode)
        assertContains(applied.stdout, "Applied 4 change(s):")
        assertTrue(Files.isRegularFile(applyTarget.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        assertContains(Files.readString(applyTarget.resolve("acli.yaml")), "  database: room")
    }

    @Test
    fun `setup refuses non-Android non-empty directories and Java existing projects`() = withTempDir { temp ->
        val nonAndroid = temp.resolve("non-android")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("note.txt"), "keep\n")
        val refused = AcliCommand().test("setup \"${nonAndroid.toCliPath()}\" --database room")
        assertEquals(1, refused.statusCode)
        assertContains(refused.stderr, "not a native Android project")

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
        val javaRefused = AcliCommand().test("setup \"${javaTarget.toCliPath()}\" --database room")
        assertEquals(2, javaRefused.statusCode)
        assertContains(javaRefused.stderr, "requires a Kotlin project")
    }

    @Test
    fun `setup state flag accepts extended ids and rejects invalid values`() = withTempDir { temp ->
        for (option in listOf("orbit", "molecule", "ballast")) {
            val target = newProject(temp.resolve(option))
            val result = AcliCommand().test("setup \"${target.toCliPath()}\" --state $option")

            assertEquals(0, result.statusCode, option)
            assertContains(result.stdout, "stateManagement=$option")
            assertContains(Files.readString(target.resolve("acli.yaml")), "  stateManagement: $option")
            val scaffold = when (option) {
                "orbit" -> "AppOrbitViewModel"
                "molecule" -> "AppPresenter"
                else -> "AppBallastViewModel"
            }
            assertTrue(
                Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/presentation/$scaffold.kt")),
                option,
            )
        }

        val invalidTarget = newProject(temp.resolve("invalid"))
        val before = snapshotTree(invalidTarget)
        val invalid = assertFailsWith<UsageError> {
            AcliCommand().parse(listOf("setup", invalidTarget.toCliPath(), "--state", "circuit"))
        }

        assertEquals(2, automationExitCode(invalid))
        assertContains(invalid.message.orEmpty(), "circuit")
        assertEquals(before, snapshotTree(invalidTarget))
    }

    @Test
    fun `interactive setup lists all state management options and applies an extended selection`() = withTempDir { temp ->
        val target = newProject(temp)
        val input = ArrayDeque(listOf("", "", "", "4", "", "y"))
        val command = SetupCommand(
            SetupService(inspector = ProjectInspector(), buildValidator = BuildValidator { error("unused") }),
            interactiveOverride = true,
            readLine = { input.removeFirstOrNull() },
        )

        val result = command.test("\"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "State management (none, viewmodel, orbit, molecule, ballast)")
        assertContains(result.stdout, "1) none  2) viewmodel  3) orbit  4) molecule  5) ballast")
        assertContains(result.stdout, "stateManagement=molecule")
        assertContains(result.stdout, "Backend (none, firebase, supabase)")
        assertContains(result.stdout, "1) none  2) firebase  3) supabase")
        assertContains(result.stdout, "backend=none")
        assertContains(Files.readString(target.resolve("acli.yaml")), "  stateManagement: molecule")
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: none")
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppPresenter.kt")))
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppViewModel.kt")))
    }

    @Test
    fun `setup refuses molecule for Kotlin XML projects with exit 2 and no writes`() = withTempDir { temp ->
        val spec = ProjectSpec(
            projectName = "Xml Demo",
            packageName = "com.example.xmldemo",
            applicationId = "com.example.xmldemo",
            language = ProjectLanguage.KOTLIN,
            ui = UiToolkit.XML,
        )
        val newTarget = temp.resolve("new-xml")
        val newRefused = AcliCommand().test(
            "setup \"${newTarget.toCliPath()}\" --name \"Xml Demo\" --package com.example.xmldemo " +
                "--language kotlin --ui xml --state molecule",
        )
        assertEquals(2, newRefused.statusCode)
        assertContains(newRefused.stderr, "Compose")
        assertFalse(Files.exists(newTarget))

        val existing = temp.resolve("existing-xml")
        creator.create(CreateProjectRequest(existing, spec))
        initializer.initialize(InitProjectRequest(existing))
        val before = snapshotTree(existing)
        val existingRefused = AcliCommand().test("setup \"${existing.toCliPath()}\" --state molecule")
        assertEquals(2, existingRefused.statusCode)
        assertContains(existingRefused.stderr, "Compose")
        assertEquals(before, snapshotTree(existing))
    }

    @Test
    fun `setup backend flag accepts firebase and supabase and rejects invalid values`() = withTempDir { temp ->
        for (option in listOf("firebase", "supabase")) {
            val target = newProject(temp.resolve(option))
            val result = AcliCommand().test("setup \"${target.toCliPath()}\" --backend $option")

            assertEquals(0, result.statusCode, option)
            assertContains(result.stdout, "backend=$option")
            assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: $option")
            val scaffold = if (option == "firebase") "FirebaseProvider.kt" else "SupabaseProvider.kt"
            assertTrue(
                Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/backend/$scaffold")),
                option,
            )
        }

        val invalidTarget = newProject(temp.resolve("invalid"))
        val before = snapshotTree(invalidTarget)
        val invalid = assertFailsWith<UsageError> {
            AcliCommand().parse(listOf("setup", invalidTarget.toCliPath(), "--backend", "realm"))
        }

        assertEquals(2, automationExitCode(invalid))
        assertContains(invalid.message.orEmpty(), "realm")
        assertEquals(before, snapshotTree(invalidTarget))
    }

    @Test
    fun `setup refuses schema v3 configuration with exit 1 and migrate guidance`() = withTempDir { temp ->
        val target = newProject(temp)
        Files.writeString(target.resolve("acli.yaml"), V3_CONFIG)
        val before = snapshotTree(target)

        val result = AcliCommand().test("setup \"${target.toCliPath()}\" --backend firebase")

        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "acli migrate")
        assertContains(result.stderr, "version 4")
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `setup prints value-free backend guidance and keeps JSON free of guidance and secrets`() = withTempDir { temp ->
        val sentinel = "SENTINEL-KEY-999"
        val firebaseTarget = newProject(temp.resolve("firebase"))
        val firebaseHuman = AcliCommand().test("setup \"${firebaseTarget.toCliPath()}\" --backend firebase --dry-run")
        assertEquals(0, firebaseHuman.statusCode)
        assertContains(firebaseHuman.stdout, "app/google-services.json")
        assertFalse(Files.exists(firebaseTarget.resolve("app/google-services.json")))

        val supabaseTarget = newProject(temp.resolve("supabase"))
        val properties = "supabase.url=https://$sentinel.invalid\n"
        Files.writeString(supabaseTarget.resolve("local.properties"), properties)
        val supabaseHuman = AcliCommand().test("setup \"${supabaseTarget.toCliPath()}\" --backend supabase --dry-run")
        assertEquals(0, supabaseHuman.statusCode)
        assertContains(supabaseHuman.stdout, "supabase.anonKey")
        assertContains(supabaseHuman.stdout, "local.properties")
        assertFalse(supabaseHuman.stdout.contains(sentinel))
        assertFalse(supabaseHuman.stdout.contains("supabase.url"))
        assertEquals(properties, Files.readString(supabaseTarget.resolve("local.properties")))

        val json = AcliCommand().test("setup \"${supabaseTarget.toCliPath()}\" --backend supabase --dry-run --json")
        assertEquals(0, json.statusCode)
        assertEquals(1, json.stdout.trimEnd().lines().size)
        assertContains(json.stdout, "\"backend\":\"supabase\"")
        assertContains(json.stdout, "\"currentSelections\":{")
        assertFalse(json.stdout.contains(sentinel))
        assertFalse(json.stdout.contains("guidance"))
        assertEquals(properties, Files.readString(supabaseTarget.resolve("local.properties")))
    }

    @Test
    fun `interactive setup appends backend prompt after state management and applies selection`() = withTempDir { temp ->
        val target = newProject(temp)
        val input = ArrayDeque(listOf("", "", "", "", "2", "y"))
        val command = SetupCommand(
            SetupService(inspector = ProjectInspector(), buildValidator = BuildValidator { error("unused") }),
            interactiveOverride = true,
            readLine = { input.removeFirstOrNull() },
        )

        val result = command.test("\"${target.toCliPath()}\"")

        assertEquals(0, result.statusCode)
        val stateIndex = result.stdout.indexOf("State management (none, viewmodel, orbit, molecule, ballast)")
        val backendIndex = result.stdout.indexOf("Backend (none, firebase, supabase)")
        val applyIndex = result.stdout.indexOf("Apply these setup changes?")
        assertTrue(stateIndex >= 0 && backendIndex > stateIndex && applyIndex > backendIndex)
        assertContains(result.stdout, "backend=firebase")
        assertContains(result.stdout, "app/google-services.json")
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: firebase")
        assertTrue(
            Files.isRegularFile(
                target.resolve("app/src/main/kotlin/com/example/demo/data/backend/FirebaseProvider.kt"),
            ),
        )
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

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    val relative = root.relativize(file).toString().replace('\\', '/')
                    relative to Files.readAllBytes(file).joinToString("") { "%02x".format(it) }
                }
        }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-setup-cli-test-")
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

    private companion object {
        val V3_CONFIG = """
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
        """.trimIndent() + "\n"
    }
}
