package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.core.domain.GenerationChangePlan
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.GenerationCreate
import org.example.acli.core.domain.InvalidGenerationInputException
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.dependency.DependencyReportBuilder
import org.example.acli.engines.generator.GenerationPlanBuilder
import org.example.acli.engines.generator.ProjectGenerator
import org.example.acli.engines.project.ProjectInspector
import org.example.acli.engines.project.ProjectInspectionException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Cross-product validation of the implemented generation catalogue: every supported screen and
 * integration combination is generated deterministically through the safe plan boundary, and
 * unsupported combinations fail with the documented exception types.
 */
class GenerationMatrixTest {

    private val inspector = ProjectInspector()
    private val service = GenerateFeatureService(
        inspector,
        GenerationPlanBuilder(),
        GenerationPlanApplier(),
        BuildValidator { error("validation not used") },
    )
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val validator = ValidateProjectService(inspector)
    private val dependencyReportBuilder = DependencyReportBuilder()

    private val supportedIntegrations = listOf("room", "datastore", "retrofit", "ktor", "hilt", "koin")
    private val supportedUi = listOf(UiToolkit.COMPOSE, UiToolkit.XML)

    @Test
    fun `screen matrix is deterministic for every supported language and UI combination`() = withTempDir { temp ->
        val combinations = listOf(
            ScreenCombination("kotlin-compose", ProjectLanguage.KOTLIN, UiToolkit.COMPOSE, expectedChanges = 1),
            ScreenCombination("kotlin-xml", ProjectLanguage.KOTLIN, UiToolkit.XML, expectedChanges = 3),
            ScreenCombination("java-xml", ProjectLanguage.JAVA, UiToolkit.XML, expectedChanges = 3),
        )
        for (combination in combinations) {
            val first = newProject(temp.resolve("${combination.label}-first"), combination.ui, combination.language)
            val second = newProject(temp.resolve("${combination.label}-second"), combination.ui, combination.language)

            val dryRun = service.generateScreen(first, "Matrix", null, dryRun = true, validate = false)
            assertEquals(combination.expectedChanges, dryRun.plan.changes.size, combination.label)
            assertTrue(dryRun.dryRun, combination.label)
            assertDryRunWroteNothing(first, dryRun.plan, combination.label)

            val applied = service.generateScreen(first, "Matrix", null, dryRun = false, validate = false)
            val repeated = service.generateScreen(second, "Matrix", null, dryRun = false, validate = false)

            assertEquals(dryRun.plan.preview(), applied.plan.preview(), combination.label)
            assertEquals(applied.plan.preview(), repeated.plan.preview(), combination.label)
            assertEquals(snapshotOf(first, applied.plan), snapshotOf(second, repeated.plan), combination.label)
            assertCleanProject(first, combination.label)
            assertConflict(combination.label, "already exists") {
                service.generateScreen(first, "Matrix", null, dryRun = false, validate = false)
            }
        }
    }

    @Test
    fun `integration matrix is deterministic for every supported integration and UI`() = withTempDir { temp ->
        for (ui in supportedUi) {
            for (integration in supportedIntegrations) {
                val label = "${ui.name.lowercase()}-$integration"
                val first = newProject(temp.resolve("$label-first"), ui, ProjectLanguage.KOTLIN)
                val second = newProject(temp.resolve("$label-second"), ui, ProjectLanguage.KOTLIN)
                val catalogBefore = Files.readString(first.resolve("gradle/libs.versions.toml"))
                val buildBefore = Files.readString(first.resolve("app/build.gradle.kts"))
                val manifestBefore = Files.readString(first.resolve("app/src/main/AndroidManifest.xml"))

                val dryRun = service.generateIntegration(first, integration, null, dryRun = true, validate = false)
                val expectedChanges = if (integration == "hilt") 4 else 3
                assertEquals(expectedChanges, dryRun.plan.changes.size, label)
                assertEquals(catalogBefore, Files.readString(first.resolve("gradle/libs.versions.toml")), label)
                assertEquals(buildBefore, Files.readString(first.resolve("app/build.gradle.kts")), label)
                assertEquals(manifestBefore, Files.readString(first.resolve("app/src/main/AndroidManifest.xml")), label)
                assertDryRunWroteNothing(first, dryRun.plan, label)

                val applied = service.generateIntegration(first, integration, null, dryRun = false, validate = false)
                val repeated = service.generateIntegration(second, integration, null, dryRun = false, validate = false)

                assertEquals(dryRun.plan.preview(), applied.plan.preview(), label)
                assertEquals(applied.plan.preview(), repeated.plan.preview(), label)
                assertEquals(snapshotOf(first, applied.plan), snapshotOf(second, repeated.plan), label)

                val catalog = Files.readString(first.resolve("gradle/libs.versions.toml"))
                assertEquals(
                    integration == "koin" && ui == UiToolkit.COMPOSE,
                    catalog.contains("koin-androidx-compose"),
                    label,
                )
                val manifest = Files.readString(first.resolve("app/src/main/AndroidManifest.xml"))
                assertEquals(
                    integration == "hilt",
                    manifest.contains("android:name=\"com.example.demo.AppApplication\""),
                    label,
                )
                assertCleanProject(first, label)
                assertConflict(label, "already present") {
                    service.generateIntegration(first, integration, null, dryRun = false, validate = false)
                }
            }
        }
    }

