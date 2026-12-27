package wendev.acli.engines.dependency

import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.Fact
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.TemplateVersions
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DependencyReportBuilderTest {

    private val builder = DependencyReportBuilder()
    private val inspector = ProjectInspector()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `reports generated project dependencies with resolved coordinates and no findings`() = withTempDir { temp ->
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

        val report = builder.build(inspector.inspect(target))

        assertEquals(1, report.modules.size)
        val module = report.modules.single()
        assertEquals(":app", module.moduleName)
        assertEquals("app", module.directory)
        val byDeclaration = module.dependencies.associateBy { it.declaration }

        assertEquals(
            "androidx.core:core-ktx:${TemplateVersions.CORE_KTX}",
            detectedValue(byDeclaration.getValue("libs.androidx.core.ktx")),
        )
        assertEquals(
            "androidx.compose:compose-bom:${TemplateVersions.COMPOSE_BOM}",
            detectedValue(byDeclaration.getValue("platform(libs.androidx.compose.bom)")),
        )
        assertEquals("junit:junit:${TemplateVersions.JUNIT}", detectedValue(byDeclaration.getValue("libs.junit")))

        val catalogPresent = report.catalog.present as Fact.Detected
        assertEquals(true, catalogPresent.value)
        assertTrue(report.catalog.libraries.any { it.alias == "androidx-compose-bom" })
        assertContains(report.catalog.versions.keys, "composeBom")
        assertTrue(report.findings.isEmpty(), "Expected no findings but was ${report.findings}")
    }

    @Test
    fun `splits plain string catalog entries into module and version`() = withTempDir { temp ->
        val target = temp.resolve("plain-catalog")
        write(target, "settings.gradle.kts", "rootProject.name = \"plain-catalog\"\n")
        write(
            target,
            "gradle/libs.versions.toml",
            """
            [libraries]
            plainOkio = "com.squareup.okio:okio:3.9.0"
            """.trimIndent(),
        )
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation(libs.plainOkio)
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))
        val library = report.catalog.libraries.single()
        val dependency = report.modules.single().dependencies.single()

        assertEquals("plainOkio", library.alias)
        assertEquals("com.squareup.okio:okio", library.module)
        assertEquals("3.9.0", library.version)
        assertEquals("com.squareup.okio:okio:3.9.0", detectedValue(dependency))
    }

    @Test
    fun `flags duplicates, conflicting versions, missing alias, and unresolved notations`() = withTempDir { temp ->
        val target = temp.resolve("notes")
        write(target, "settings.gradle.kts", "rootProject.name = \"notes\"\n")
        write(
            target,
            "gradle/libs.versions.toml",
            """
            [versions]
            existing = "1.0"

            [libraries]
            existing = { module = "com.example:existing", version.ref = "existing" }
            """.trimIndent(),
        )
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation("com.example:lib:1.0")
                implementation("com.example:lib:1.0")
                implementation("com.example:other:1.0")
                implementation("com.example:other:2.0")
                implementation(libs.missing.alias)
                implementation(someVariable)
                implementation(libs.versions.dynamic.get())
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))
        val byRule = report.findings.groupBy { it.ruleId }

        assertEquals(1, byRule.getValue("duplicate-dependency").size)
        assertEquals(1, byRule.getValue("conflicting-dependency-version").size)
        assertEquals(1, byRule.getValue("missing-catalog-alias").size)
        assertEquals(2, byRule.getValue("unresolved-dependency").size)

        val duplicate = byRule.getValue("duplicate-dependency").single()
        assertEquals(FindingSeverity.WARNING, duplicate.severity)
        assertEquals("build.gradle.kts", duplicate.file)
        assertContains(duplicate.message, "com.example:lib:1.0")
        assertContains(duplicate.value.orEmpty(), "implementation(\"com.example:lib:1.0\")")

        val conflict = byRule.getValue("conflicting-dependency-version").single()
        assertEquals(FindingSeverity.WARNING, conflict.severity)
        assertContains(conflict.message, "com.example:other")
        assertContains(conflict.message, "1.0")
        assertContains(conflict.message, "2.0")

        val missingAlias = byRule.getValue("missing-catalog-alias").single()
        assertEquals(FindingSeverity.WARNING, missingAlias.severity)
        assertContains(missingAlias.message, "libs.missing.alias")
        assertNotNull(missingAlias.remediation)

        assertTrue(byRule.getValue("unresolved-dependency").all { it.severity == FindingSeverity.INFO })
        assertTrue(byRule.getValue("unresolved-dependency").any { it.message.contains("someVariable") })
        assertTrue(byRule.getValue("unresolved-dependency").any { it.message.contains("libs.versions.dynamic.get()") })

        val moduleDependencies = report.modules.single().dependencies
        assertEquals(7, moduleDependencies.size)
        assertTrue(moduleDependencies.filter { it.declaration == "someVariable" }.all { it.coordinate is Fact.Unknown })
    }

    @Test
    fun `flags missing version catalog when alias is used without catalog file`() = withTempDir { temp ->
        val target = temp.resolve("no-catalog")
        write(target, "settings.gradle.kts", "rootProject.name = \"no-catalog\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation(libs.clikt)
                implementation(someVariable)
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))
        val byRule = report.findings.associateBy { it.ruleId }

        assertEquals(FindingSeverity.WARNING, byRule.getValue("missing-version-catalog").severity)
        assertContains(byRule.getValue("missing-version-catalog").message, "libs.clikt")
        assertEquals(FindingSeverity.INFO, byRule.getValue("unresolved-dependency").severity)
        val present = report.catalog.present as Fact.Detected
        assertEquals(false, present.value)
    }

    @Test
    fun `flags duplicate catalog aliases and invalid entries`() = withTempDir { temp ->
        val target = temp.resolve("bad-catalog")
        write(target, "settings.gradle.kts", "rootProject.name = \"bad-catalog\"\n")
        write(
            target,
            "gradle/libs.versions.toml",
            """
            [libraries]
            foo = { module = "com.example:foo", version = "1.0" }
            foo = { module = "com.example:bar", version = "2.0" }
            bad = { version = "1.0" }

            [plugins]
            badplugin = { version.ref = "missing" }
            """.trimIndent(),
        )
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))
        val byRule = report.findings.groupBy { it.ruleId }

        val duplicate = byRule.getValue("duplicate-catalog-entry").single()
        assertContains(duplicate.message, "alias 'foo'")
        assertEquals("gradle/libs.versions.toml", duplicate.file)

        val invalid = byRule.getValue("invalid-catalog-entry")
        assertEquals(2, invalid.size)
        assertTrue(invalid.any { it.message.contains("library 'bad'") })
        assertTrue(invalid.any { it.message.contains("plugin 'badplugin'") })
    }

    @Test
    fun `reports dependencies per module across a multi-module project`() = withTempDir { temp ->
        val target = temp.resolve("multi")
        write(target, "settings.gradle.kts", "include(\":app\", \":core\")\n")
        write(
            target,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation("com.example:core:1.0")
            }
            """.trimIndent(),
        )
        write(
            target,
            "core/build.gradle.kts",
            """
            plugins {
                id("com.android.library") version "9.5.3"
            }

            dependencies {
                implementation("com.example:lib:2.0")
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))

        assertEquals(listOf(":app", ":core"), report.modules.map { it.moduleName })
        assertEquals("com.example:core:1.0", detectedValue(report.modules[0].dependencies.single()))
        assertEquals("com.example:lib:2.0", detectedValue(report.modules[1].dependencies.single()))
        assertTrue(report.findings.isEmpty())
    }

    @Test
    fun `reports conflicting dependency versions across modules`() = withTempDir { temp ->
        val target = temp.resolve("multi")
        write(target, "settings.gradle.kts", "include(\":app\", \":core\")\n")
        write(
            target,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation("com.example:shared:1.0")
            }
            """.trimIndent(),
        )
        write(
            target,
            "core/build.gradle.kts",
            """
            plugins {
                id("com.android.library") version "9.5.3"
            }

            dependencies {
                implementation("com.example:shared:2.0")
                implementation(project(":app"))
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))
        val finding = report.findings.single { it.ruleId == "conflicting-module-dependency-version" }

        assertEquals(FindingSeverity.WARNING, finding.severity)
        assertEquals("app/build.gradle.kts", finding.file)
        assertContains(finding.message, "com.example:shared")
        assertContains(finding.message, ":app=1.0")
        assertContains(finding.message, ":core=2.0")
        assertContains(finding.value.orEmpty(), "com.example:shared=1.0,2.0")
        assertContains(finding.value.orEmpty(), "modules=:app, :core")
        assertContains(finding.remediation.orEmpty(), "Align")
    }

    @Test
    fun `does not report cross-module dependency findings when versions match`() = withTempDir { temp ->
        val target = temp.resolve("multi")
        write(target, "settings.gradle.kts", "include(\":app\", \":core\")\n")
        write(
            target,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            dependencies {
                implementation("com.example:shared:1.0")
            }
            """.trimIndent(),
        )
        write(
            target,
            "core/build.gradle.kts",
            """
            plugins {
                id("com.android.library") version "9.5.3"
            }

            dependencies {
                implementation("com.example:shared:1.0")
            }
            """.trimIndent(),
        )

        val report = builder.build(inspector.inspect(target))

        assertTrue(report.findings.isEmpty(), "Expected no findings but was ${report.findings}")
    }

    private fun detectedValue(dependency: wendev.acli.core.domain.DependencyDeclaration): String =
        (dependency.coordinate as Fact.Detected).value

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-dependency-report-test-")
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
