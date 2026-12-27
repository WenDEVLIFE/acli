package wendev.acli.cli

import com.github.ajalt.clikt.testing.test
import wendev.acli.AcliCommand
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.MigrateProjectService
import wendev.acli.core.application.MigrationPostApplyValidator
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.GenerationPlanBuilder
import wendev.acli.engines.generator.ProjectGenerator
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MigrateCommandTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `migrate list shows versioned migrations`() {
        val result = AcliCommand().test("migrate --list")

        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Available acli.yaml migrations (latest schema version: 4):")
        assertContains(result.stdout, "config-v1-to-v2-namespace: v1 -> v2 - Add project.namespace")
        assertContains(result.stdout, "config-v2-to-v3-structure: v2 -> v3 - Add structure selections")
        assertContains(result.stdout, "config-v3-to-v4-backend: v3 -> v4 - Add backend selection")
        assertContains(result.stdout, "copied from project.package")
        assertContains(result.stdout, "Adds structure.backend set to none")
    }

    @Test
    fun `migrate dry run apply and idempotent rerun through CLI`() = withTempDir { temp ->
        val target = newProject(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V1_CONFIG)

        val dryRun = AcliCommand().test("migrate \"${target.toCliPath()}\" --dry-run")

        assertEquals(0, dryRun.statusCode)
        assertContains(dryRun.stdout, "Dry run: 2 change(s) planned (schema v1 -> v4):")
        assertContains(dryRun.stdout, "create acli.yaml.v1.bak: Back up acli.yaml before migration")
        assertContains(
            dryRun.stdout,
            "update acli.yaml: Migrate acli.yaml v1 -> v4 (Add project.namespace, Add structure selections, Add backend selection)",
        )
        assertEquals(V1_CONFIG, Files.readString(config))
        assertFalse(Files.exists(target.resolve("acli.yaml.v1.bak")))

        val applied = AcliCommand().test("migrate \"${target.toCliPath()}\"")

        assertEquals(0, applied.statusCode)
        assertContains(applied.stdout, "Applied 2 change(s) (schema v1 -> v4):")
        assertContains(applied.stdout, "Validation: PASSED")
        assertContains(applied.stdout, "Backup: acli.yaml.v1.bak")
        val migrated = Files.readString(config)
        assertContains(migrated, "version: 4")
        assertContains(migrated, "  namespace: \"com.example.demo\"")
        assertContains(
            migrated,
            "structure:\n  database: none\n  networking: none\n  di: none\n  stateManagement: none\n  backend: none",
        )
        assertEquals(V1_CONFIG, Files.readString(target.resolve("acli.yaml.v1.bak")))

        val rerun = AcliCommand().test("migrate \"${target.toCliPath()}\"")

        assertEquals(0, rerun.statusCode)
        assertContains(rerun.stdout, "acli.yaml is already at schema version 4; no migration needed.")
        assertEquals(migrated, Files.readString(config))
    }

    @Test
    fun `migrate reports conflicts unsupported versions and invalid inputs with exit code 1`() = withTempDir { temp ->
        val newerTarget = newProject(temp.resolve("newer"))
        Files.writeString(newerTarget.resolve("acli.yaml"), "version: 5\nproject:\n  name: Demo\n")
        val newer = AcliCommand().test("migrate \"${newerTarget.toCliPath()}\"")
        assertEquals(1, newer.statusCode)
        assertContains(newer.stderr, "newer than supported")
        assertFalse(Files.exists(newerTarget.resolve("acli.yaml.v1.bak")))

        val invalidTarget = newProject(temp.resolve("invalid"))
        Files.writeString(invalidTarget.resolve("acli.yaml"), "version: 1\nproject:\n  name: Demo\n")
        val invalid = AcliCommand().test("migrate \"${invalidTarget.toCliPath()}\"")
        assertEquals(1, invalid.statusCode)
        assertContains(invalid.stderr, "invalid and cannot be migrated")

        val missingVersionTarget = newProject(temp.resolve("missing-version"))
        Files.writeString(missingVersionTarget.resolve("acli.yaml"), "project:\n  name: Demo\n")
        val missingVersion = AcliCommand().test("migrate \"${missingVersionTarget.toCliPath()}\"")
        assertEquals(1, missingVersion.statusCode)
        assertContains(missingVersion.stderr, "does not declare a valid integer 'version'")

        val conflictTarget = newProject(temp.resolve("conflict"))
        Files.writeString(conflictTarget.resolve("acli.yaml"), V1_CONFIG)
        Files.writeString(conflictTarget.resolve("acli.yaml.v1.bak"), "existing\n")
        val conflict = AcliCommand().test("migrate \"${conflictTarget.toCliPath()}\"")
        assertEquals(1, conflict.statusCode)
        assertContains(conflict.stderr, "File already exists: acli.yaml.v1.bak")
        assertEquals(V1_CONFIG, Files.readString(conflictTarget.resolve("acli.yaml")))
        assertEquals("existing\n", Files.readString(conflictTarget.resolve("acli.yaml.v1.bak")))

        val missingConfig = newProject(temp.resolve("missing-config"))
        val missing = AcliCommand().test("migrate \"${missingConfig.toCliPath()}\"")
        assertEquals(1, missing.statusCode)
        assertContains(missing.stderr, "acli.yaml not found")

        val missingDir = AcliCommand().test("migrate \"${temp.resolve("nope").toCliPath()}\"")
        assertEquals(1, missingDir.statusCode)
        assertContains(missingDir.stderr, "does not exist")
    }

    @Test
    fun `migrate rollback is reported through CLI`() = withTempDir { temp ->
        val target = newProject(temp)
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V1_CONFIG)
        val command = MigrateCommand(
            MigrateProjectService(
                GenerationPlanBuilder(),
                GenerationPlanApplier(),
                postApplyValidator = MigrationPostApplyValidator { _, _ ->
                    listOf("Simulated validation failure")
                },
            ),
        )

        val result = command.test("\"${target.toCliPath()}\"")

        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "Rolled back migration after failed validation:")
        assertContains(result.stdout, "Validation: FAILED")
        assertContains(result.stdout, "Simulated validation failure")
        assertContains(result.stderr, "acli.yaml was restored")
        assertEquals(V1_CONFIG, Files.readString(config))
        assertFalse(Files.exists(target.resolve("acli.yaml.v1.bak")))
    }

    @Test
    fun `migrate help and root help list the command`() {
        val help = AcliCommand().test("migrate --help")
        assertEquals(0, help.statusCode)
        assertContains(help.stdout, "versioned, previewable schema migrations")
        assertContains(help.stdout, "--dry-run")
        assertContains(help.stdout, "--list")

        val rootHelp = AcliCommand().test("--help")
        assertEquals(0, rootHelp.statusCode)
        assertContains(rootHelp.stdout, "migrate")
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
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
        return target
    }

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-migrate-cli-test-")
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
        val V1_CONFIG = """
            # ACLI project configuration.
            version: 1

            project:
              # keep project comment
              name: "Demo App"
              package: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            templates:
              set: default

            generation:
              tests: true
        """.trimIndent() + "\n"
    }
}
