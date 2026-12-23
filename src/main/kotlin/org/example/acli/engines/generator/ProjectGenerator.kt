package org.example.acli.engines.generator

import org.example.acli.core.domain.ChangePlan
import org.example.acli.core.domain.PlannedFile
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSpec
import org.example.acli.core.domain.UiToolkit

/** Deterministic Android project templates for Gradle Kotlin DSL + Version Catalog projects. */
class ProjectGenerator {

    fun generate(spec: ProjectSpec): ChangePlan {
        val files = mutableListOf<PlannedFile>()
        fun text(path: String, content: String) {
            files.add(PlannedFile(path, content.toByteArray(Charsets.UTF_8)))
        }

        val isKotlin = spec.language == ProjectLanguage.KOTLIN
        val isCompose = spec.ui == UiToolkit.COMPOSE
        val packagePath = spec.packageName.replace('.', '/')

        // Gradle wrapper and build infrastructure.
        files.add(PlannedFile("gradle/wrapper/gradle-wrapper.jar", wrapperResource("gradle/wrapper/gradle-wrapper.jar")))
        text("gradle/wrapper/gradle-wrapper.properties", gradleWrapperProperties())
        files.add(PlannedFile("gradlew", wrapperResource("gradlew")))
        files.add(PlannedFile("gradlew.bat", wrapperResource("gradlew.bat")))
        text(".gitignore", GITIGNORE)
        text("settings.gradle.kts", settingsGradle(spec))
        text("build.gradle.kts", rootBuildGradle(isKotlin, isCompose))
        text("gradle.properties", gradleProperties(isKotlin))
        text("gradle/libs.versions.toml", versionCatalog(spec))

        // App module build configuration.
        text("app/build.gradle.kts", appBuildGradle(spec))
        text("app/proguard-rules.pro", "# Add project specific ProGuard rules here.\n")

        // Manifest and resources.
        text("app/src/main/AndroidManifest.xml", androidManifest(isCompose))
        text("app/src/main/res/values/strings.xml", stringsXml(spec.projectName))
        if (isCompose) {
            text("app/src/main/kotlin/$packagePath/MainActivity.kt", composeMainActivity(spec.packageName))
        } else {
            text("app/src/main/res/values/themes.xml", XML_THEMES)
            text("app/src/main/res/layout/activity_main.xml", XML_LAYOUT)
            if (isKotlin) {
                text("app/src/main/kotlin/$packagePath/MainActivity.kt", xmlKotlinMainActivity(spec.packageName))
                text("app/src/test/kotlin/$packagePath/ExampleUnitTest.kt", kotlinUnitTest(spec.packageName))
            } else {
                text("app/src/main/java/$packagePath/MainActivity.java", xmlJavaMainActivity(spec.packageName))
            }
        }
        if (isKotlin) {
            if (isCompose) {
                text("app/src/test/kotlin/$packagePath/ExampleUnitTest.kt", kotlinUnitTest(spec.packageName))
            }
        } else {
            text("app/src/test/java/$packagePath/ExampleUnitTest.java", javaUnitTest(spec.packageName))
        }

        return ChangePlan(files.sortedBy { it.relativePath })
    }

    private fun wrapperResource(path: String): ByteArray =
        ProjectGenerator::class.java.getResourceAsStream("/templates/wrapper/$path")?.use { it.readBytes() }
            ?: error("Missing wrapper template resource: templates/wrapper/$path")

    private fun gradleWrapperProperties(): String =
        """
        distributionBase=GRADLE_USER_HOME
        distributionPath=wrapper/dists
        distributionUrl=https\://services.gradle.org/distributions/gradle-${TemplateVersions.GRADLE}-bin.zip
        zipStoreBase=GRADLE_USER_HOME
        zipStorePath=wrapper/dists
        """.trimIndent() + "\n"

    private fun settingsGradle(spec: ProjectSpec): String =
        """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }

        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories {
                google()
                mavenCentral()
            }
        }

        rootProject.name = "${spec.projectName}"
        include(":app")
        """.trimIndent() + "\n"

    private fun rootBuildGradle(isKotlin: Boolean, isCompose: Boolean): String {
        val plugins = mutableListOf("    alias(libs.plugins.android.application) apply false")
        if (isKotlin && !isCompose) {
            // AGP 9+ has built-in Kotlin; declaring KGP (not applying) aligns the Kotlin version.
            plugins.add("    alias(libs.plugins.kotlin.jvm) apply false")
        }
        if (isCompose) {
            plugins.add("    alias(libs.plugins.kotlin.compose) apply false")
        }
        return "plugins {\n" + plugins.joinToString("\n") + "\n}\n"
    }

    private fun gradleProperties(isKotlin: Boolean): String = buildString {
        appendLine("org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8")
        appendLine("android.useAndroidX=true")
        appendLine("android.nonTransitiveRClass=true")
        if (isKotlin) {
            appendLine("kotlin.code.style=official")
        }
    }

