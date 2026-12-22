package org.example.acli.engines.generator

import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProjectGeneratorTest {

    private val generator = ProjectGenerator()

    @Test
    fun `generates deterministic Kotlin Compose project`() {
        val spec = ProjectSpec(
            projectName = "Demo Compose",
            packageName = "com.example.demo",
            applicationId = "com.example.demo",
            language = ProjectLanguage.KOTLIN,
            ui = UiToolkit.COMPOSE,
        )

        val first = generator.generate(spec)
        val second = generator.generate(spec)

        assertEquals(first.files.map { it.relativePath }, second.files.map { it.relativePath })
        first.files.zip(second.files).forEach { (a, b) ->
            assertTrue(a.content.contentEquals(b.content), "Content differs for ${a.relativePath}")
        }

        val byPath = first.files.associateBy { it.relativePath }
        val expectedPaths = setOf(
            "gradlew",
            "gradlew.bat",
            "gradle/wrapper/gradle-wrapper.jar",
            "gradle/wrapper/gradle-wrapper.properties",
            ".gitignore",
            "settings.gradle.kts",
            "build.gradle.kts",
            "gradle.properties",
            "gradle/libs.versions.toml",
            "app/build.gradle.kts",
            "app/proguard-rules.pro",
            "app/src/main/AndroidManifest.xml",
            "app/src/main/res/values/strings.xml",
            "app/src/main/kotlin/com/example/demo/MainActivity.kt",
            "app/src/test/kotlin/com/example/demo/ExampleUnitTest.kt",
        )
        assertEquals(expectedPaths, byPath.keys)
        assertTrue(byPath.getValue("gradle/wrapper/gradle-wrapper.jar").content.isNotEmpty())
        assertContains(
            byPath.getValue("gradle/wrapper/gradle-wrapper.properties").text(),
            "gradle-${TemplateVersions.GRADLE}-bin.zip",
        )
        assertTrue(byPath.getValue("gradlew").text().startsWith("#!"))

        val catalog = byPath.getValue("gradle/libs.versions.toml").text()
        assertContains(catalog, "com.android.application")
        assertContains(catalog, "org.jetbrains.kotlin.plugin.compose")
        assertContains(catalog, "androidx.compose:compose-bom")
        assertContains(catalog, "composeBom = \"${TemplateVersions.COMPOSE_BOM}\"")
        assertFalse(catalog.contains("org.jetbrains.kotlin.android"))

        val appBuild = byPath.getValue("app/build.gradle.kts").text()
        assertContains(appBuild, "namespace = \"com.example.demo\"")
        assertContains(appBuild, "applicationId = \"com.example.demo\"")
        assertContains(appBuild, "compileSdk = ${TemplateVersions.COMPILE_SDK}")
        assertContains(appBuild, "compose = true")
        assertContains(appBuild, "alias(libs.plugins.kotlin.compose)")
        assertFalse(appBuild.contains("kotlin.android"))
        assertContains(byPath.getValue("build.gradle.kts").text(), "alias(libs.plugins.kotlin.compose) apply false")

        val manifest = byPath.getValue("app/src/main/AndroidManifest.xml").text()
        assertContains(manifest, "android:theme=\"@android:style/Theme.Material.Light.NoActionBar\"")
        assertFalse(byPath.containsKey("app/src/main/res/layout/activity_main.xml"))
        assertTrue(byPath.getValue("app/src/main/kotlin/com/example/demo/MainActivity.kt").text().contains("setContent"))
        assertContains(byPath.getValue("settings.gradle.kts").text(), "rootProject.name = \"Demo Compose\"")
    }

    @Test
    fun `generates Kotlin XML project with appcompat and material`() {
        val plan = generator.generate(
            ProjectSpec(
                projectName = "Demo Xml",
                packageName = "com.example.xml",
                applicationId = "com.example.xml",
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.XML,
            ),
        )
        val byPath = plan.files.associateBy { it.relativePath }

        assertNotNull(byPath["app/src/main/res/layout/activity_main.xml"])
        assertNotNull(byPath["app/src/main/res/values/themes.xml"])
        assertNotNull(byPath["app/src/main/kotlin/com/example/xml/MainActivity.kt"])
        assertNotNull(byPath["app/src/test/kotlin/com/example/xml/ExampleUnitTest.kt"])
        assertFalse(byPath.containsKey("app/src/main/java/com/example/xml/MainActivity.java"))

        val appBuild = byPath.getValue("app/build.gradle.kts").text()
        assertContains(appBuild, "libs.androidx.appcompat")
        assertContains(appBuild, "libs.material")
        assertContains(appBuild, "libs.androidx.core.ktx")
        assertFalse(appBuild.contains("compose = true"))

        val catalog = byPath.getValue("gradle/libs.versions.toml").text()
        assertContains(catalog, "androidx.appcompat:appcompat")
        assertContains(catalog, "com.google.android.material:material")
        assertContains(catalog, "org.jetbrains.kotlin.jvm")
        assertFalse(catalog.contains("compose-bom"))
        assertFalse(catalog.contains("kotlin-compose"))
        assertFalse(catalog.contains("org.jetbrains.kotlin.android"))
        assertContains(byPath.getValue("build.gradle.kts").text(), "alias(libs.plugins.kotlin.jvm) apply false")
        assertFalse(appBuild.contains("kotlin.android"))

        val manifest = byPath.getValue("app/src/main/AndroidManifest.xml").text()
        assertContains(manifest, "android:theme=\"@style/Theme.App\"")
    }

    @Test
    fun `generates Java XML project without Kotlin plugins or Kotlin sources`() {
        val plan = generator.generate(
            ProjectSpec(
                projectName = "Demo Java",
                packageName = "com.example.javademo",
                applicationId = "com.example.javademo",
                language = ProjectLanguage.JAVA,
                ui = UiToolkit.XML,
            ),
        )
        val byPath = plan.files.associateBy { it.relativePath }

        assertNotNull(byPath["app/src/main/java/com/example/javademo/MainActivity.java"])
        assertNotNull(byPath["app/src/test/java/com/example/javademo/ExampleUnitTest.java"])
        assertTrue(byPath.keys.none { it.endsWith(".kt") })

        val rootBuild = byPath.getValue("build.gradle.kts").text()
        assertFalse(rootBuild.contains("kotlin"))
        val appBuild = byPath.getValue("app/build.gradle.kts").text()
        assertFalse(appBuild.contains("kotlin"))
        assertContains(appBuild, "implementation(libs.androidx.appcompat)")
        assertContains(appBuild, "implementation(libs.material)")

        val catalog = byPath.getValue("gradle/libs.versions.toml").text()
        assertFalse(catalog.contains("kotlin"))
        assertFalse(catalog.contains("core-ktx"))
        val gradleProperties = byPath.getValue("gradle.properties").text()
        assertFalse(gradleProperties.contains("kotlin.code.style"))
    }

    @Test
    fun `xml-escapes project strings`() {
        // Project name validation rejects these characters in normal use, but the template
        // must still emit valid XML if the generator is invoked directly.
        val plan = generator.generate(
            ProjectSpec(
                projectName = "A & B",
                packageName = "com.example.app",
                applicationId = "com.example.app",
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.XML,
            ),
        )
        val strings = plan.files.associateBy { it.relativePath }.getValue("app/src/main/res/values/strings.xml").text()
        assertContains(strings, "A &amp; B")
    }
}
