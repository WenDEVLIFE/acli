package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.ConfigMigrationStepInfo
import wendev.acli.core.domain.InvalidMigrationSourceException
import wendev.acli.core.domain.MigrationConflictException
import wendev.acli.core.domain.MigrationValidationException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.core.domain.UnsupportedSchemaVersionException
import wendev.acli.engines.generator.GenerationPlanBuilder
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.migration.ConfigMigrationEngine
import wendev.acli.engines.migration.ConfigMigrationStep
import wendev.acli.engines.migration.ConfigMigrationValidator
import wendev.acli.engines.migration.MigrationCatalog
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MigrateProjectServiceTest {

    private val service = MigrateProjectService(
        GenerationPlanBuilder(),
        GenerationPlanApplier(),
    )
    private val loader = AcliConfigLoader()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `dry run previews and apply migrates v1 config with backup and validation`() = withTempDir { temp ->
        val target = newProject(temp.resolve("android"))
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V1_CONFIG)

        val dryRun = service.migrate(target, dryRun = true)

        assertTrue(dryRun.dryRun)
        assertFalse(dryRun.applied)
        assertFalse(dryRun.rolledBack)
        assertFalse(dryRun.alreadyCurrent)
        assertEquals(1, dryRun.plan.currentVersion)
        assertEquals(4, dryRun.plan.targetVersion)
        assertEquals("acli.yaml.v1.bak", dryRun.backupRelativePath)
        assertEquals(
            listOf(
                "create acli.yaml.v1.bak: Back up acli.yaml before migration",
                "update acli.yaml: Migrate acli.yaml v1 -> v4 (Add project.namespace, Add structure selections, Add backend selection)",
            ),
            dryRun.changePlan.preview(),
        )
        assertEquals(V1_CONFIG, Files.readString(config))
        assertFalse(Files.exists(target.resolve("acli.yaml.v1.bak")))

        val applied = service.migrate(target, dryRun = false)

        assertFalse(applied.dryRun)
        assertTrue(applied.applied)
        assertFalse(applied.rolledBack)
        assertTrue(applied.validationErrors.isEmpty())
        assertEquals("acli.yaml.v1.bak", applied.backupRelativePath)
        val backup = target.resolve("acli.yaml.v1.bak")
        assertTrue(Files.isRegularFile(backup))
        assertEquals(V1_CONFIG, Files.readString(backup))
        val migrated = Files.readString(config)
        assertContains(migrated, "version: 4")
        assertContains(migrated, "  namespace: \"com.example.demo\"")
        assertContains(
            migrated,
            "structure:\n  database: none\n  networking: none\n  di: none\n  stateManagement: none\n  backend: none",
        )
        assertContains(migrated, "# keep project comment")
        val loaded = assertIs<ConfigLoadResult.Valid>(loader.loadFile(config)).configuration
        assertEquals(4, loaded.version)
        assertEquals("com.example.demo", loaded.project.namespace)

        val current = service.migrate(target, dryRun = false)
        assertTrue(current.alreadyCurrent)
        assertFalse(current.applied)
        assertTrue(current.changePlan.changes.isEmpty())
        assertEquals(null, current.backupRelativePath)
        assertEquals(migrated, Files.readString(config))
        assertEquals(V1_CONFIG, Files.readString(backup))
    }

    @Test
    fun `already current init output is a no-op`() = withTempDir { temp ->
        val target = newProject(temp.resolve("android"))
        InitProjectService(ProjectInspector(), ProjectFileWriter()).initialize(InitProjectRequest(target))
        val config = target.resolve("acli.yaml")
        val before = snapshotTree(target)

        val result = service.migrate(target, dryRun = false)

        assertTrue(result.alreadyCurrent)
        assertFalse(result.dryRun)
        assertFalse(result.applied)
        assertEquals(4, result.plan.currentVersion)
        assertEquals(4, result.plan.targetVersion)
        assertTrue(result.changePlan.changes.isEmpty())
        assertEquals(null, result.backupRelativePath)
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `migrates v3 config to v4 with v3 backup and supports rollback`() = withTempDir { temp ->
        val target = newProject(temp.resolve("v3"))
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V3_CONFIG)

        val dryRun = service.migrate(target, dryRun = true)
        assertEquals(3, dryRun.plan.currentVersion)
        assertEquals(4, dryRun.plan.targetVersion)
        assertEquals("acli.yaml.v3.bak", dryRun.backupRelativePath)
        assertEquals(
            listOf(
                "create acli.yaml.v3.bak: Back up acli.yaml before migration",
                "update acli.yaml: Migrate acli.yaml v3 -> v4 (Add backend selection)",
            ),
            dryRun.changePlan.preview(),
        )
        assertEquals(V3_CONFIG, Files.readString(config))

        val applied = service.migrate(target, dryRun = false)
        assertTrue(applied.applied)
        assertEquals("acli.yaml.v3.bak", applied.backupRelativePath)
        assertEquals(V3_CONFIG, Files.readString(target.resolve("acli.yaml.v3.bak")))
        val migrated = Files.readString(config)
        assertContains(migrated, "version: 4")
        assertContains(migrated, "  stateManagement: none\n  backend: none")
        val loaded = assertIs<ConfigLoadResult.Valid>(loader.loadFile(config)).configuration
        assertEquals(4, loaded.version)
        assertEquals("none", loaded.structure?.backend?.id)
        assertTrue(service.migrate(target, dryRun = false).alreadyCurrent)
        assertEquals(V3_CONFIG, Files.readString(target.resolve("acli.yaml.v3.bak")))

        val rollbackTarget = newProject(temp.resolve("rollback-v3"))
        val rollbackConfig = rollbackTarget.resolve("acli.yaml")
        Files.writeString(rollbackConfig, V3_CONFIG)
        val before = snapshotTree(rollbackTarget)
        val failing = MigrateProjectService(
            planBuilder = GenerationPlanBuilder(),
            applier = GenerationPlanApplier(),
            postApplyValidator = MigrationPostApplyValidator { _, _ -> listOf("Simulated validation failure") },
        )
        val rolledBack = failing.migrate(rollbackTarget, dryRun = false)
        assertFalse(rolledBack.applied)
        assertTrue(rolledBack.rolledBack)
        assertEquals(before, snapshotTree(rollbackTarget))
        assertEquals(V3_CONFIG, Files.readString(rollbackConfig))
        assertFalse(Files.exists(rollbackTarget.resolve("acli.yaml.v3.bak")))
    }

    @Test
    fun `conflicts missing files newer versions and invalid configs leave the project untouched`() = withTempDir { temp ->
        val backupConflict = newProject(temp.resolve("backup-conflict"))
        Files.writeString(backupConflict.resolve("acli.yaml"), V1_CONFIG)
        Files.writeString(backupConflict.resolve("acli.yaml.v1.bak"), "existing backup\n")
        val beforeConflict = snapshotTree(backupConflict)
        val conflict = assertFailsWith<MigrationConflictException> {
            service.migrate(backupConflict, dryRun = false)
        }
        assertContains(conflict.message.orEmpty(), "File already exists: acli.yaml.v1.bak")
        assertEquals(beforeConflict, snapshotTree(backupConflict))

        val missingConfig = newProject(temp.resolve("missing-config"))
        val missingError = assertFailsWith<MigrationConflictException> {
            service.migrate(missingConfig, dryRun = false)
        }
        assertContains(missingError.message.orEmpty(), "acli.yaml not found")
        assertFailsWith<MigrationConflictException> {
            service.migrate(temp.resolve("does-not-exist"), dryRun = false)
        }

        val newer = newProject(temp.resolve("newer"))
        Files.writeString(newer.resolve("acli.yaml"), "version: 5\nproject:\n  name: Demo\n")
        val beforeNewer = snapshotTree(newer)
        val newerError = assertFailsWith<UnsupportedSchemaVersionException> {
            service.migrate(newer, dryRun = false)
        }
        assertContains(newerError.message.orEmpty(), "newer than supported")
        assertEquals(beforeNewer, snapshotTree(newer))

        val invalid = newProject(temp.resolve("invalid"))
        Files.writeString(invalid.resolve("acli.yaml"), "version: 1\nproject:\n  name: Demo\n")
        val beforeInvalid = snapshotTree(invalid)
        val invalidError = assertFailsWith<InvalidMigrationSourceException> {
            service.migrate(invalid, dryRun = false)
        }
        assertContains(invalidError.message.orEmpty(), "invalid and cannot be migrated")
        assertEquals(beforeInvalid, snapshotTree(invalid))
    }

    @Test
    fun `applies multi-step migration chain through the safe plan`() = withTempDir { temp ->
        val target = newProject(temp.resolve("multi"))
        val config = target.resolve("acli.yaml")
        val original = "version: 1\n# synthetic config\nproject:\n  name: Demo\n"
        Files.writeString(config, original)
        val steps = listOf(
            TextStep("step-1-2", 1, 2) { content -> content.replace("version: 1", "version: 2") + "# step-1-2\n" },
            TextStep("step-2-3", 2, 3) { content -> content.replace("version: 2", "version: 3") + "# step-2-3\n" },
        )
        val validator = ConfigMigrationValidator { content ->
            if (content.contains("version: 1") || content.contains("version: 3")) emptyList() else listOf("bad version")
        }
        val multiStepService = MigrateProjectService(
            planBuilder = GenerationPlanBuilder(),
            applier = GenerationPlanApplier(),
            engine = ConfigMigrationEngine(MigrationCatalog(steps), validator),
            postApplyValidator = MigrationPostApplyValidator { _, _ -> emptyList() },
        )

        val result = multiStepService.migrate(target, dryRun = false)

        assertTrue(result.applied)
        assertEquals(1, result.plan.currentVersion)
        assertEquals(3, result.plan.targetVersion)
        assertEquals(listOf("step-1-2", "step-2-3"), result.plan.steps.map { it.id })
        assertEquals(
            listOf(
                "create acli.yaml.v1.bak: Back up acli.yaml before migration",
                "update acli.yaml: Migrate acli.yaml v1 -> v3 (Test step 1 -> 2, Test step 2 -> 3)",
            ),
            result.changePlan.preview(),
        )
        val migrated = Files.readString(config)
        assertContains(migrated, "version: 3")
        assertContains(migrated, "# step-1-2")
        assertContains(migrated, "# step-2-3")
        assertEquals(original, Files.readString(target.resolve("acli.yaml.v1.bak")))
    }

    @Test
    fun `blocks invalid migrated output before writing`() = withTempDir { temp ->
        val target = newProject(temp.resolve("bad-step"))
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V1_CONFIG)
        val before = snapshotTree(target)
        val badStep = TextStep("broken-1-2", 1, 2) { content ->
            content.replace("version: 1", "version: 2") + "\nnot a mapping\n"
        }
        val badService = MigrateProjectService(
            GenerationPlanBuilder(),
            GenerationPlanApplier(),
            engine = ConfigMigrationEngine(MigrationCatalog(listOf(badStep))),
        )

        val error = assertFailsWith<MigrationValidationException> {
            badService.migrate(target, dryRun = false)
        }

        assertContains(error.message.orEmpty(), "produced an invalid acli.yaml")
        assertEquals(before, snapshotTree(target))
    }

    @Test
    fun `rolls back applied changes when post-apply validation fails`() = withTempDir { temp ->
        val target = newProject(temp.resolve("rollback"))
        val config = target.resolve("acli.yaml")
        Files.writeString(config, V1_CONFIG)
        val before = snapshotTree(target)
        val failingService = MigrateProjectService(
            planBuilder = GenerationPlanBuilder(),
            applier = GenerationPlanApplier(),
            postApplyValidator = MigrationPostApplyValidator { _, _ -> listOf("Simulated validation failure") },
        )

        val result = failingService.migrate(target, dryRun = false)

        assertFalse(result.applied)
        assertTrue(result.rolledBack)
        assertFalse(result.alreadyCurrent)
        assertEquals(listOf("Simulated validation failure"), result.validationErrors)
        assertEquals(null, result.backupRelativePath)
        assertEquals(2, result.changePlan.changes.size)
        assertEquals(before, snapshotTree(target))
        assertEquals(V1_CONFIG, Files.readString(config))
        assertFalse(Files.exists(target.resolve("acli.yaml.v1.bak")))
    }

    private fun newProject(target: Path): Path {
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

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    val relative = root.relativize(file).toString().replace('\\', '/')
                    relative to java.security.MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(file))
                        .joinToString("") { "%02x".format(it) }
                }
        }

    private class TextStep(
        id: String,
        from: Int,
        to: Int,
        private val transform: (String) -> String,
    ) : ConfigMigrationStep {
        override val info = ConfigMigrationStepInfo(
            id = id,
            fromVersion = from,
            toVersion = to,
            title = "Test step $from -> $to",
            description = "Test migration step $from -> $to.",
        )

        override fun migrate(content: String): String = transform(content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-migrate-service-test-")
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

        val V3_CONFIG = """
            # ACLI project configuration.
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
