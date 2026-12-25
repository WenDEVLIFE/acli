package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.RemediationStatus
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RemediationServiceTest {

    private val inspector = ProjectInspector()
    private val doctorService = DoctorService(inspector, ValidateProjectService(inspector))
    private val service = RemediationService(inspector = inspector, doctorService = doctorService)
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation is not used in remediation tests") },
    )
    private val initializer = InitProjectService(inspector, ProjectFileWriter())

    @Test
    fun `dry run writes nothing and apply updates only the mismatched config field`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val original = Files.readString(config)
        val mismatched = original
            .replace("  name: \"Demo App\"", "  # keep this comment\n  name: \"Wrong App\" # inline note")
            .replace("  minSdk: 24", "  minSdk: 21")
        Files.writeString(config, mismatched)

        val dryRun = service.remediate(target, dryRun = true)

        assertTrue(dryRun.dryRun)
        assertFalse(dryRun.applied)
        assertFalse(dryRun.rolledBack)
        assertTrue(dryRun.changes.any { it.contains("align project.name to 'Demo App'") })
        assertTrue(dryRun.changes.any { it.contains("align android.minSdk to '24'") })
        assertEquals(mismatched, Files.readString(config))
        assertEquals(
            RemediationStatus.FIXABLE,
            dryRun.actions.single { it.field == "project.name" }.status,
        )

        val applied = service.remediate(target)

        assertTrue(applied.applied)
        assertFalse(applied.rolledBack)
        assertTrue(applied.findings.isEmpty())
        assertEquals(
            RemediationStatus.APPLIED,
            applied.actions.single { it.field == "project.name" }.status,
        )
        assertEquals(
            RemediationStatus.APPLIED,
            applied.actions.single { it.field == "android.minSdk" }.status,
        )
        val updated = Files.readString(config)
        assertContains(updated, "# keep this comment")
        assertContains(updated, "  name: \"Demo App\" # inline note")
        assertContains(updated, "  minSdk: 24")
        assertEquals(mismatched.replace("\"Wrong App\"", "\"Demo App\"").replace("minSdk: 21", "minSdk: 24"), updated)

        val rerun = service.remediate(target)
        assertFalse(rerun.applied)
        assertFalse(rerun.rolledBack)
        assertTrue(rerun.changes.isEmpty())
        assertEquals(updated, Files.readString(config))
    }

    @Test
    fun `rolls back byte for byte when post apply validation fails`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val mismatched = Files.readString(config).replace("  name: \"Demo App\"", "  name: \"Wrong App\"")
        Files.writeString(config, mismatched)
        val failingService = RemediationService(
            inspector = inspector,
            doctorService = doctorService,
            postApplyValidator = RemediationPostApplyValidator { _, _, _ -> "Simulated post-apply validation failure." },
        )

        val result = failingService.remediate(target)

        assertFalse(result.applied)
        assertTrue(result.rolledBack)
        val message = assertNotNull(result.failureMessage)
        assertContains(message, "Simulated post-apply validation failure")
        assertContains(message, "acli.yaml was restored")
        assertEquals(mismatched, Files.readString(config))
        assertEquals(
            RemediationStatus.SKIPPED,
            result.actions.single { it.field == "project.name" }.status,
        )
        assertTrue(result.findings.any { it.ruleId == "config-mismatch" })
    }

    @Test
    fun `schema v1 package mismatch is reported not auto fixable and writes nothing`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val v1 = Files.readString(config)
            .replace("version: 2", "version: 1")
            .replace("  namespace: \"com.example.demo\"\n", "")
            .replace("  package: \"com.example.demo\"", "  package: \"com.example.old\"")
        Files.writeString(config, v1)

        val result = service.remediate(target)

        assertFalse(result.applied)
        assertFalse(result.rolledBack)
        assertTrue(result.changes.isEmpty())
        assertEquals(v1, Files.readString(config))
        val action = result.actions.single { it.ruleId == "config-mismatch" && it.field == "project.package" }
        assertEquals(RemediationStatus.NOT_AUTO_FIXABLE, action.status)
        assertContains(action.reason.orEmpty(), "acli migrate")
    }

    private fun newProjectWithConfig(temp: Path): Path {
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

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-remediation-service-test-")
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
