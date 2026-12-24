package wendev.acli.core.application

import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileEditor
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.BuildValidationResult
import wendev.acli.core.domain.BuildValidationStatus
import wendev.acli.core.domain.DependencyEditConflictException
import wendev.acli.core.domain.InvalidDependencyInputException
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.dependency.DependencyEditPlanner
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DependencyEditServiceTest {

    private val validator = FakeBuildValidator()
    private val service = DependencyEditService(
        ProjectInspector(),
        DependencyEditPlanner(),
        ProjectFileEditor(),
        validator,
    )
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val spec = ProjectSpec(
        projectName = "Demo App",
        packageName = "com.example.demo",
        applicationId = "com.example.demo",
        language = ProjectLanguage.KOTLIN,
        ui = UiToolkit.COMPOSE,
    )

    @Test
    fun `adds updates and removes literal dependency preserving other content`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val original = Files.readString(buildFile)

        val added = service.addDependency(
            target = target,
            coordinate = "com.example:extra:1.0",
            module = null,
            configuration = "implementation",
            dryRun = false,
            validate = false,
        )

        assertTrue(added.applied)
        assertFalse(added.rolledBack)
        assertEquals(1, added.plan.edits.size)
        assertContains(added.plan.edits.single().description, "Add implementation(\"com.example:extra:1.0\")")
        val afterAdd = Files.readString(buildFile)
        assertContains(afterAdd, "    implementation(\"com.example:extra:1.0\")")
        assertContains(afterAdd, "implementation(libs.androidx.core.ktx)")
        assertTrue(afterAdd.length > original.length)

        val updated = service.updateDependency(
            target = target,
            artifact = "com.example:extra",
            newVersion = "1.1",
            module = null,
            configuration = "implementation",
            dryRun = false,
            validate = false,
        )

        assertTrue(updated.applied)
        val afterUpdate = Files.readString(buildFile)
        assertContains(afterUpdate, "implementation(\"com.example:extra:1.1\")")
        assertFalse(afterUpdate.contains("com.example:extra:1.0"))

        val removed = service.removeDependency(
            target = target,
            coordinate = "com.example:extra:1.1",
            module = null,
            configuration = "implementation",
            dryRun = false,
            validate = false,
        )

        assertTrue(removed.applied)
        val afterRemove = Files.readString(buildFile)
        assertFalse(afterRemove.contains("com.example:extra"))
        assertContains(afterRemove, "implementation(libs.androidx.core.ktx)")
    }

    @Test
    fun `dry run plans changes without writing files`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val original = Files.readString(buildFile)

        val result = service.addDependency(
            target = target,
            coordinate = "com.example:extra:1.0",
            module = null,
            configuration = "implementation",
            dryRun = true,
            validate = false,
        )

        assertTrue(result.dryRun)
        assertFalse(result.applied)
        assertEquals(original, Files.readString(buildFile))
        assertContains(result.plan.summary().single(), "Add implementation(\"com.example:extra:1.0\")")
        assertEquals(0, validator.calls)
    }

    @Test
    fun `refuses duplicates invalid inputs and missing module`() = withTempDir { temp ->
        val target = newProject(temp)
        service.addDependency(target, "com.example:extra:1.0", null, "implementation", false, false)
        val buildFile = target.resolve("app/build.gradle.kts")
        val snapshot = Files.readString(buildFile)

        assertFailsWith<DependencyEditConflictException> {
            service.addDependency(target, "com.example:extra:1.0", null, "implementation", false, false)
        }
        assertEquals(snapshot, Files.readString(buildFile))

        assertFailsWith<InvalidDependencyInputException> {
            service.addDependency(target, "not-a-coordinate", null, "implementation", false, false)
        }
        assertFailsWith<InvalidDependencyInputException> {
            service.addDependency(target, "com.example:extra:1.0", null, "bad config", false, false)
        }
        assertFailsWith<InvalidDependencyInputException> {
            service.addDependency(target, "com.example:extra:1.+", null, "implementation", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.updateDependency(target, "com.example:missing", "2.0", null, "implementation", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.removeDependency(target, "com.example:missing:1.0", null, "implementation", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.addDependency(target, "com.example:extra:1.0", ":missing", "implementation", false, false)
        }
    }

    @Test
    fun `creates dependencies block when absent and supports multi-module selector`() = withTempDir { temp ->
        val target = temp.resolve("multi")
        Files.createDirectories(target.resolve("app"))
        Files.createDirectories(target.resolve("core"))
        Files.writeString(target.resolve("settings.gradle.kts"), "include(\":app\", \":core\")\n")
        Files.writeString(
            target.resolve("app/build.gradle.kts"),
            "plugins {\n    id(\"com.android.application\") version \"9.5.3\"\n}\n",
        )
        Files.writeString(
            target.resolve("core/build.gradle.kts"),
            "plugins {\n    id(\"com.android.library\") version \"9.5.3\"\n}\n",
        )

        assertFailsWith<InvalidDependencyInputException> {
            service.addDependency(target, "com.example:core:1.0", null, "implementation", false, false)
        }

        val result = service.addDependency(target, "com.example:core:1.0", ":core", "implementation", false, false)

        assertTrue(result.applied)
        val coreBuild = Files.readString(target.resolve("core/build.gradle.kts"))
        assertContains(coreBuild, "dependencies {\n    implementation(\"com.example:core:1.0\")\n}")
        assertFalse(Files.readString(target.resolve("app/build.gradle.kts")).contains("com.example:core"))
    }

    @Test
    fun `adds updates and removes catalog entries including version refs`() = withTempDir { temp ->
        val target = newProject(temp)
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        val original = Files.readString(catalogFile)

        val added = service.addCatalogEntry(target, "com.example:extra:1.2.3", "extraLib", false, false)

        assertTrue(added.applied)
        val afterAdd = Files.readString(catalogFile)
        assertContains(afterAdd, "extraLib = { module = \"com.example:extra\", version = \"1.2.3\" }")
        assertTrue(afterAdd.contains("androidx-core-ktx ="))
        assertTrue(original.isNotEmpty())

        val inlineUpdated = service.updateCatalogEntry(target, "extraLib", "1.2.4", false, false)
        assertTrue(inlineUpdated.applied)
        val afterInline = Files.readString(catalogFile)
        assertContains(afterInline, "extraLib = { module = \"com.example:extra\", version = \"1.2.4\" }")

        val refUpdated = service.updateCatalogEntry(target, "androidx-core-ktx", "1.17.0", false, false)
        assertTrue(refUpdated.applied)
        val afterRef = Files.readString(catalogFile)
        assertContains(afterRef, "coreKtx = \"1.17.0\"")
        assertContains(afterRef, "version.ref = \"coreKtx\"")

        val removed = service.removeCatalogEntry(target, "extraLib", false, false)
        assertTrue(removed.applied)
        assertFalse(Files.readString(catalogFile).contains("extraLib"))
    }

    @Test
    fun `refuses catalog duplicate module declared in plain string form`() = withTempDir { temp ->
        val target = newProject(temp)
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        val original = Files.readString(catalogFile)
        Files.writeString(
            catalogFile,
            original.replaceFirst(
                "[libraries]",
                "[libraries]\nplainOkio = \"com.squareup.okio:okio:3.9.0\"",
            ),
        )
        val before = Files.readString(catalogFile)

        assertFailsWith<DependencyEditConflictException> {
            service.addCatalogEntry(target, "com.squareup.okio:okio:3.9.0", "okio2", false, false)
        }
        assertEquals(before, Files.readString(catalogFile))
    }

    @Test
    fun `refuses catalog duplicates malformed syntax and versionless updates`() = withTempDir { temp ->
        val target = newProject(temp)
        service.addCatalogEntry(target, "com.example:extra:1.2.3", "extraLib", false, false)
        val catalogFile = target.resolve("gradle/libs.versions.toml")
        val before = Files.readString(catalogFile)

        assertFailsWith<DependencyEditConflictException> {
            service.addCatalogEntry(target, "com.example:other:2.0", "extraLib", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.addCatalogEntry(target, "com.example:extra:2.0", "otherAlias", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.updateCatalogEntry(target, "missingAlias", "1.0.0", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.updateCatalogEntry(target, "androidx-compose-ui", "1.0.0", false, false)
        }
        assertFailsWith<DependencyEditConflictException> {
            service.removeCatalogEntry(target, "missingAlias", false, false)
        }
        assertFailsWith<InvalidDependencyInputException> {
            service.addCatalogEntry(target, "com.example:extra:1.0", "bad alias", false, false)
        }
        assertEquals(before, Files.readString(catalogFile))

        val malformed = temp.resolve("malformed")
        Files.createDirectories(malformed.resolve("gradle"))
        Files.writeString(malformed.resolve("settings.gradle.kts"), "rootProject.name = \"bad\"\n")
        Files.writeString(malformed.resolve("gradle/libs.versions.toml"), "[libraries]\nbroken line without equals\n")
        assertFailsWith<DependencyEditConflictException> {
            service.addCatalogEntry(malformed, "com.example:extra:1.0", "extraLib", false, false)
        }
    }

    @Test
    fun `validation failure rolls back applied edits`() = withTempDir { temp ->
        val target = newProject(temp)
        val buildFile = target.resolve("app/build.gradle.kts")
        val original = Files.readString(buildFile)
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Gradle wrapper exited with code 1",
        )

        val result = service.addDependency(target, "com.example:extra:1.0", null, "implementation", false, true)

        assertFalse(result.applied)
        assertTrue(result.rolledBack)
        assertNotNull(result.buildValidation)
        assertEquals(BuildValidationStatus.FAILED, result.buildValidation?.status)
        assertEquals(1, validator.calls)
        assertEquals(original, Files.readString(buildFile))
    }

    @Test
    fun `validation passes or is not run keeps applied edits`() = withTempDir { temp ->
        val passedTarget = newProject(temp.resolve("passed"))
        validator.result = BuildValidationResult.passed(listOf("gradlew.bat", "assembleDebug"))
        validator.calls = 0
        val passed = service.addDependency(passedTarget, "com.example:extra:1.0", null, "implementation", false, true)
        assertTrue(passed.applied)
        assertFalse(passed.rolledBack)
        assertEquals(BuildValidationStatus.PASSED, passed.buildValidation?.status)
        assertEquals(1, validator.calls)

        val notRunTarget = newProject(temp.resolve("not-run"))
        validator.result = BuildValidationResult.notRun("Android SDK is not configured")
        validator.calls = 0
        val notRun = service.addDependency(notRunTarget, "com.example:extra:1.0", null, "implementation", false, true)
        assertTrue(notRun.applied)
        assertFalse(notRun.rolledBack)
        assertEquals(BuildValidationStatus.NOT_RUN, notRun.buildValidation?.status)
        assertEquals(1, validator.calls)
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
        creator.create(CreateProjectRequest(target, spec))
        return target
    }

    private class FakeBuildValidator : BuildValidator {
        var result: BuildValidationResult = BuildValidationResult.passed(emptyList())
        var calls = 0

        override fun validate(targetDirectory: Path): BuildValidationResult {
            calls++
            return result
        }
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-dependency-edit-service-test-")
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
