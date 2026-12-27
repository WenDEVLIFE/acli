package wendev.acli.engines.migration

import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.ConfigMigrationStepInfo
import wendev.acli.core.domain.InvalidMigrationSourceException
import wendev.acli.core.domain.MigrationValidationException
import wendev.acli.core.domain.UnsupportedSchemaVersionException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConfigMigrationEngineTest {

    private val engine = ConfigMigrationEngine()
    private val loader = AcliConfigLoader()

    @Test
    fun `plans schema version 1 to 4 migration preserving comments and unrelated content`() {
        val original = """
            # ACLI project configuration.
            version: 1 # schema version

            project:
              # keep this comment
              name: "Demo App"
              package: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            build:
              gradle: "9.6.0"

            templates:
              set: default

            generation:
              tests: true
        """.trimIndent() + "\n"

        val plan = engine.plan(original)

        assertTrue(plan.required)
        assertEquals(1, plan.currentVersion)
        assertEquals(4, plan.targetVersion)
        assertEquals(
            listOf("config-v1-to-v2-namespace", "config-v2-to-v3-structure", "config-v3-to-v4-backend"),
            plan.steps.map { it.id },
        )
        assertEquals("acli.yaml.v1.bak", plan.backupRelativePath)
        assertEquals(original, plan.originalContent)

        val migrated = plan.migratedContent
        assertContains(migrated, "# ACLI project configuration.")
        assertContains(migrated, "version: 4 # schema version")
        assertContains(migrated, "  # keep this comment\n  name: \"Demo App\"\n  package: \"com.example.demo\"\n  namespace: \"com.example.demo\"\n  applicationId: \"com.example.demo\"")
        assertContains(
            migrated,
            "structure:\n  database: none\n  networking: none\n  di: none\n  stateManagement: none\n  backend: none",
        )
        assertContains(migrated, "build:\n  gradle: \"9.6.0\"")
        assertContains(migrated, "templates:\n  set: default")
        assertContains(migrated, "generation:\n  tests: true")
        assertFalse(migrated.contains("version: 1"))

        val loaded = assertIs<ConfigLoadResult.Valid>(loader.loadText(migrated)).configuration
        assertEquals(4, loaded.version)
        assertEquals("com.example.demo", loaded.project.namespace)
        assertEquals("Demo App", loaded.project.name)
        assertEquals("none", loaded.structure?.backend?.id)

        val current = engine.plan(migrated)
        assertFalse(current.required)
        assertTrue(current.steps.isEmpty())
        assertEquals(4, current.currentVersion)
        assertEquals(4, current.targetVersion)
        assertEquals(null, current.backupRelativePath)
        assertEquals(migrated, current.migratedContent)
    }

    @Test
    fun `migrates schema version 2 to 4 adding structure and backend before templates preserving comments`() {
        val original = """
            # keep header
            version: 2

            project:
              name: "Demo App"
              package: "com.example.demo"
              namespace: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            # keep templates comment
            templates:
              set: default
        """.trimIndent() + "\n"

        val plan = engine.plan(original)

        assertTrue(plan.required)
        assertEquals(2, plan.currentVersion)
        assertEquals(4, plan.targetVersion)
        assertEquals(listOf("config-v2-to-v3-structure", "config-v3-to-v4-backend"), plan.steps.map { it.id })
        assertEquals("acli.yaml.v2.bak", plan.backupRelativePath)
        val migrated = plan.migratedContent
        assertContains(migrated, "# keep header")
        assertContains(migrated, "version: 4")
        assertContains(migrated, "# keep templates comment")
        assertContains(
            migrated,
            "structure:\n  database: none\n  networking: none\n  di: none\n  stateManagement: none\n  backend: none\n\ntemplates:",
        )
        val loaded = assertIs<ConfigLoadResult.Valid>(loader.loadText(migrated)).configuration
        assertEquals(4, loaded.version)
        assertEquals("com.example.demo", loaded.project.namespace)
        assertTrue(loaded.structure != null)
        assertEquals("none", loaded.structure.backend.id)
    }

    @Test
    fun `migrates schema version 3 to 4 inserting backend after stateManagement`() {
        val original = """
            # keep header
            version: 3 # schema version

            project:
              name: "Demo App"
              package: "com.example.demo"
              namespace: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            structure:
              database: room
              networking: ktor
              di: hilt
              # keep state comment
              stateManagement: orbit

            templates:
              set: default
        """.trimIndent().replace("\n", "\r\n") + "\r\n"

        val plan = engine.plan(original)

        assertTrue(plan.required)
        assertEquals(3, plan.currentVersion)
        assertEquals(4, plan.targetVersion)
        assertEquals(listOf("config-v3-to-v4-backend"), plan.steps.map { it.id })
        assertEquals("acli.yaml.v3.bak", plan.backupRelativePath)
        val migrated = plan.migratedContent
        assertTrue(migrated.contains("\r\n"), "CRLF line endings must be preserved")
        assertFalse(migrated.replace("\r\n", "").contains("\n"))
        assertContains(migrated, "version: 4 # schema version\r\n")
        assertContains(migrated, "# keep state comment\r\n  stateManagement: orbit\r\n  backend: none\r\n")
        val loaded = assertIs<ConfigLoadResult.Valid>(loader.loadText(migrated)).configuration
        assertEquals(4, loaded.version)
        assertEquals("room", loaded.structure?.database?.id)
        assertEquals("ktor", loaded.structure?.networking?.id)
        assertEquals("hilt", loaded.structure?.di?.id)
        assertEquals("orbit", loaded.structure?.stateManagement?.id)
        assertEquals("none", loaded.structure?.backend?.id)

        val current = engine.plan(migrated)
        assertFalse(current.required)
        assertEquals(4, current.currentVersion)
    }

    @Test
    fun `refuses invalid v3 sources and malformed structure for backend migration`() {
        val v3WithBackend = """
            version: 3
            project:
              name: Demo
              package: com.example.demo
              namespace: com.example.demo
              applicationId: com.example.demo
              language: kotlin
              ui: compose
            structure:
              database: none
              networking: none
              di: none
              stateManagement: none
              backend: firebase
        """.trimIndent() + "\n"
        val sourceError = assertFailsWith<InvalidMigrationSourceException> { engine.plan(v3WithBackend) }
        assertContains(sourceError.message.orEmpty(), "structure.backend")

        val v4MissingBackend = """
            version: 4
            project:
              name: Demo
              package: com.example.demo
              namespace: com.example.demo
              applicationId: com.example.demo
              language: kotlin
              ui: compose
            structure:
              database: none
              networking: none
              di: none
              stateManagement: none
        """.trimIndent() + "\n"
        val v4Error = assertFailsWith<InvalidMigrationSourceException> { engine.plan(v4MissingBackend) }
        assertContains(v4Error.message.orEmpty(), "structure.backend")

        val step = AddBackendSelectionMigration()
        assertFailsWith<InvalidMigrationSourceException> {
            step.migrate("version: 3\nproject:\n  name: Demo\n")
        }
        assertFailsWith<InvalidMigrationSourceException> {
            step.migrate("version: 3\nstructure:\n  database: none\n")
        }
        assertFailsWith<InvalidMigrationSourceException> {
            step.migrate("version: 3\nstructure:\n  stateManagement: none\n  backend: firebase\n")
        }
        assertEquals(
            listOf("config-v3-to-v4-backend"),
            MigrationCatalog.builtin().entries.filter { it.fromVersion == 3 }.map { it.id },
        )
    }

    @Test
    fun `refuses newer unknown missing and invalid schema sources`() {
        val v5 = """
            version: 5
            project:
              name: Demo
              package: com.example.demo
              namespace: com.example.demo
              applicationId: com.example.demo
              language: kotlin
              ui: compose
        """.trimIndent() + "\n"
        val newer = assertFailsWith<UnsupportedSchemaVersionException> { engine.plan(v5) }
        assertContains(newer.message.orEmpty(), "newer than supported")
        assertContains(newer.message.orEmpty(), "latest supported: 4")
        assertContains(newer.message.orEmpty(), "No changes were made")

        val v0 = "version: 0\nproject:\n  name: Demo\n"
        val older = assertFailsWith<UnsupportedSchemaVersionException> { engine.plan(v0) }
        assertContains(older.message.orEmpty(), "oldest supported: 1")

        val missingVersion = "project:\n  name: Demo\n"
        val invalid = assertFailsWith<InvalidMigrationSourceException> { engine.plan(missingVersion) }
        assertContains(invalid.message.orEmpty(), "valid integer 'version'")

        val invalidV1 = """
            version: 1
            project:
              name: Demo
              package: com.example.demo
              language: kotlin
              ui: compose
        """.trimIndent() + "\n"
        val sourceError = assertFailsWith<InvalidMigrationSourceException> { engine.plan(invalidV1) }
        assertContains(sourceError.message.orEmpty(), "invalid and cannot be migrated")
        assertContains(sourceError.message.orEmpty(), "project.applicationId")
        assertContains(sourceError.message.orEmpty(), "No changes were made")

        val invalidV2 = """
            version: 2
            project:
              name: Demo
              package: com.example.demo
              applicationId: com.example.demo
              language: kotlin
              ui: compose
        """.trimIndent() + "\n"
        val v2Error = assertFailsWith<InvalidMigrationSourceException> { engine.plan(invalidV2) }
        assertContains(v2Error.message.orEmpty(), "project.namespace")
    }

    @Test
    fun `supports multi-step migration chains with contiguous ordered steps`() {
        val stepOne = TextStep("step-1-2", 1, 2) { content ->
            content.replace("version: 1", "version: 2").trimEnd() + "\n# migrated-1-2\n"
        }
        val stepTwo = TextStep("step-2-3", 2, 3) { content ->
            content.replace("version: 2", "version: 3").trimEnd() + "\n# migrated-2-3\n"
        }
        val catalog = MigrationCatalog(listOf(stepTwo, stepOne))
        val validator = ConfigMigrationValidator { content ->
            if (content.contains("version: 1") || content.contains("version: 2") || content.contains("version: 3")) {
                emptyList()
            } else {
                listOf("unexpected version")
            }
        }
        val multiStepEngine = ConfigMigrationEngine(catalog, validator)
        val v1 = "version: 1\n# config\n"

        assertEquals(listOf("step-1-2", "step-2-3"), multiStepEngine.steps.map { it.id })
        assertEquals(1, catalog.earliestVersion)
        assertEquals(3, catalog.latestVersion)

        val plan = multiStepEngine.plan(v1)
        assertTrue(plan.required)
        assertEquals(1, plan.currentVersion)
        assertEquals(3, plan.targetVersion)
        assertEquals(listOf("step-1-2", "step-2-3"), plan.steps.map { it.id })
        assertEquals("acli.yaml.v1.bak", plan.backupRelativePath)
        assertContains(plan.migratedContent, "version: 3")
        assertContains(plan.migratedContent, "# migrated-1-2")
        assertContains(plan.migratedContent, "# migrated-2-3")

        val fromV2 = multiStepEngine.plan("version: 2\n# config\n")
        assertEquals(listOf("step-2-3"), fromV2.steps.map { it.id })
        assertEquals(2, fromV2.currentVersion)
        assertEquals(3, fromV2.targetVersion)

        val current = multiStepEngine.plan("version: 3\n# config\n")
        assertFalse(current.required)
        assertTrue(current.steps.isEmpty())
    }

    @Test
    fun `rejects invalid migrated output and catalog misconfiguration`() {
        val brokenStep = TextStep("broken-1-2", 1, 2) { content ->
            content.replace("version: 1", "version: 2") + "\nbroken YAML line\n"
        }
        val brokenEngine = ConfigMigrationEngine(MigrationCatalog(listOf(brokenStep)))
        val validV1 = "version: 1\nproject:\n  name: Demo\n  package: com.example.demo\n  applicationId: com.example.demo\n  language: kotlin\n  ui: compose\n"

        val invalidOutput = assertFailsWith<MigrationValidationException> { brokenEngine.plan(validV1) }
        assertContains(invalidOutput.message.orEmpty(), "produced an invalid acli.yaml")
        assertContains(invalidOutput.message.orEmpty(), "No changes were made")

        val noBumpStep = TextStep("nobump-1-2", 1, 2) { content -> content }
        val noBumpEngine = ConfigMigrationEngine(MigrationCatalog(listOf(noBumpStep)))
        val notReached = assertFailsWith<MigrationValidationException> { noBumpEngine.plan(validV1) }
        assertContains(notReached.message.orEmpty(), "did not reach schema version 2")

        assertFailsWith<IllegalArgumentException> {
            MigrationCatalog(emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            MigrationCatalog(
                listOf(
                    TextStep("a", 1, 2) { it },
                    TextStep("b", 3, 4) { it },
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            MigrationCatalog(
                listOf(
                    TextStep("a", 1, 2) { it },
                    TextStep("a", 2, 3) { it },
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            MigrationCatalog(listOf(TextStep("bad", 1, 3) { it }))
        }
    }

    @Test
    fun `reads only top-level integer versions`() {
        assertEquals(1, declaredSchemaVersion("version: 1\n"))
        assertEquals(2, declaredSchemaVersion("version: 2 # trailing comment\n"))
        assertEquals(null, declaredSchemaVersion("project:\n  version: 2\n"))
        assertEquals(null, declaredSchemaVersion("version: \"2\"\n"))
        assertEquals(null, declaredSchemaVersion("# version: 2\n"))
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
}