    private fun versionCatalog(spec: ProjectSpec): String {
        val isKotlin = spec.language == ProjectLanguage.KOTLIN
        val isCompose = spec.ui == UiToolkit.COMPOSE
        val versions = mutableListOf(
            "agp" to TemplateVersions.AGP,
        )
        if (isKotlin) {
            versions.add("kotlin" to TemplateVersions.KOTLIN)
            versions.add("coreKtx" to TemplateVersions.CORE_KTX)
        }
        if (!isCompose) {
            versions.add("appcompat" to TemplateVersions.APPCOMPAT)
            versions.add("material" to TemplateVersions.MATERIAL)
        }
        if (isCompose) {
            versions.add("activityCompose" to TemplateVersions.ACTIVITY_COMPOSE)
            versions.add("composeBom" to TemplateVersions.COMPOSE_BOM)
        }
        versions.add("junit" to TemplateVersions.JUNIT)

        val libraries = mutableListOf<String>()
        if (isKotlin) {
            libraries.add("""androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }""")
        }
        if (!isCompose) {
            libraries.add("""androidx-appcompat = { module = "androidx.appcompat:appcompat", version.ref = "appcompat" }""")
            libraries.add("""material = { module = "com.google.android.material:material", version.ref = "material" }""")
        }
        if (isCompose) {
            libraries.add("""androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }""")
            libraries.add("""androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }""")
            libraries.add("""androidx-compose-ui = { module = "androidx.compose.ui:ui" }""")
            libraries.add("""androidx-compose-ui-graphics = { module = "androidx.compose.ui:ui-graphics" }""")
            libraries.add("""androidx-compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }""")
            libraries.add("""androidx-compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }""")
            libraries.add("""androidx-compose-material3 = { module = "androidx.compose.material3:material3" }""")
        }
        libraries.add("""junit = { module = "junit:junit", version.ref = "junit" }""")

        val plugins = mutableListOf(
            """android-application = { id = "com.android.application", version.ref = "agp" }""",
        )
        if (isKotlin && !isCompose) {
            plugins.add("""kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }""")
        }
        if (isCompose) {
            plugins.add("""kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }""")
        }

        return buildString {
            appendLine("[versions]")
            versions.forEach { (name, version) -> appendLine("$name = \"$version\"") }
            appendLine()
            appendLine("[libraries]")
            libraries.forEach { appendLine(it) }
            appendLine()
            appendLine("[plugins]")
            plugins.forEach { appendLine(it) }
        }
    }

    private fun appBuildGradle(spec: ProjectSpec): String {
        val isKotlin = spec.language == ProjectLanguage.KOTLIN
        val isCompose = spec.ui == UiToolkit.COMPOSE
        val plugins = mutableListOf("    alias(libs.plugins.android.application)")
        if (isCompose) {
            plugins.add("    alias(libs.plugins.kotlin.compose)")
        }

        val dependencies = mutableListOf<String>()
        if (isKotlin) {
            dependencies.add("    implementation(libs.androidx.core.ktx)")
        }
        if (isCompose) {
            dependencies.add("    implementation(libs.androidx.activity.compose)")
            dependencies.add("    implementation(platform(libs.androidx.compose.bom))")
            dependencies.add("    implementation(libs.androidx.compose.ui)")
            dependencies.add("    implementation(libs.androidx.compose.ui.graphics)")
            dependencies.add("    implementation(libs.androidx.compose.ui.tooling.preview)")
            dependencies.add("    implementation(libs.androidx.compose.material3)")
            dependencies.add("    debugImplementation(libs.androidx.compose.ui.tooling)")
        } else {
            dependencies.add("    implementation(libs.androidx.appcompat)")
            dependencies.add("    implementation(libs.material)")
        }
        dependencies.add("    testImplementation(libs.junit)")

        return buildString {
            appendLine("plugins {")
            plugins.forEach { appendLine(it) }
            appendLine("}")
            appendLine()
            appendLine("android {")
            appendLine("    namespace = \"${spec.packageName}\"")
            appendLine("    compileSdk = ${TemplateVersions.COMPILE_SDK}")
            appendLine()
            appendLine("    defaultConfig {")
            appendLine("        applicationId = \"${spec.applicationId}\"")
            appendLine("        minSdk = ${TemplateVersions.MIN_SDK}")
            appendLine("        targetSdk = ${TemplateVersions.TARGET_SDK}")
            appendLine("        versionCode = 1")
            appendLine("        versionName = \"1.0\"")
            appendLine("    }")
            appendLine()
            appendLine("    buildTypes {")
            appendLine("        release {")
            appendLine("            isMinifyEnabled = false")
            appendLine("            proguardFiles(")
            appendLine("                getDefaultProguardFile(\"proguard-android-optimize.txt\"),")
            appendLine("                \"proguard-rules.pro\",")
            appendLine("            )")
            appendLine("        }")
            appendLine("    }")
            appendLine("    compileOptions {")
            appendLine("        sourceCompatibility = JavaVersion.VERSION_17")
            appendLine("        targetCompatibility = JavaVersion.VERSION_17")
            appendLine("    }")
            if (isCompose) {
                appendLine("    buildFeatures {")
                appendLine("        compose = true")
                appendLine("    }")
            }
            appendLine("}")
            appendLine()
            appendLine("dependencies {")
            dependencies.forEach { appendLine(it) }
            appendLine("}")
        }
    }

