package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.GenerationPlanApplier
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.configuration.AcliConfigLoader
import wendev.acli.core.configuration.ConfigConsistencyChecker
import wendev.acli.core.configuration.ConfigLoadResult
import wendev.acli.core.domain.GenerationConflictException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.RemediationStatus
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.TemplateVersions
import wendev.acli.engines.project.ProjectInspector
import wendev.acli.engines.remediation.RemediationPlanner
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        val v1 = """
            version: 1
            project:
              name: "Demo App"
              package: "com.example.old"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose
            templates:
              set: default
            generation:
              tests: true
        """.trimIndent() + "\n"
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

    @Test
    fun `applies all catalogue v1 scalar fields while preserving unquoted and quoted styles`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val wrongConfig = """
            version: 2
            project:
              name: "Wrong App"
              package: "com.example.demo"
              namespace: com.example.wrong
              applicationId: "com.example.wrong"
              language: java
              ui: xml
            build:
              gradle: "1.0.0"
              agp: "1.0.0"
              kotlin: "1.0.0"
            android:
              compileSdk: 30
              minSdk: 21
              targetSdk: 30
            templates:
              set: default
            generation:
              tests: true
        """.trimIndent() + "\n"
        Files.writeString(config, wrongConfig)

        val result = service.remediate(target)

        assertTrue(result.applied)
        assertFalse(result.rolledBack)
        assertTrue(result.findings.isEmpty())
        val appliedFields = result.actions
            .filter { it.status == RemediationStatus.APPLIED }
            .map { it.field }
            .sorted()
        assertEquals(
            listOf(
                "android.compileSdk",
                "android.minSdk",
                "android.targetSdk",
                "build.agp",
                "build.gradle",
                "build.kotlin",
                "project.applicationId",
                "project.language",
                "project.name",
                "project.namespace",
                "project.ui",
            ),
            appliedFields,
        )
        val expected = wrongConfig
            .replace("name: \"Wrong App\"", "name: \"Demo App\"")
            .replace("namespace: com.example.wrong", "namespace: com.example.demo")
            .replace("applicationId: \"com.example.wrong\"", "applicationId: \"com.example.demo\"")
            .replace("language: java", "language: kotlin")
            .replace("ui: xml", "ui: compose")
            .replace("  gradle: \"1.0.0\"", "  gradle: \"${TemplateVersions.GRADLE}\"")
            .replace("  agp: \"1.0.0\"", "  agp: \"${TemplateVersions.AGP}\"")
            .replace("  kotlin: \"1.0.0\"", "  kotlin: \"${TemplateVersions.KOTLIN}\"")
            .replace("compileSdk: 30", "compileSdk: ${TemplateVersions.COMPILE_SDK}")
            .replace("minSdk: 21", "minSdk: ${TemplateVersions.MIN_SDK}")
            .replace("targetSdk: 30", "targetSdk: ${TemplateVersions.TARGET_SDK}")
        assertEquals(expected, Files.readString(config))
    }

    @Test
    fun `conflict after planning refuses apply and leaves modified file untouched`() = withTempDir { temp ->
        val target = newProjectWithConfig(temp)
        val config = target.resolve("acli.yaml")
        val mismatched = Files.readString(config).replace("  name: \"Demo App\"", "  name: \"Wrong App\"")
        Files.writeString(config, mismatched)
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        val loaded = assertNotNull(AcliConfigLoader().loadFile(config) as? ConfigLoadResult.Valid)
        val mismatches = ConfigConsistencyChecker().compare(loaded.configuration, snapshot)
        val findings = doctorService.diagnoseSnapshot(root, snapshot)
        val plan = RemediationPlanner().plan(root, snapshot, loaded.configuration, mismatches, findings)
        assertEquals(1, plan.changePlan.changes.size)
        val concurrentEdit = mismatched.replace("\"Wrong App\"", "\"Edited Meanwhile\"")
        Files.writeString(config, concurrentEdit)

        assertFailsWith<GenerationConflictException> {
            GenerationPlanApplier().apply(target, plan.changePlan)
        }

        assertEquals(concurrentEdit, Files.readString(config))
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
