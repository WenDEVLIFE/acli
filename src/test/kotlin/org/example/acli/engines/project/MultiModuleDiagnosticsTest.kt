package org.example.acli.engines.project

import org.example.acli.core.application.DoctorService
import org.example.acli.core.application.ValidateProjectService
import org.example.acli.core.domain.DiagnosticSeverity
import org.example.acli.core.domain.FindingSeverity
import org.example.acli.engines.dependency.DependencyReportBuilder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiModuleDiagnosticsTest {

    private val inspector = ProjectInspector()
    private val dependencyReportBuilder = DependencyReportBuilder()

    @Test
    fun `consistent multi-module project produces no findings`() = withTempDir { root ->
        writeConsistentProject(root)

        val snapshot = inspector.inspect(root)
        val dependencyReport = dependencyReportBuilder.build(snapshot)
        val doctorFindings = DoctorService(inspector, ValidateProjectService(inspector)).diagnose(root)

        assertEquals(listOf(":app", ":core", ":feature"), snapshot.modules.map { it.name })
        assertEquals(
            emptyList(),
            snapshot.diagnostics.map { "${it.code}: ${it.message}" },
        )
        assertTrue(dependencyReport.findings.isEmpty(), "Expected no dependency findings but was $dependencyReport")
        assertTrue(doctorFindings.isEmpty(), "Expected no doctor findings but was $doctorFindings")
    }

    @Test
    fun `reports per-module and cross-module inconsistencies with evidence and severity`() = withTempDir { root ->
        writeInconsistentProject(root)

        val snapshot = inspector.inspect(root)
        val byCode = snapshot.diagnostics.groupBy { it.code }

        val duplicateNamespace = byCode.getValue("duplicate-module-namespace").single()
        assertEquals(DiagnosticSeverity.ERROR, duplicateNamespace.severity)
        assertContains(duplicateNamespace.message, ":app, :feature")
        assertContains(duplicateNamespace.message, "com.example.shared")
        assertEquals("app/build.gradle.kts", duplicateNamespace.source.path)
        assertContains(duplicateNamespace.source.detail.orEmpty(), ":feature=feature/build.gradle.kts")

        val missingNamespace = byCode.getValue("missing-module-namespace").single()
        assertEquals(DiagnosticSeverity.WARNING, missingNamespace.severity)
        assertContains(missingNamespace.message, "Module :lib")
        assertEquals("lib/build.gradle.kts", missingNamespace.source.path)

        val compileSdk = byCode.getValue("cross-module-compile-sdk-mismatch").single()
        assertEquals(DiagnosticSeverity.WARNING, compileSdk.severity)
        assertContains(compileSdk.message, ":app=36")
        assertContains(compileSdk.message, ":core=35")
        assertContains(compileSdk.message, ":feature=36")
        assertEquals("app/build.gradle.kts", compileSdk.source.path)

        val targetSdk = byCode.getValue("cross-module-target-sdk-mismatch").single()
        assertEquals(DiagnosticSeverity.WARNING, targetSdk.severity)
        assertContains(targetSdk.message, ":core=34")

        val minSdk = byCode.getValue("cross-module-min-sdk-difference").single()
        assertEquals(DiagnosticSeverity.INFO, minSdk.severity)
        assertContains(minSdk.message, ":core=24")

        val jdk = byCode.getValue("cross-module-jdk-version-mismatch").single()
        assertEquals(DiagnosticSeverity.WARNING, jdk.severity)
        assertContains(jdk.message, ":app=17")
        assertContains(jdk.message, ":core=11")

        val plugins = byCode.getValue("cross-module-plugin-version-mismatch").single()
        assertEquals(DiagnosticSeverity.ERROR, plugins.severity)
        assertContains(plugins.message, "com.google.devtools.ksp")
        assertContains(plugins.message, ":app=2.3.16")
        assertContains(plugins.message, ":core=2.4.0")
        assertEquals("app/build.gradle.kts", plugins.source.path)

        val sorted = snapshot.diagnostics.map { it.severity.ordinal }
        assertEquals(sorted.sorted(), sorted, "Diagnostics must be severity-ordered")

        val dependencyReport = dependencyReportBuilder.build(snapshot)
        val dependencyConflict = dependencyReport.findings.single { it.ruleId == "conflicting-module-dependency-version" }
        assertEquals(FindingSeverity.WARNING, dependencyConflict.severity)
        assertContains(dependencyConflict.message, "com.example:shared")
        assertContains(dependencyConflict.message, ":app+:feature=1.0")
        assertContains(dependencyConflict.message, ":core=2.0")
        assertEquals("app/build.gradle.kts", dependencyConflict.file)
        assertContains(dependencyConflict.value.orEmpty(), "modules=:app, :core, :feature")

        val doctorFindings = DoctorService(inspector, ValidateProjectService(inspector)).diagnose(root)
        val doctorCodes = doctorFindings.map { it.ruleId }.toSet()
        assertTrue(
            doctorCodes.containsAll(
                setOf(
                    "duplicate-module-namespace",
                    "missing-module-namespace",
                    "cross-module-compile-sdk-mismatch",
                    "cross-module-target-sdk-mismatch",
                    "cross-module-min-sdk-difference",
                    "cross-module-jdk-version-mismatch",
                    "cross-module-plugin-version-mismatch",
                    "conflicting-module-dependency-version",
                ),
            ),
            "Doctor findings missing multi-module rules: $doctorCodes",
        )
        val doctorSeverities = doctorFindings.map { it.severity.ordinal }
        assertEquals(doctorSeverities.sorted(), doctorSeverities, "Doctor findings must be severity-ordered")
    }

    @Test
    fun `partial multi-module fixture reports missing modules without cross-module false positives`() = withTempDir { root ->
        writePartialProject(root)

        val snapshot = inspector.inspect(root)
        val repeated = inspector.inspect(root)
        val codes = snapshot.diagnostics.map { it.code }.toSet()

        assertEquals(snapshot, repeated, "Inspection output must be deterministic")
        assertEquals(listOf(":app", ":partial", ":missing", ":empty"), snapshot.modules.map { it.name })
        assertTrue(codes.contains("missing-module-directory"), "Expected missing-module-directory: $codes")
        assertTrue(codes.contains("missing-module-build-script"), "Expected missing-module-build-script: $codes")
        assertTrue(codes.contains("missing-module-namespace"), "Expected missing-module-namespace for :partial: $codes")
        assertFalse(codes.contains("duplicate-module-namespace"), "Unexpected duplicate namespace: $codes")
        assertFalse(codes.contains("cross-module-compile-sdk-mismatch"), "Unexpected compileSdk mismatch: $codes")
        assertFalse(codes.contains("cross-module-target-sdk-mismatch"), "Unexpected targetSdk mismatch: $codes")
        assertFalse(codes.contains("cross-module-min-sdk-difference"), "Unexpected minSdk difference: $codes")
        assertFalse(codes.contains("cross-module-jdk-version-mismatch"), "Unexpected JDK mismatch: $codes")
        assertFalse(codes.contains("cross-module-plugin-version-mismatch"), "Unexpected plugin mismatch: $codes")
        assertTrue(dependencyReportBuilder.build(snapshot).findings.isEmpty())
    }

    @Test
    fun `validation reports module-scoped sdk ordering findings without affecting consistent modules`() = withTempDir { root ->
        writeProjectRoot(root, listOf(":app", ":core"))
        writeModule(
            root,
            "app",
            androidModuleBuild(
                pluginId = "com.android.application",
                namespace = "com.example.app",
                applicationId = "com.example.app",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                jdk = 17,
            ),
        )
        writeModule(
            root,
            "core",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = "com.example.core",
                compileSdk = 30,
                minSdk = 35,
                targetSdk = 34,
                jdk = 17,
            ),
        )

        val findings = ValidateProjectService(inspector).validate(root)
        val sdkOrdering = findings.filter { it.ruleId == "sdk-level-order" }

        assertEquals(2, sdkOrdering.size)
        assertTrue(sdkOrdering.all { it.file == "core/build.gradle.kts" })
        assertTrue(sdkOrdering.all { it.message.contains("Module :core") })
        assertTrue(sdkOrdering.any { it.message.contains("minSdk 35") && it.message.contains("targetSdk 34") })
        assertTrue(sdkOrdering.any { it.message.contains("targetSdk 34") && it.message.contains("compileSdk 30") })
        assertTrue(sdkOrdering.none { it.message.contains(":app") })
    }

    @Test
    fun `large multi-module inspection is read-only deterministic bounded and executes no target code`() = withTempDir { root ->
        writeLargeProject(root, libraryCount = 39)
        val before = snapshotTree(root)

        val start = System.nanoTime()
        val first = inspector.inspect(root)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        val second = inspector.inspect(root)

        println("MultiModuleDiagnosticsTest perf: 40 modules inspected in ${elapsedMs} ms")
        assertEquals(40, first.modules.size)
        assertEquals(first, second, "Large multi-module inspection must be deterministic")
        assertTrue(first.diagnostics.isEmpty(), "Unexpected diagnostics in clean fixture: ${first.diagnostics.take(3)}")
        assertTrue(elapsedMs < 15_000, "Inspection of 40 modules took ${elapsedMs}ms; budget is 15000ms")
        assertEquals(before, snapshotTree(root), "Inspection must not modify the project tree")
        assertFalse(Files.exists(root.resolve("build-script-executed.txt")), "Inspection must not execute target scripts")
    }

    private fun writeConsistentProject(root: Path) {
        writeProjectRoot(root, listOf(":app", ":core", ":feature"))
        writeModule(
            root,
            "app",
            androidModuleBuild(
                pluginId = "com.android.application",
                namespace = "com.example.app",
                applicationId = "com.example.app",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                kspVersion = "2.3.16",
                dependencies = listOf("implementation(\"com.example:shared:1.0\")"),
            ),
        )
        writeModule(
            root,
            "core",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = "com.example.core",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                kspVersion = "2.3.16",
                dependencies = listOf("implementation(\"com.example:shared:1.0\")"),
            ),
        )
        writeModule(
            root,
            "feature",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = "com.example.feature",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                kspVersion = "2.3.16",
            ),
        )
    }

    private fun writeInconsistentProject(root: Path) {
        writeProjectRoot(root, listOf(":app", ":core", ":feature", ":lib"))
        writeModule(
            root,
            "app",
            androidModuleBuild(
                pluginId = "com.android.application",
                namespace = "com.example.shared",
                applicationId = "com.example.app",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                jdk = 17,
                kspVersion = "2.3.16",
                dependencies = listOf("implementation(\"com.example:shared:1.0\")"),
            ),
        )
        writeModule(
            root,
            "core",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = "com.example.core",
                compileSdk = 35,
                minSdk = 24,
                targetSdk = 34,
                jdk = 11,
                kspVersion = "2.4.0",
                dependencies = listOf("implementation(\"com.example:shared:2.0\")"),
            ),
        )
        writeModule(
            root,
            "feature",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = "com.example.shared",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                jdk = 17,
                dependencies = listOf("implementation(\"com.example:shared:1.0\")"),
            ),
        )
        writeModule(
            root,
            "lib",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = null,
                compileSdk = null,
                minSdk = null,
                targetSdk = null,
                includeAndroidBlock = false,
            ),
        )
    }

    private fun writePartialProject(root: Path) {
        writeProjectRoot(root, listOf(":app", ":partial", ":missing", ":empty"))
        writeModule(
            root,
            "app",
            androidModuleBuild(
                pluginId = "com.android.application",
                namespace = "com.example.app",
                applicationId = "com.example.app",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
                jdk = 17,
            ),
        )
        writeModule(
            root,
            "partial",
            androidModuleBuild(
                pluginId = "com.android.library",
                namespace = null,
                compileSdk = null,
                minSdk = null,
                targetSdk = null,
                includeAndroidBlock = false,
            ),
        )
        Files.createDirectories(root.resolve("empty"))
    }

    private fun writeLargeProject(root: Path, libraryCount: Int) {
        val moduleNames = buildList {
            add(":app")
            repeat(libraryCount) { add(":lib$it") }
        }
        writeProjectRoot(root, moduleNames)
        writeModule(
            root,
            "app",
            androidModuleBuild(
                pluginId = "com.android.application",
                namespace = "com.example.app",
                applicationId = "com.example.app",
                compileSdk = 36,
                minSdk = 26,
                targetSdk = 36,
            ),
            extraSourceFiles = 10,
        )
        repeat(libraryCount) { index ->
            writeModule(
                root,
                "lib$index",
                androidModuleBuild(
                    pluginId = "com.android.library",
                    namespace = "com.example.lib$index",
                    compileSdk = 36,
                    minSdk = 26,
                    targetSdk = 36,
                ),
                extraSourceFiles = 10,
            )
        }
        write(
            root,
            "gradlew.bat",
            "@echo off\r\necho executed> build-script-executed.txt\r\n",
        )
        write(
            root,
            "gradlew",
            "#!/bin/sh\necho executed > build-script-executed.txt\n",
        )
    }

    private fun writeProjectRoot(root: Path, includes: List<String>) {
        write(
            root,
            "settings.gradle.kts",
            "rootProject.name = \"multi\"\ninclude(${includes.joinToString(", ") { "\"$it\"" }})\n",
        )
        write(
            root,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3" apply false
                id("com.android.library") version "9.5.3" apply false
                id("org.jetbrains.kotlin.android") version "2.4.10" apply false
                id("com.google.devtools.ksp") version "2.3.16" apply false
            }
            """.trimIndent() + "\n",
        )
        write(
            root,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.6.0-bin.zip\n",
        )
    }

    private fun writeModule(root: Path, directory: String, buildContent: String, extraSourceFiles: Int = 1) {
        write(root, "$directory/build.gradle.kts", buildContent)
        write(root, "$directory/src/main/AndroidManifest.xml", "<manifest/>\n")
        repeat(extraSourceFiles) { index ->
            write(
                root,
                "$directory/src/main/kotlin/com/example/$directory/File$index.kt",
                "package com.example.$directory\n\nclass File$index\n",
            )
        }
    }

    private fun androidModuleBuild(
        pluginId: String,
        namespace: String?,
        compileSdk: Int?,
        minSdk: Int?,
        targetSdk: Int?,
        jdk: Int = 17,
        applicationId: String? = null,
        kspVersion: String? = null,
        dependencies: List<String> = emptyList(),
        includeAndroidBlock: Boolean = true,
    ): String = buildString {
        appendLine("plugins {")
        appendLine("    id(\"$pluginId\") version \"9.5.3\"")
        appendLine("    id(\"org.jetbrains.kotlin.android\") version \"2.4.10\"")
        if (kspVersion != null) {
            appendLine("    id(\"com.google.devtools.ksp\") version \"$kspVersion\"")
        }
        appendLine("}")
        if (includeAndroidBlock) {
            appendLine()
            appendLine("android {")
            if (namespace != null) {
                appendLine("    namespace = \"$namespace\"")
            }
            if (compileSdk != null) {
                appendLine("    compileSdk = $compileSdk")
            }
            appendLine("    defaultConfig {")
            if (applicationId != null) {
                appendLine("        applicationId = \"$applicationId\"")
            }
            if (minSdk != null) {
                appendLine("        minSdk = $minSdk")
            }
            if (targetSdk != null) {
                appendLine("        targetSdk = $targetSdk")
            }
            appendLine("    }")
            appendLine("    compileOptions {")
            appendLine("        sourceCompatibility = JavaVersion.VERSION_$jdk")
            appendLine("        targetCompatibility = JavaVersion.VERSION_$jdk")
            appendLine("    }")
            appendLine("}")
        }
        if (dependencies.isNotEmpty()) {
            appendLine()
            appendLine("dependencies {")
            dependencies.forEach { appendLine("    $it") }
            appendLine("}")
        }
    }

    private fun snapshotTree(root: Path): Map<String, String> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    val relative = root.relativize(file).toString().replace('\\', '/')
                    relative to MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(file))
                        .joinToString("") { "%02x".format(it) }
                }
        }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-multi-module-test-")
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