    @Test
    fun `combined integration matrix is deterministic and shares KSP for Compose and XML projects`() = withTempDir { temp ->
        for (ui in supportedUi) {
            val label = "combined-${ui.name.lowercase()}"
            val first = newProject(temp.resolve("$label-first"), ui, ProjectLanguage.KOTLIN)
            val second = newProject(temp.resolve("$label-second"), ui, ProjectLanguage.KOTLIN)

            val previewsFirst = mutableListOf<List<String>>()
            val changedPaths = linkedSetOf<String>()
            for (integration in supportedIntegrations) {
                val plan = service.generateIntegration(first, integration, null, dryRun = false, validate = false).plan
                previewsFirst.add(plan.preview())
                plan.changes.forEach { change -> changedPaths.add(change.relativePath) }
            }
            val previewsSecond = supportedIntegrations.map { integration ->
                service.generateIntegration(second, integration, null, dryRun = false, validate = false).plan.preview()
            }

            assertEquals(previewsFirst, previewsSecond, label)
            assertEquals(
                snapshotOfPaths(first, changedPaths.toList()),
                snapshotOfPaths(second, changedPaths.toList()),
                label,
            )
            val catalog = Files.readString(first.resolve("gradle/libs.versions.toml"))
            assertEquals(1, Regex("""(?m)^ksp\s*=""").findAll(catalog).count(), label)
            assertEquals(ui == UiToolkit.COMPOSE, catalog.contains("koin-androidx-compose"), label)
            val build = Files.readString(first.resolve("app/build.gradle.kts"))
            assertEquals(1, Regex("""alias\(libs\.plugins\.ksp\)""").findAll(build).count(), label)
            assertContains(build, "    alias(libs.plugins.hilt)", message = label)
            assertContains(
                Files.readString(first.resolve("app/src/main/AndroidManifest.xml")),
                "android:name=\"com.example.demo.AppApplication\"",
                message = label,
            )
            assertCleanProject(first, label)
            for (integration in supportedIntegrations) {
                assertConflict(label, "already present") {
                    service.generateIntegration(first, integration, null, dryRun = false, validate = false)
                }
            }
        }
    }

