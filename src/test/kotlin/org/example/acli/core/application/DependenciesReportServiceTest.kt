package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DependenciesReportServiceTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val service = DependenciesReportService(ProjectInspector())
    private val spec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `report is read-only and leaves project files unchanged`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        val before = snapshotTree(target)

        val report = service.report(target)

        assertTrue(report.modules.single().dependencies.isNotEmpty())
        assertTrue(report.findings.isEmpty())
        assertTrue(snapshotTree(target) == before, "Dependencies report modified project files")
    }

    @Test
    fun `fails for missing target`() = withTempDir { temp ->
        assertFailsWith<org.example.acli.engines.project.ProjectInspectionException> {
            service.report(temp.resolve("missing"))
        }
    }

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }.toList().associate { file ->
                val relative = root.relativize(file).toString().replace('\\', '/')
                relative to MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(file))
                    .joinToString("") { "%02x".format(it) }
            }
        }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-deps-service-test-")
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
