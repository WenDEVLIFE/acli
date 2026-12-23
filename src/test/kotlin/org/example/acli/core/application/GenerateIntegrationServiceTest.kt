package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.common.ProjectFileWriter
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.InvalidGenerationInputException
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GenerateIntegrationServiceTest {

    private val validator = FakeBuildValidator()
    private val service = GenerateFeatureService(
        ProjectInspector(),
        GenerationPlanBuilder(),
        GenerationPlanApplier(),
        validator,
    )
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `generates Room integration with catalog plugin dependencies and database source`() = withTempDir { temp ->
        val target = newProject(temp.resolve("one"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val other = newProject(temp.resolve("two"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val dryRun = service.generateIntegration(target, "room", null, dryRun = true, validate = false)

        assertTrue(dryRun.dryRun)
        assertFalse(dryRun.applied)
        assertEquals(
            listOf(
                "update gradle/libs.versions.toml: Add Room libraries to Version Catalog; Add ksp plugin to Version Catalog",
                "update app/build.gradle.kts: Apply ksp plugin(s); Add Room dependencies",
                "create app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt: Add Room AppDatabase",
            ),
            dryRun.plan.preview(),
        )
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))

        val result = service.generateIntegration(target, "ROOM", null, dryRun = false, validate = false)
        val otherResult = service.generateIntegration(other, "room", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertEquals(result.plan.preview(), otherResult.plan.preview())
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, "room-runtime = { module = \"androidx.room:room-runtime\", version = \"2.8.5\" }")
        assertContains(catalog, "room-ktx = { module = \"androidx.room:room-ktx\", version = \"2.8.5\" }")
        assertContains(catalog, "room-compiler = { module = \"androidx.room:room-compiler\", version = \"2.8.5\" }")
        assertContains(catalog, "ksp = { id = \"com.google.devtools.ksp\", version = \"2.3.16\" }")
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "alias(libs.plugins.ksp)\n    alias(libs.plugins.kotlin.compose)")
        assertContains(build, "    implementation(libs.room.runtime)")
        assertContains(build, "    implementation(libs.room.ktx)")
        assertContains(build, "    ksp(libs.room.compiler)")
        val source = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt"))
        assertContains(source, "package com.example.demo.data.local")
        assertContains(source, "@Database(entities = [ExampleItem::class], version = 1, exportSchema = false)")
        assertContains(source, "abstract class AppDatabase : RoomDatabase()")
        assertEquals(source, Files.readString(other.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
    }

    @Test
    fun `generates DataStore integration with preferences dependency and source`() = withTempDir { temp ->
        val target = newProject(temp.resolve("datastore"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = service.generateIntegration(target, "datastore", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertEquals(3, result.plan.changes.size)
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(
            catalog,
            "androidx-datastore-preferences = { module = \"androidx.datastore:datastore-preferences\", version = \"1.3.0\" }",
        )
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "    implementation(libs.androidx.datastore.preferences)")
        assertFalse(build.contains("alias(libs.plugins.ksp)"))
        val source = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/data/local/UserPreferences.kt"))
        assertContains(source, "package com.example.demo.data.local")
        assertContains(source, "preferencesDataStore(name = \"user_preferences\")")
        assertContains(source, "class UserPreferences(private val context: Context)")
        assertContains(source, "suspend fun setDarkMode(enabled: Boolean)")
    }

    @Test
    fun `generates Retrofit integration with converter dependency and client source`() = withTempDir { temp ->
        val target = newProject(temp.resolve("retrofit"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = service.generateIntegration(target, "retrofit", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, "retrofit = { module = \"com.squareup.retrofit2:retrofit\", version = \"3.0.0\" }")
        assertContains(
            catalog,
            "retrofit-converter-gson = { module = \"com.squareup.retrofit2:converter-gson\", version = \"3.0.0\" }",
        )
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "    implementation(libs.retrofit)")
        assertContains(build, "    implementation(libs.retrofit.converter.gson)")
        val source = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/data/remote/ApiClient.kt"))
        assertContains(source, "package com.example.demo.data.remote")
        assertContains(source, "interface ExampleApi")
        assertContains(source, "object ApiClient")
        assertContains(source, "GsonConverterFactory.create()")
    }

    @Test
    fun `generates Ktor integration with client engine negotiation and json dependencies`() = withTempDir { temp ->
        val target = newProject(temp.resolve("ktor"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = service.generateIntegration(target, "ktor", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, "ktor-client-core = { module = \"io.ktor:ktor-client-core\", version = \"3.5.4\" }")
        assertContains(catalog, "ktor-client-okhttp = { module = \"io.ktor:ktor-client-okhttp\", version = \"3.5.4\" }")
        assertContains(
            catalog,
            "ktor-client-content-negotiation = { module = \"io.ktor:ktor-client-content-negotiation\", version = \"3.5.4\" }",
        )
        assertContains(
            catalog,
            "ktor-serialization-kotlinx-json = { module = \"io.ktor:ktor-serialization-kotlinx-json\", version = \"3.5.4\" }",
        )
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "    implementation(libs.ktor.client.core)")
        assertContains(build, "    implementation(libs.ktor.client.okhttp)")
        assertContains(build, "    implementation(libs.ktor.client.content.negotiation)")
        assertContains(build, "    implementation(libs.ktor.serialization.kotlinx.json)")
        val source = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/data/remote/HttpClientFactory.kt"))
        assertContains(source, "package com.example.demo.data.remote")
        assertContains(source, "HttpClient(OkHttp)")
        assertContains(source, "install(ContentNegotiation)")
        assertContains(source, "Json { ignoreUnknownKeys = true }")
    }

    @Test
    fun `generates Hilt integration with KSP plugin application class and manifest registration`() = withTempDir { temp ->
        val target = newProject(temp.resolve("hilt"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = service.generateIntegration(target, "hilt", null, dryRun = false, validate = false)

        assertTrue(result.applied)
        assertEquals(4, result.plan.changes.size)
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertContains(catalog, "hilt-android = { module = \"com.google.dagger:hilt-android\", version = \"2.61\" }")
        assertContains(catalog, "hilt-compiler = { module = \"com.google.dagger:hilt-compiler\", version = \"2.61\" }")
        assertContains(catalog, "ksp = { id = \"com.google.devtools.ksp\", version = \"2.3.16\" }")
        assertContains(catalog, "hilt = { id = \"com.google.dagger.hilt.android\", version = \"2.61\" }")
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertContains(build, "    alias(libs.plugins.ksp)\n    alias(libs.plugins.hilt)\n    alias(libs.plugins.kotlin.compose)")
        assertContains(build, "    implementation(libs.hilt.android)")
        assertContains(build, "    ksp(libs.hilt.compiler)")
        val source = Files.readString(target.resolve("app/src/main/kotlin/com/example/demo/AppApplication.kt"))
        assertContains(source, "package com.example.demo")
        assertContains(source, "@HiltAndroidApp")
        assertContains(source, "class AppApplication : Application()")
        val manifest = Files.readString(target.resolve("app/src/main/AndroidManifest.xml"))
        assertContains(
            manifest,
            "<application\n        android:name=\"com.example.demo.AppApplication\"\n        android:allowBackup=\"true\"",
        )
        assertContains(manifest, "</application>")
    }

    @Test
    fun `generates Koin integration with Compose dependency and XML variant without it`() = withTempDir { temp ->
        val composeTarget = newProject(temp.resolve("koin-compose"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val composeResult = service.generateIntegration(composeTarget, "koin", null, dryRun = false, validate = false)

        assertTrue(composeResult.applied)
        val composeCatalog = Files.readString(composeTarget.resolve("gradle/libs.versions.toml"))
        assertContains(composeCatalog, "koin-android = { module = \"io.insert-koin:koin-android\", version = \"4.2.2\" }")
        assertContains(
            composeCatalog,
            "koin-androidx-compose = { module = \"io.insert-koin:koin-androidx-compose\", version = \"4.2.2\" }",
        )
        val composeBuild = Files.readString(composeTarget.resolve("app/build.gradle.kts"))
        assertContains(composeBuild, "    implementation(libs.koin.android)")
        assertContains(composeBuild, "    implementation(libs.koin.androidx.compose)")
        val composeSource = Files.readString(composeTarget.resolve("app/src/main/kotlin/com/example/demo/di/AppModule.kt"))
        assertContains(composeSource, "package com.example.demo.di")
        assertContains(composeSource, "val appModule = module {")

        val xmlTarget = newProject(temp.resolve("koin-xml"), UiToolkit.XML, ProjectLanguage.KOTLIN)
        val xmlResult = service.generateIntegration(xmlTarget, "koin", null, dryRun = false, validate = false)

        assertTrue(xmlResult.applied)
        assertEquals(3, xmlResult.plan.changes.size)
        val xmlCatalog = Files.readString(xmlTarget.resolve("gradle/libs.versions.toml"))
        assertContains(xmlCatalog, "koin-android = { module = \"io.insert-koin:koin-android\", version = \"4.2.2\" }")
        assertFalse(xmlCatalog.contains("koin-androidx-compose"))
        val xmlBuild = Files.readString(xmlTarget.resolve("app/build.gradle.kts"))
        assertContains(xmlBuild, "    implementation(libs.koin.android)")
        assertFalse(xmlBuild.contains("koin.androidx.compose"))
    }

    @Test
    fun `shares KSP between Room and Hilt and refuses duplicate integrations`() = withTempDir { temp ->
        val target = newProject(temp.resolve("shared"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        service.generateIntegration(target, "room", null, dryRun = false, validate = false)
        val hiltResult = service.generateIntegration(target, "hilt", null, dryRun = false, validate = false)

        assertTrue(hiltResult.applied)
        assertEquals(4, hiltResult.plan.changes.size)
        assertFalse(
            hiltResult.plan.preview().any { line -> line.contains("ksp plugin") || line.contains("Apply ksp") },
        )
        val catalog = Files.readString(target.resolve("gradle/libs.versions.toml"))
        assertEquals(1, Regex("""(?m)^ksp\s*=""").findAll(catalog).count())
        assertContains(catalog, "hilt = { id = \"com.google.dagger.hilt.android\", version = \"2.61\" }")
        val build = Files.readString(target.resolve("app/build.gradle.kts"))
        assertEquals(1, Regex("""alias\(libs\.plugins\.ksp\)""").findAll(build).count())
        assertContains(build, "    alias(libs.plugins.hilt)")
        assertContains(build, "    ksp(libs.hilt.compiler)")

        assertConflict("already present") {
            service.generateIntegration(target, "room", null, dryRun = false, validate = false)
        }
        assertConflict("already present") {
            service.generateIntegration(target, "hilt", null, dryRun = false, validate = false)
        }

        val koinTarget = newProject(temp.resolve("koin-duplicate"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        service.generateIntegration(koinTarget, "koin", null, dryRun = false, validate = false)
        assertConflict("already present") {
            service.generateIntegration(koinTarget, "koin", null, dryRun = false, validate = false)
        }
    }

    @Test
    fun `reports catalog build manifest and missing-file conflicts safely`() = withTempDir { temp ->
        val buildReference = newProject(temp.resolve("build-ref"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val buildFile = buildReference.resolve("app/build.gradle.kts")
        Files.writeString(
            buildFile,
            Files.readString(buildFile).replace(
                "dependencies {",
                "dependencies {\n    implementation(libs.koin.android)",
            ),
        )
        assertConflict("already present in app/build.gradle.kts") {
            service.generateIntegration(buildReference, "koin", null, dryRun = false, validate = false)
        }

        val catalogAlias = newProject(temp.resolve("catalog-alias"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val catalogAliasFile = catalogAlias.resolve("gradle/libs.versions.toml")
        Files.writeString(
            catalogAliasFile,
            Files.readString(catalogAliasFile).replace(
                "[libraries]",
                "[libraries]\nroom-runtime = { module = \"com.other:room-runtime\", version = \"1.0.0\" }",
            ),
        )
        assertConflict("conflicts with the Version Catalog entry 'room-runtime'") {
            service.generateIntegration(catalogAlias, "room", null, dryRun = false, validate = false)
        }

        val catalogPlugin = newProject(temp.resolve("catalog-plugin"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val catalogPluginFile = catalogPlugin.resolve("gradle/libs.versions.toml")
        Files.writeString(
            catalogPluginFile,
            Files.readString(catalogPluginFile).replace(
                "[plugins]",
                "[plugins]\nksp = { id = \"com.other.ksp\", version = \"1.0.0\" }",
            ),
        )
        assertConflict("plugin alias 'ksp' already exists") {
            service.generateIntegration(catalogPlugin, "room", null, dryRun = false, validate = false)
        }

        val catalogPluginId = newProject(temp.resolve("catalog-plugin-id"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val catalogPluginIdFile = catalogPluginId.resolve("gradle/libs.versions.toml")
        Files.writeString(
            catalogPluginIdFile,
            Files.readString(catalogPluginIdFile).replace(
                "[plugins]",
                "[plugins]\nmy-ksp = { id = \"com.google.devtools.ksp\", version = \"2.3.16\" }",
            ),
        )
        assertConflict("already declares plugin 'com.google.devtools.ksp'") {
            service.generateIntegration(catalogPluginId, "room", null, dryRun = false, validate = false)
        }

        val manifestApp = newProject(temp.resolve("manifest-app"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val manifestFile = manifestApp.resolve("app/src/main/AndroidManifest.xml")
        Files.writeString(
            manifestFile,
            Files.readString(manifestFile).replace(
                "<application",
                "<application\n        android:name=\"com.example.demo.ExistingApplication\"",
            ),
        )
        assertConflict("already declares an application class") {
            service.generateIntegration(manifestApp, "hilt", null, dryRun = false, validate = false)
        }

        val noDependencies = newProject(temp.resolve("no-deps"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val noDepsBuild = noDependencies.resolve("app/build.gradle.kts")
        Files.writeString(
            noDepsBuild,
            Files.readString(noDepsBuild).replace("dependencies {", "configurations {"),
        )
        assertConflict("Could not find a dependencies block") {
            service.generateIntegration(noDependencies, "datastore", null, dryRun = false, validate = false)
        }

        val missingManifest = newProject(temp.resolve("no-manifest"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        Files.delete(missingManifest.resolve("app/src/main/AndroidManifest.xml"))
        assertConflict("File not found: app/src/main/AndroidManifest.xml") {
            service.generateIntegration(missingManifest, "hilt", null, dryRun = false, validate = false)
        }
    }

    @Test
    fun `rejects Java projects invalid integration names packages and targets`() = withTempDir { temp ->
        val javaTarget = newProject(temp.resolve("java"), UiToolkit.XML, ProjectLanguage.JAVA)
        val javaError = assertFailsWith<InvalidGenerationInputException> {
            service.generateIntegration(javaTarget, "room", null, dryRun = false, validate = false)
        }
        assertContains(javaError.message.orEmpty(), "requires a Kotlin project")

        val invalidName = assertFailsWith<InvalidGenerationInputException> {
            service.generateIntegration(javaTarget, "graphql", null, dryRun = false, validate = false)
        }
        assertContains(invalidName.message.orEmpty(), "Unsupported integration 'graphql'")
        assertContains(invalidName.message.orEmpty(), "room, datastore, retrofit, ktor, hilt, koin")

        val kotlinTarget = newProject(temp.resolve("kotlin"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        assertFailsWith<InvalidProjectRequestException> {
            service.generateIntegration(kotlinTarget, "room", "bad package", dryRun = false, validate = false)
        }
        assertFailsWith<ProjectInspectionException> {
            service.generateIntegration(temp.resolve("missing"), "room", null, dryRun = false, validate = false)
        }

        val nonAndroid = temp.resolve("jvm")
        Files.createDirectories(nonAndroid)
        Files.writeString(nonAndroid.resolve("settings.gradle.kts"), "rootProject.name = \"jvm\"\n")
        Files.writeString(nonAndroid.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") version \"2.4.10\" }\n")
        assertFailsWith<UnsupportedProjectException> {
            service.generateIntegration(nonAndroid, "room", null, dryRun = false, validate = false)
        }

        val invalidConfig = newProject(temp.resolve("bad-config"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        Files.writeString(invalidConfig.resolve("acli.yaml"), "version: 99\n")
        assertConflict("acli.yaml is invalid") {
            service.generateIntegration(invalidConfig, "room", null, dryRun = false, validate = false)
        }
    }

    @Test
    fun `package override places integration sources under overridden package`() = withTempDir { temp ->
        val target = newProject(temp.resolve("override"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)

        val result = service.generateIntegration(target, "koin", "com.custom.app", dryRun = false, validate = false)

        assertTrue(result.applied)
        val source = target.resolve("app/src/main/kotlin/com/custom/app/di/AppModule.kt")
        assertTrue(Files.isRegularFile(source))
        assertContains(Files.readString(source), "package com.custom.app.di")
    }

    @Test
    fun `dry run writes nothing and validation failure restores integration changes`() = withTempDir { temp ->
        val dryTarget = newProject(temp.resolve("dry"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val dryCatalogBefore = Files.readString(dryTarget.resolve("gradle/libs.versions.toml"))
        val dryBuildBefore = Files.readString(dryTarget.resolve("app/build.gradle.kts"))
        validator.calls = 0

        val dryRun = service.generateIntegration(dryTarget, "datastore", null, dryRun = true, validate = true)

        assertTrue(dryRun.dryRun)
        assertFalse(dryRun.applied)
        assertEquals(0, validator.calls)
        assertEquals(dryCatalogBefore, Files.readString(dryTarget.resolve("gradle/libs.versions.toml")))
        assertEquals(dryBuildBefore, Files.readString(dryTarget.resolve("app/build.gradle.kts")))
        assertFalse(Files.exists(dryTarget.resolve("app/src/main/kotlin/com/example/demo/data/local/UserPreferences.kt")))

        val failedTarget = newProject(temp.resolve("failed"), UiToolkit.COMPOSE, ProjectLanguage.KOTLIN)
        val failedCatalogBefore = Files.readString(failedTarget.resolve("gradle/libs.versions.toml"))
        val failedBuildBefore = Files.readString(failedTarget.resolve("app/build.gradle.kts"))
        val failedManifestBefore = Files.readString(failedTarget.resolve("app/src/main/AndroidManifest.xml"))
        validator.result = BuildValidationResult.failed(
            command = listOf("gradlew.bat", "assembleDebug", "testDebugUnitTest", "--console=plain"),
            exitCode = 1,
            reason = "Gradle wrapper exited with code 1",
        )
        validator.calls = 0

        val result = service.generateIntegration(failedTarget, "hilt", null, dryRun = false, validate = true)

        assertFalse(result.applied)
        assertTrue(result.rolledBack)
        assertEquals(1, validator.calls)
        val validation = assertNotNull(result.buildValidation)
        assertEquals(BuildValidationStatus.FAILED, validation.status)
        assertEquals(failedCatalogBefore, Files.readString(failedTarget.resolve("gradle/libs.versions.toml")))
        assertEquals(failedBuildBefore, Files.readString(failedTarget.resolve("app/build.gradle.kts")))
        assertEquals(failedManifestBefore, Files.readString(failedTarget.resolve("app/src/main/AndroidManifest.xml")))
        assertFalse(Files.exists(failedTarget.resolve("app/src/main/kotlin/com/example/demo/AppApplication.kt")))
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

    private fun assertConflict(expectedMessagePart: String, block: () -> Unit) {
        val error = assertFailsWith<GenerationConflictException> { block() }
        assertContains(error.message.orEmpty(), expectedMessagePart)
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
        val root = Files.createTempDirectory("acli-generate-integration-service-test-")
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