    @Test
    fun `matrix rejects unsupported language and UI combinations invalid inputs and non-Android targets`() = withTempDir { temp ->
        val javaXml = newProject(temp.resolve("java-xml"), UiToolkit.XML, ProjectLanguage.JAVA)
        for (integration in supportedIntegrations) {
            val error = assertFailsWith<InvalidGenerationInputException>("java-xml-$integration") {
                service.generateIntegration(javaXml, integration, null, dryRun = false, validate = false)
            }
            assertContains(error.message.orEmpty(), "requires a Kotlin project", message = "java-xml-$integration")
        }
        val javaScreen = service.generateScreen(javaXml, "Legacy", null, dryRun = false, validate = false)
        assertTrue(javaScreen.applied, "java-xml-screen")
        assertTrue(
            Files.isRegularFile(javaXml.resolve("app/src/main/java/com/example/demo/ui/LegacyActivity.java")),
            "java-xml-screen",
        )

        val javaCompose = newJavaComposeProject(temp.resolve("java-compose"))
        val screenError = assertFailsWith<InvalidGenerationInputException> {
            service.generateScreen(javaCompose, "Home", null, dryRun = false, validate = false)
        }
        assertContains(screenError.message.orEmpty(), "not supported")
        for (integration in supportedIntegrations) {
            val error = assertFailsWith<InvalidGenerationInputException>("java-compose-$integration") {
                service.generateIntegration(javaCompose, integration, null, dryRun = false, validate = false)
            }
            assertContains(error.message.orEmpty(), "requires a Kotlin project", message = "java-compose-$integration")
        }

        val kotlinProject = newProject(temp.resolve("kotlin"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val invalidIntegration = assertFailsWith<InvalidGenerationInputException> {
            service.generateIntegration(kotlinProject, "graphql", null, dryRun = false, validate = false)
        }
        assertContains(invalidIntegration.message.orEmpty(), "Unsupported integration 'graphql'")
        assertFailsWith<InvalidGenerationInputException> {
            service.generateScreen(kotlinProject, "bad-name", null, dryRun = false, validate = false)
        }

        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")
        assertFailsWith<UnsupportedProjectException> {
            service.generateScreen(nonAndroid, "Home", null, dryRun = false, validate = false)
        }
        assertFailsWith<UnsupportedProjectException> {
            service.generateIntegration(nonAndroid, "room", null, dryRun = false, validate = false)
        }
        assertFailsWith<ProjectInspectionException> {
            service.generateScreen(temp.resolve("missing"), "Home", null, dryRun = false, validate = false)
        }
        assertFailsWith<ProjectInspectionException> {
            service.generateIntegration(temp.resolve("missing"), "room", null, dryRun = false, validate = false)
        }
    }

    private fun assertCleanProject(root: Path, label: String) {
        val snapshot = inspector.inspect(root)
        val android = snapshot.androidProject
        assertTrue(android is Fact.Detected && android.value, "$label: target is no longer detected as an Android project")
        val dependencyReport = dependencyReportBuilder.build(snapshot)
        assertTrue(
            dependencyReport.findings.isEmpty(),
            "$label: unexpected dependency findings: ${dependencyReport.findings.map { it.ruleId }}",
        )
        val validation = validator.validate(root)
        assertTrue(
            validation.none { it.severity == FindingSeverity.ERROR },
            "$label: unexpected validation errors: ${validation.map { "${it.ruleId}: ${it.message}" }}",
        )
    }

    private fun assertDryRunWroteNothing(root: Path, plan: GenerationChangePlan, label: String) {
        plan.changes.filterIsInstance<GenerationCreate>().forEach { change ->
            assertFalse(Files.exists(root.resolve(change.relativePath)), "$label: dry run wrote ${change.relativePath}")
        }
    }

    private fun snapshotOf(root: Path, plan: GenerationChangePlan): List<Pair<String, String>> =
        snapshotOfPaths(root, plan.changes.map { it.relativePath })

    private fun snapshotOfPaths(root: Path, relativePaths: List<String>): List<Pair<String, String>> =
        relativePaths.map { relative -> relative to Files.readString(root.resolve(relative)) }

    private fun assertConflict(label: String, expectedMessagePart: String, block: () -> Unit) {
        val error = assertFailsWith<GenerationConflictException>(label) { block() }
        assertContains(error.message.orEmpty(), expectedMessagePart, message = label)
    }

    private fun newProject(parent: Path, ui: UiToolkit, language: ProjectLanguage): Path {
        val target = parent.resolve("demo")
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo App",
                    packageName = "com.example.demo",
                    applicationId = "com.example.demo",
                    language = language,
                    ui = ui,
                ),
            ),
        )
        return target
    }

    private fun newJavaComposeProject(target: Path): Path {
        Files.createDirectories(target.resolve("src/main/java/com/example/mix"))
        Files.writeString(target.resolve("settings.gradle.kts"), "rootProject.name = \"mix\"\n")
        Files.writeString(
            target.resolve("build.gradle.kts"),
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            android {
                namespace = "com.example.mix"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.mix"
                    minSdk = 24
                    targetSdk = 36
                }
                buildFeatures {
                    compose = true
                }
            }
            """.trimIndent() + "\n",
        )
        Files.writeString(target.resolve("src/main/java/com/example/mix/Main.java"), "package com.example.mix;\n")
        return target
    }

    private data class ScreenCombination(
        val label: String,
        val language: ProjectLanguage,
        val ui: UiToolkit,
        val expectedChanges: Int,
    )

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-generation-matrix-test-")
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