    private fun androidManifest(isCompose: Boolean): String {
        val theme = if (isCompose) "@android:style/Theme.Material.Light.NoActionBar" else "@style/Theme.App"
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">

                <application
                    android:allowBackup="true"
                    android:label="@string/app_name"
                    android:supportsRtl="true"
                    android:theme="$theme">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>

            </manifest>
        """.trimIndent() + "\n"
    }

    private fun stringsXml(projectName: String): String {
        val name = escapeXml(projectName)
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="app_name">$name</string>
                <string name="hello_world">Hello, $name!</string>
            </resources>
        """.trimIndent() + "\n"
    }

    private fun composeMainActivity(packageName: String): String =
        """
        package $packageName

        import android.os.Bundle
        import androidx.activity.ComponentActivity
        import androidx.activity.compose.setContent
        import androidx.compose.foundation.layout.Box
        import androidx.compose.foundation.layout.fillMaxSize
        import androidx.compose.material3.MaterialTheme
        import androidx.compose.material3.Surface
        import androidx.compose.material3.Text
        import androidx.compose.ui.Alignment
        import androidx.compose.ui.Modifier

        class MainActivity : ComponentActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                setContent {
                    MaterialTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "Hello, Android!")
                            }
                        }
                    }
                }
            }
        }
        """.trimIndent() + "\n"

    private fun xmlKotlinMainActivity(packageName: String): String =
        """
        package $packageName

        import android.os.Bundle
        import androidx.appcompat.app.AppCompatActivity

        class MainActivity : AppCompatActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                setContentView(R.layout.activity_main)
            }
        }
        """.trimIndent() + "\n"

    private fun xmlJavaMainActivity(packageName: String): String =
        """
        package $packageName;

        import android.os.Bundle;
        import androidx.appcompat.app.AppCompatActivity;

        public class MainActivity extends AppCompatActivity {
            @Override
            protected void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
                setContentView(R.layout.activity_main);
            }
        }
        """.trimIndent() + "\n"

    private fun kotlinUnitTest(packageName: String): String =
        """
        package $packageName

        import org.junit.Assert.assertEquals
        import org.junit.Test

        class ExampleUnitTest {
            @Test
            fun additionIsCorrect() {
                assertEquals(4, 2 + 2)
            }
        }
        """.trimIndent() + "\n"

    private fun javaUnitTest(packageName: String): String =
        """
        package $packageName;

        import static org.junit.Assert.assertEquals;

        import org.junit.Test;

        public class ExampleUnitTest {
            @Test
            public void additionIsCorrect() {
                assertEquals(4, 2 + 2);
            }
        }
        """.trimIndent() + "\n"

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private companion object {
        val GITIGNORE = """
            .gradle/
            build/
            local.properties
            .idea/
            *.iml
            .DS_Store
        """.trimIndent() + "\n"

        val XML_THEMES = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <style name="Theme.App" parent="Theme.Material3.DayNight.NoActionBar" />
            </resources>
        """.trimIndent() + "\n"

        val XML_LAYOUT = """
            <?xml version="1.0" encoding="utf-8"?>
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="match_parent"
                android:layout_height="match_parent"
                android:gravity="center"
                android:orientation="vertical">

                <TextView
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="@string/hello_world" />

            </LinearLayout>
        """.trimIndent() + "\n"
    }
}

/** Versions used by generated Android projects. */
object TemplateVersions {
    const val GRADLE = "9.6.0"
    const val AGP = "9.5.3"
    // Kotlin 2.4.10 keeps generated projects compatible with Hilt 2.61 (metadata <= 2.4.0) and KSP 2.3.16.
    const val KOTLIN = "2.4.10"
    const val CORE_KTX = "1.16.0"
    const val APPCOMPAT = "1.7.1"
    const val MATERIAL = "1.12.0"
    const val ACTIVITY_COMPOSE = "1.10.1"
    const val COMPOSE_BOM = "2025.06.01"
    const val JUNIT = "4.13.2"
    const val COMPILE_SDK = 36
    const val MIN_SDK = 24
    const val TARGET_SDK = 36
}
