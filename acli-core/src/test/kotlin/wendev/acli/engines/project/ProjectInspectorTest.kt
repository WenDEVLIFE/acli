package wendev.acli.engines.project

import wendev.acli.core.domain.Confidence
import wendev.acli.core.domain.DiagnosticSeverity
import wendev.acli.core.domain.Fact
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProjectInspectorTest {

    private val inspector = ProjectInspector()

    @Test
    fun `detects a single-module Kotlin Compose Android project`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"demo\"\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            android {
                namespace = "com.example.demo"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.example.demo"
                    minSdk = 24
                    targetSdk = 35
                }
                buildFeatures { compose = true }
            }
            """.trimIndent(),
        )
        write(
            root,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )
        write(root, "src/main/kotlin/com/example/demo/MainActivity.kt", "package com.example.demo\n")
        write(root, "src/main/AndroidManifest.xml", "<manifest/>")

        val snapshot = inspector.inspect(root)

        val android = assertIs<Fact.Detected<Boolean>>(snapshot.androidProject)
        assertEquals(true, android.value)
        assertEquals("build.gradle.kts", android.source.path)
        assertEquals("demo", detected(snapshot.projectName))
        assertEquals("9.3.0", detected(snapshot.gradleWrapperVersion))
        assertEquals("8.7.3", detected(snapshot.agpVersion))
        assertEquals("2.4.10", detected(snapshot.kotlinPluginVersion))

        val catalogPresent = assertIs<Fact.Detected<Boolean>>(snapshot.versionCatalog.present)
        assertEquals(false, catalogPresent.value)
        assertTrue(snapshot.versionCatalog.libraries.isEmpty())

        val module = snapshot.modules.single()
        assertEquals(":", module.name)
        assertEquals(".", module.directory)
        assertEquals("build.gradle.kts", detected(module.buildScript))
        assertEquals(listOf("com.android.application", "org.jetbrains.kotlin.android"), module.pluginIds)
        assertEquals("com.example.demo", detected(module.applicationId))
        assertEquals("com.example.demo", detected(module.namespace))
        assertEquals(true, detected(module.languages.kotlin))
        assertEquals(false, detected(module.languages.java))
        assertEquals(true, detected(module.ui.compose))
        assertEquals(0, detected(module.ui.xmlLayoutCount))
        assertEquals(35, detected(module.androidSdk.compileSdk))
        assertEquals(24, detected(module.androidSdk.minSdk))
        assertEquals(35, detected(module.androidSdk.targetSdk))
        assertEquals("src/main/AndroidManifest.xml", detected(module.manifest))
    }

    @Test
    fun `detects Kotlin sources placed in the Java source root`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"demo\"\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            android {
                namespace = "com.example.demo"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.example.demo"
                    minSdk = 24
                    targetSdk = 35
                }
                buildFeatures { compose = true }
            }
            """.trimIndent(),
        )
        write(root, "src/main/java/com/example/demo/MainActivity.kt", "package com.example.demo\n")

        val snapshot = inspector.inspect(root)

        val module = snapshot.modules.single()
        val kotlin = assertIs<Fact.Detected<Boolean>>(module.languages.kotlin)
        assertEquals(true, kotlin.value)
        assertEquals("src/main/java", kotlin.source.path)
        assertEquals(false, detected(module.languages.java))
        assertEquals(true, detected(module.ui.compose))
    }

    @Test
    fun `detects multi-module project with version catalog aliases and XML layouts`() = withTempProject { root ->
        write(
            root,
            "settings.gradle.kts",
            """
            rootProject.name = "multi"
            include(":app", ":core")
            """.trimIndent(),
        )
        write(
            root,
            "gradle/libs.versions.toml",
            """
            [versions]
            agp = "8.7.3"
            kotlin = "2.4.10"

            [libraries]
            clikt = { module = "com.github.ajalt.clikt:clikt", version = "5.2.1" }
            androidx-compose-ui = { module = "androidx.compose.ui:ui", version = "1.7.0" }

            [plugins]
            android-application = { id = "com.android.application", version.ref = "agp" }
            kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
            """.trimIndent(),
        )
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                alias(libs.plugins.android.application) apply false
            }
            """.trimIndent(),
        )
        write(
            root,
            "app/build.gradle.kts",
            """
            plugins {
                alias(libs.plugins.android.application)
                alias(libs.plugins.kotlin.android)
            }

            android {
                namespace = "com.example.app"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.example.app"
                    minSdk = 26
                    targetSdk = 35
                }
            }

            dependencies {
                implementation(libs.androidx.compose.ui)
            }
            """.trimIndent(),
        )
        write(
            root,
            "core/build.gradle.kts",
            """
            plugins {
                alias(libs.plugins.kotlin.android)
            }
            """.trimIndent(),
        )
        write(root, "app/src/main/res/layout/activity_main.xml", "<layout/>")
        write(root, "app/src/main/res/layout-land/activity_main.xml", "<layout/>")
        write(root, "core/src/main/java/com/example/core/Core.java", "package com.example.core;\n")

        val snapshot = inspector.inspect(root)

        assertEquals(true, detected(snapshot.androidProject))
        assertEquals("8.7.3", detected(snapshot.agpVersion))
        assertEquals("2.4.10", detected(snapshot.kotlinPluginVersion))
        assertEquals(listOf(":app", ":core"), snapshot.modules.map { it.name })

        val catalog = snapshot.versionCatalog
        assertEquals(true, detected(catalog.present))
        assertEquals(mapOf("agp" to "8.7.3", "kotlin" to "2.4.10"), catalog.versions)
        assertEquals(
            listOf(
                Triple("clikt", "com.github.ajalt.clikt:clikt", "5.2.1"),
                Triple("androidx-compose-ui", "androidx.compose.ui:ui", "1.7.0"),
            ),
            catalog.libraries.map { Triple(it.alias, it.module, it.version) },
        )
        assertEquals(
            listOf(
                Triple("android-application", "com.android.application", "8.7.3"),
                Triple("kotlin-android", "org.jetbrains.kotlin.android", "2.4.10"),
            ),
            catalog.plugins.map { Triple(it.alias, it.id, it.version) },
        )

        val app = snapshot.modules[0]
        assertEquals("app", app.directory)
        assertEquals("app/build.gradle.kts", detected(app.buildScript))
        assertEquals("com.example.app", detected(app.applicationId))
        assertEquals(true, detected(app.ui.compose))
        assertEquals(2, detected(app.ui.xmlLayoutCount))
        assertEquals(listOf("com.android.application", "org.jetbrains.kotlin.android"), app.pluginIds)

        val core = snapshot.modules[1]
        assertEquals("core", core.directory)
        assertEquals("core/build.gradle.kts", detected(core.buildScript))
        assertEquals(true, detected(core.languages.java))
        assertEquals(false, detected(core.languages.kotlin))
        assertEquals(listOf("org.jetbrains.kotlin.android"), core.pluginIds)
    }

    @Test
    fun `reports unknown facts for a partial project without wrapper or catalog`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "include(\":app\")\n")
        write(
            root,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.library")
            }

            android {
                namespace = "com.example.lib"
                compileSdk = 34
            }
            """.trimIndent(),
        )

        val snapshot = inspector.inspect(root)

        assertEquals(true, detected(snapshot.androidProject))
        assertIs<Fact.Unknown>(snapshot.agpVersion)
        assertIs<Fact.Unknown>(snapshot.kotlinPluginVersion)
        assertIs<Fact.Unknown>(snapshot.gradleWrapperVersion)
        assertEquals(false, detected(snapshot.versionCatalog.present))
        assertTrue((snapshot.versionCatalog.present as Fact.Detected).confidence == Confidence.MEDIUM)

        val app = snapshot.modules.single()
        assertEquals(":app", app.name)
        assertEquals("app/build.gradle.kts", detected(app.buildScript))
        assertEquals("com.example.lib", detected(app.namespace))
        assertIs<Fact.Unknown>(app.applicationId)
        assertIs<Fact.Unknown>(app.manifest)
        assertIs<Fact.Unknown>(app.androidSdk.minSdk)
        assertEquals(34, detected(app.androidSdk.compileSdk))
        assertEquals(false, detected(app.languages.kotlin))
        assertEquals(false, detected(app.ui.compose))
    }

    @Test
    fun `reports non-Android Gradle project without crashing`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"jvm\"\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                kotlin("jvm") version "2.4.10"
            }
            """.trimIndent(),
        )

        val snapshot = inspector.inspect(root)

        assertEquals(false, detected(snapshot.androidProject))
        assertIs<Fact.Unknown>(snapshot.agpVersion)
        assertEquals("2.4.10", detected(snapshot.kotlinPluginVersion))
        val module = snapshot.modules.single()
        assertEquals(":", module.name)
        assertEquals(listOf("org.jetbrains.kotlin.jvm"), module.pluginIds)
        assertIs<Fact.Unknown>(module.manifest)
        assertIs<Fact.Unknown>(module.applicationId)
    }

    @Test
    fun `fails when the target directory does not exist`() = withTempProject { root ->
        val missing = root.resolve("missing")
        assertFailsWith<ProjectInspectionException> {
            inspector.inspect(missing)
        }
    }

    @Test
    fun `inspection does not modify the project files`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "include(\":app\")\n")
        write(
            root,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
            }
            """.trimIndent(),
        )
        write(root, "gradle/libs.versions.toml", "[versions]\nagp = \"8.7.3\"\n")
        val before = snapshotTree(root)

        inspector.inspect(root)

        assertEquals(before, snapshotTree(root))
    }

    @Test
    fun `extracts declared dependencies with configurations and catalog resolution`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"demo\"\n")
        write(
            root,
            "gradle/libs.versions.toml",
            """
            [versions]
            clikt = "5.2.1"
            compose = "1.7.0"

            [libraries]
            clikt = { module = "com.github.ajalt.clikt:clikt", version.ref = "clikt" }
            androidx-compose-ui = { module = "androidx.compose.ui:ui", version.ref = "compose" }
            compose-bom = { module = "androidx.compose:compose-bom" }

            [bundles]
            ui = ["androidx-compose-ui"]
            """.trimIndent(),
        )
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            dependencies {
                // implementation("com.example:commented-out:1.0")
                implementation("androidx.core:core-ktx:1.12.0")
                implementation("com.example:no-version")
                implementation(libs.clikt)
                implementation(libs.androidx.compose.ui)
                implementation(platform(libs.compose.bom))
                implementation(project(":core"))
                testImplementation(kotlin("test"))
                implementation(libs.versions.dynamic.get())
                implementation(libs.bundles.ui)
                implementation(libs.missing.alias)
                implementation(someVariable)
                implementation("com.example:dynamic:${'$'}version")
            }
            """.trimIndent(),
        )

        val snapshot = inspector.inspect(root)
        val dependencies = snapshot.modules.single().dependencies

        assertEquals(12, dependencies.size)
        assertEquals("androidx.core:core-ktx:1.12.0", detectedDependency(dependencies, "implementation", "\"androidx.core:core-ktx:1.12.0\""))
        assertEquals("com.example:no-version", detectedDependency(dependencies, "implementation", "\"com.example:no-version\""))
        assertEquals("com.github.ajalt.clikt:clikt:5.2.1", detectedDependency(dependencies, "implementation", "libs.clikt"))
        assertEquals("androidx.compose.ui:ui:1.7.0", detectedDependency(dependencies, "implementation", "libs.androidx.compose.ui"))
        assertEquals("androidx.compose:compose-bom", detectedDependency(dependencies, "implementation", "platform(libs.compose.bom)"))
        assertEquals("project(:core)", detectedDependency(dependencies, "implementation", "project(\":core\")"))
        assertEquals("org.jetbrains.kotlin:kotlin-test:2.4.10", detectedDependency(dependencies, "testImplementation", "kotlin(\"test\")"))

        val unknownExpressions = setOf(
            "libs.versions.dynamic.get()",
            "libs.bundles.ui",
            "libs.missing.alias",
            "someVariable",
            "\"com.example:dynamic:\$version\"",
        )
        dependencies.filter { it.declaration in unknownExpressions }.forEach { dependency ->
            assertIs<Fact.Unknown>(dependency.coordinate)
        }
        assertTrue(dependencies.none { it.declaration.contains("commented-out") })
    }

    @Test
    fun `complete Android project produces no diagnostics`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "rootProject.name = \"demo\"\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            android {
                namespace = "com.example.demo"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.example.demo"
                    minSdk = 24
                    targetSdk = 35
                }
            }
            """.trimIndent(),
        )
        write(
            root,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )
        write(root, "src/main/AndroidManifest.xml", "<manifest/>")

        val snapshot = inspector.inspect(root)

        assertTrue(snapshot.diagnostics.isEmpty(), "Expected no diagnostics but was ${snapshot.diagnostics}")
    }

    @Test
    fun `reports diagnostics for missing wrapper, versionless plugin, and missing manifest`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "include(\":app\")\n")
        write(
            root,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.library")
            }

            android {
                namespace = "com.example.lib"
                compileSdk = 34
            }
            """.trimIndent(),
        )

        val snapshot = inspector.inspect(root)
        val codes = snapshot.diagnostics.map { it.code }.toSet()

        assertEquals(
            setOf("missing-gradle-wrapper", "plugin-version-missing", "missing-android-manifest"),
            codes,
        )
        val versionDiagnostic = snapshot.diagnostics.single { it.code == "plugin-version-missing" }
        assertEquals(DiagnosticSeverity.WARNING, versionDiagnostic.severity)
        assertEquals("app/build.gradle.kts", versionDiagnostic.source.path)
        assertTrue(versionDiagnostic.remediation?.isNotBlank() == true)
    }

    @Test
    fun `reports diagnostics for conflicts and missing module directory`() = withTempProject { root ->
        write(root, "settings.gradle.kts", "include(\":app\", \":missing\")\n")
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("com.android.library") version "8.8.0"
            }
            """.trimIndent(),
        )
        write(
            root,
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
            }

            android {
                namespace = "com.example.app"
                namespace = "com.example.other"
                compileSdk = 35
                compileSdk = 34
            }
            """.trimIndent(),
        )
        write(
            root,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )

        val snapshot = inspector.inspect(root)
        val byCode = snapshot.diagnostics.groupBy { it.code }

        assertEquals(DiagnosticSeverity.ERROR, byCode.getValue("plugin-version-conflict").single().severity)
        assertTrue(byCode.containsKey("missing-module-directory"))
        assertEquals(2, byCode.getValue("conflicting-module-configuration").size)
        assertTrue(byCode.containsKey("missing-android-manifest"))
    }

    @Test
    fun `reports a diagnostic when no Gradle files exist`() = withTempProject { root ->
        val snapshot = inspector.inspect(root)

        assertEquals(listOf("no-gradle-project"), snapshot.diagnostics.map { it.code })
    }

    private fun detectedDependency(
        dependencies: List<wendev.acli.core.domain.DependencyDeclaration>,
        configuration: String,
        declaration: String,
    ): String {
        val dependency = dependencies.single { it.configuration == configuration && it.declaration == declaration }
        return detected(dependency.coordinate)
    }

    private fun snapshotTree(root: Path): Map<String, Long> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { root.relativize(it).toString().replace('\\', '/') to Files.size(it) }
        }

    private fun <T> detected(fact: Fact<T>): T = when (fact) {
        is Fact.Detected -> fact.value
        is Fact.Inferred -> fact.value
        is Fact.Unknown -> error("Expected a detected fact but was unknown: ${fact.reason}")
    }

    private fun withTempProject(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-project-test-")
        try {
            block(root)
        } finally {
            deleteRecursively(root)
        }
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) {
            return
        }
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
