package org.example.acli.engines.generator

import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.UiToolkit
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class IntegrationPlannerTest {

    private val planner = IntegrationPlanner()

    @Test
    fun `requires a version catalog and an app module build file`() = withTempDir { root ->
        write(root, "app/build.gradle.kts", MINIMAL_BUILD)

        assertConflict("File not found: gradle/libs.versions.toml") {
            planner.plan(root, "app/", "com.example.demo", UiToolkit.COMPOSE, Integration.DATASTORE)
        }

        write(root, "gradle/libs.versions.toml", MINIMAL_CATALOG)
        Files.delete(root.resolve("app/build.gradle.kts"))

        assertConflict("File not found: app/build.gradle.kts") {
            planner.plan(root, "app/", "com.example.demo", UiToolkit.COMPOSE, Integration.DATASTORE)
        }
    }

    @Test
    fun `requires expected build file anchors and a single application element`() = withTempDir { root ->
        write(root, "gradle/libs.versions.toml", MINIMAL_CATALOG)
        write(root, "app/build.gradle.kts", "plugins {\n}\n\ndependencies {\n}\n")
        assertConflict("Could not find the Android application plugin declaration") {
            planner.plan(root, "app/", "com.example.demo", UiToolkit.COMPOSE, Integration.ROOM)
        }

        write(root, "app/build.gradle.kts", "plugins {\n    alias(libs.plugins.android.application)\n}\n")
        assertConflict("Could not find a dependencies block") {
            planner.plan(root, "app/", "com.example.demo", UiToolkit.COMPOSE, Integration.DATASTORE)
        }

        write(root, "app/build.gradle.kts", MINIMAL_BUILD)
        write(root, "app/src/main/AndroidManifest.xml", "<manifest>\n</manifest>\n")
        assertConflict("must contain exactly one <application> element") {
            planner.plan(root, "app/", "com.example.demo", UiToolkit.COMPOSE, Integration.HILT)
        }
    }

    private fun assertConflict(expectedMessagePart: String, block: () -> Unit) {
        val error = assertFailsWith<GenerationConflictException> { block() }
        assertContains(error.message.orEmpty(), expectedMessagePart)
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-integration-planner-test-")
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
        val MINIMAL_CATALOG = """
            [versions]
            [libraries]
            [plugins]
        """.trimIndent() + "\n"

        val MINIMAL_BUILD = """
            plugins {
                alias(libs.plugins.android.application)
            }

            dependencies {
            }
        """.trimIndent() + "\n"
    }
}
