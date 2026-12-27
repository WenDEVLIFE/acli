package wendev.acli.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AcliGradlePluginFunctionalTest {

    @Test
    fun `acliSetup applies selections, reruns as no-op, and works with the configuration cache`() = withFixture { project ->
        val first = runGradle(
            project,
            "acliSetup",
            "-Pacli.database=datastore",
            "-Pacli.stateManagement=viewmodel",
            "--configuration-cache",
            "--configuration-cache-problems=fail",
        )

        assertEquals(TaskOutcome.SUCCESS, first.task(":acliSetup")?.outcome)
        assertContains(first.output, "ACLI guided setup")
        assertContains(first.output, "Mode: reconfigure")
        assertContains(
            first.output,
            "Selected structure: database=datastore, networking=none, di=none, stateManagement=viewmodel, backend=none",
        )
        assertContains(first.output, "Applied ")
        val viewModel = project.resolve("app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt")
        assertTrue(Files.isRegularFile(viewModel), "Expected AppViewModel scaffold")
        val config = Files.readString(project.resolve("acli.yaml"))
        assertContains(config, "version: 4")
        assertContains(config, "database: datastore")
        assertContains(config, "stateManagement: viewmodel")
        assertContains(Files.readString(project.resolve("app/build.gradle.kts")), "libs.lifecycle.viewmodel.ktx")
        assertContains(Files.readString(project.resolve("gradle/libs.versions.toml")), "androidx.datastore:datastore-preferences")

        val second = runGradle(
            project,
            "acliSetup",
            "-Pacli.database=datastore",
            "-Pacli.stateManagement=viewmodel",
            "--configuration-cache",
            "--configuration-cache-problems=fail",
        )

        assertEquals(TaskOutcome.SUCCESS, second.task(":acliSetup")?.outcome)
        assertContains(second.output, "No changes needed.")
    }

    @Test
    fun `extension DSL is used and project properties override it`() = withFixture(
        rootBuildScript = """
            plugins {
                id("io.github.wendevlife.acli")
            }

            acli {
                structure {
                    database.set("datastore")
                }
                dryRun.set(true)
            }
        """.trimIndent(),
    ) { project ->
        val preview = runGradle(project, "acliSetup", "-Pacli.stateManagement=viewmodel")

        assertEquals(TaskOutcome.SUCCESS, preview.task(":acliSetup")?.outcome)
        assertContains(preview.output, "Dry run: 5 planned change(s):")
        assertContains(
            preview.output,
            "Selected structure: database=datastore, networking=none, di=none, stateManagement=viewmodel, backend=none",
        )
        assertFalse(Files.exists(project.resolve("acli.yaml")), "Dry run must not write acli.yaml")
        assertFalse(
            Files.exists(project.resolve("app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt")),
            "Dry run must not write scaffolds",
        )

        val applied = runGradle(
            project,
            "acliSetup",
            "-Pacli.stateManagement=viewmodel",
            "-Pacli.dryRun=false",
        )

        assertEquals(TaskOutcome.SUCCESS, applied.task(":acliSetup")?.outcome)
        assertContains(applied.output, "Applied ")
        assertTrue(Files.isRegularFile(project.resolve("acli.yaml")))
        assertTrue(
            Files.isRegularFile(project.resolve("app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt")),
        )
    }

    @Test
    fun `acliSetup refuses hand-edited scaffold removal without partial writes`() = withFixture { project ->
        runGradle(project, "acliSetup", "-Pacli.stateManagement=viewmodel")
        val viewModel = project.resolve("app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt")
        Files.writeString(viewModel, Files.readString(viewModel) + "\n// hand-edited\n")
        val configBefore = Files.readString(project.resolve("acli.yaml"))

        val failed = runGradleAndFail(project, "acliSetup", "-Pacli.stateManagement=none")

        assertContains(
            failed.output,
            "Generated file was modified; cannot safely remove app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt",
        )
        assertTrue(Files.isRegularFile(viewModel), "Hand-edited scaffold must be preserved")
        assertEquals(configBefore, Files.readString(project.resolve("acli.yaml")))
    }

    @Test
    fun `acliSetup rejects invalid option values and dry-run values`() = withFixture { project ->
        val invalidOption = runGradleAndFail(project, "acliSetup", "-Pacli.stateManagement=bogus")
        assertContains(invalidOption.output, "Invalid value for -Pacli.stateManagement")
        assertContains(invalidOption.output, "none, viewmodel, orbit, molecule, ballast")

        val invalidDryRun = runGradleAndFail(project, "acliSetup", "-Pacli.dryRun=yes")
        assertContains(invalidDryRun.output, "Invalid value for -Pacli.dryRun")
    }

    @Test
    fun `acliSetup refuses a non-Android project`() {
        val base = Files.createTempDirectory("acli-gradle-plugin-non-android-")
        try {
            val project = base.resolve("project")
            write(project, "settings.gradle.kts", "rootProject.name = \"Plain\"\n")
            write(project, "build.gradle.kts", "plugins {\n    id(\"io.github.wendevlife.acli\")\n}\n")

            val failed = runGradleAndFail(project, "acliSetup", "-Pacli.stateManagement=viewmodel")

            assertContains(failed.output, "not a native Android project")
        } finally {
            deleteRecursively(base)
        }
    }

    @Test
    fun `acliDoctorFix previews and applies a supported config mismatch`() = withFixture { project ->
        runGradle(project, "acliSetup", "-Pacli.stateManagement=viewmodel")
        val configFile = project.resolve("acli.yaml")
        Files.writeString(configFile, Files.readString(configFile).replace("compileSdk: 36", "compileSdk: 30"))

        val preview = runGradle(project, "acliDoctorFix", "-Pacli.dryRun=true")

        assertEquals(TaskOutcome.SUCCESS, preview.task(":acliDoctorFix")?.outcome)
        assertContains(preview.output, "ACLI safe remediation")
        assertContains(preview.output, "Dry run:")
        assertContains(Files.readString(configFile), "compileSdk: 30")

        val applied = runGradle(project, "acliDoctorFix")

        assertEquals(TaskOutcome.SUCCESS, applied.task(":acliDoctorFix")?.outcome)
        assertContains(applied.output, "Applied ")
        assertContains(Files.readString(configFile), "compileSdk: 36")

        val rerun = runGradle(project, "acliDoctorFix")
        assertContains(rerun.output, "No changes needed.")
    }

    @Test
    fun `acliMigrate previews, applies v3 to v4 with backup, and is idempotent`() = withFixture { project ->
        write(
            project,
            "acli.yaml",
            """
            version: 3
            project:
              name: "Fixture"
              package: "com.example.fixture"
              namespace: "com.example.fixture"
              applicationId: "com.example.fixture"
              language: kotlin
              ui: compose
            structure:
              database: none
              networking: none
              di: none
              stateManagement: none
            """.trimIndent() + "\n",
        )

        val preview = runGradle(project, "acliMigrate", "-Pacli.dryRun=true")

        assertEquals(TaskOutcome.SUCCESS, preview.task(":acliMigrate")?.outcome)
        assertContains(preview.output, "Dry run: schema v3 -> v4")
        assertFalse(Files.exists(project.resolve("acli.yaml.v3.bak")), "Dry run must not write backup")
        assertContains(Files.readString(project.resolve("acli.yaml")), "version: 3")

        val applied = runGradle(project, "acliMigrate")

        assertEquals(TaskOutcome.SUCCESS, applied.task(":acliMigrate")?.outcome)
        assertContains(applied.output, "Applied 2 change(s) (schema v3 -> v4)")
        assertContains(applied.output, "Backup: acli.yaml.v3.bak")
        assertTrue(Files.isRegularFile(project.resolve("acli.yaml.v3.bak")))
        val migrated = Files.readString(project.resolve("acli.yaml"))
        assertContains(migrated, "version: 4")
        assertContains(migrated, "backend: none")

        val rerun = runGradle(project, "acliMigrate")
        assertContains(rerun.output, "already at schema version 4; no migration needed.")
    }

    @Test
    fun `acliValidate succeeds on compatible fixture and fails on blocking findings`() = withFixture { project ->
        val clean = runGradle(project, "acliValidate", "--configuration-cache", "--configuration-cache-problems=fail")

        assertEquals(TaskOutcome.SUCCESS, clean.task(":acliValidate")?.outcome)
        assertContains(clean.output, "ACLI validation")
        assertFalse(Files.exists(project.resolve("acli.yaml")), "Validate must be read-only")

        val buildScript = project.resolve("app/build.gradle.kts")
        val text = Files.readString(buildScript)
        Files.writeString(
            buildScript,
            text.replace("val compileSdk = 36", "val compileSdk = 34")
                .replace("val minSdk = 24", "val minSdk = 36")
                .replace("val targetSdk = 36", "val targetSdk = 36"),
        )

        val blocking = runGradleAndFail(project, "acliValidate")

        assertContains(blocking.output, "sdk-level-order")
        assertContains(blocking.output, "ACLI validation failed with 1 blocking finding(s).")
        assertFalse(Files.exists(project.resolve("acli.yaml")), "Validate must be read-only")
    }

    @Test
    fun `generated structure remains usable after removing the plugin declaration`() = withFixture { project ->
        runGradle(project, "acliSetup", "-Pacli.stateManagement=viewmodel")
        assertTrue(Files.isRegularFile(project.resolve("acli.yaml")))
        val viewModel = project.resolve("app/src/main/kotlin/com/example/fixture/presentation/AppViewModel.kt")
        assertTrue(Files.isRegularFile(viewModel))

        val buildFile = project.resolve("build.gradle.kts")
        val script = Files.readString(buildFile)
        assertContains(script, "id(\"io.github.wendevlife.acli\")")
        Files.writeString(buildFile, script.replace("    id(\"io.github.wendevlife.acli\")\n", ""))

        val help = runGradle(project, "help")

        assertEquals(TaskOutcome.SUCCESS, help.task(":help")?.outcome)
        assertTrue(Files.isRegularFile(project.resolve("acli.yaml")))
        assertTrue(Files.isRegularFile(viewModel))
    }

    private fun withFixture(
        rootBuildScript: String = """
            plugins {
                id("io.github.wendevlife.acli")
            }
        """.trimIndent(),
        block: (Path) -> Unit,
    ) {
        val base = Files.createTempDirectory("acli-gradle-plugin-test-")
        try {
            val project = base.resolve("project")
            writeProject(project, rootBuildScript)
            block(project)
        } finally {
            deleteRecursively(base)
        }
    }

    private fun writeProject(project: Path, rootBuildScript: String) {
        write(
            project,
            "settings.gradle.kts",
            """
            pluginManagement {
                includeBuild("${stubAgpBuild.toString().replace('\\', '/')}")
            }

            rootProject.name = "Fixture"
            include(":app")
            """.trimIndent() + "\n",
        )
        write(project, "build.gradle.kts", rootBuildScript + "\n")
        write(
            project,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application")
                id("java")
            }

            dependencies {
            }

            val namespace = "com.example.fixture"
            val applicationId = "com.example.fixture"
            val compileSdk = 36
            val minSdk = 24
            val targetSdk = 36
            val compose = true
            """.trimIndent() + "\n",
        )
        write(
            project,
            "gradle/libs.versions.toml",
            """
            [versions]
            coreKtx = "1.16.0"

            [libraries]
            androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }

            [plugins]
            """.trimIndent() + "\n",
        )
        write(
            project,
            "app/src/main/kotlin/com/example/fixture/MainActivity.kt",
            """
            package com.example.fixture

            class MainActivity
            """.trimIndent() + "\n",
        )
    }

    private fun runGradle(project: Path, vararg args: String): BuildResult = runner(project, args).build()

    private fun runGradleAndFail(project: Path, vararg args: String): BuildResult = runner(project, args).buildAndFail()

    private fun runner(project: Path, args: Array<out String>): GradleRunner = GradleRunner.create()
        .withProjectDir(project.toFile())
        .withArguments(args.toList() + listOf("--stacktrace", "--console=plain"))
        .withPluginClasspath()

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun deleteRecursively(path: Path) {
        if (Files.exists(path)) {
            Files.walk(path).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private companion object {
        val stubAgpBuild: Path by lazy {
            val root = Files.createTempDirectory("acli-stub-agp-")
            writeFile(root, "settings.gradle.kts", "rootProject.name = \"stub-agp\"\n")
            writeFile(
                root,
                "build.gradle.kts",
                """
                plugins {
                    `java-gradle-plugin`
                }

                gradlePlugin {
                    plugins {
                        create("stubAgp") {
                            id = "com.android.application"
                            implementationClass = "StubAgpPlugin"
                        }
                    }
                }
                """.trimIndent() + "\n",
            )
            writeFile(
                root,
                "src/main/java/StubAgpPlugin.java",
                """
                import org.gradle.api.Plugin;
                import org.gradle.api.Project;

                public class StubAgpPlugin implements Plugin<Project> {
                    @Override
                    public void apply(Project project) {
                    }
                }
                """.trimIndent() + "\n",
            )
            root
        }

        fun writeFile(root: Path, relative: String, content: String) {
            val file = root.resolve(relative)
            Files.createDirectories(file.parent)
            Files.writeString(file, content)
        }
    }
}
