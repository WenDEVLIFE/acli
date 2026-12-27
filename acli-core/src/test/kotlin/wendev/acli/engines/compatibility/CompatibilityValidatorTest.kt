package wendev.acli.engines.compatibility

import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.AcliAndroidConfig
import wendev.acli.core.domain.AcliBuildConfig
import wendev.acli.core.domain.AcliConfiguration
import wendev.acli.core.domain.AcliGenerationConfig
import wendev.acli.core.domain.AcliProjectConfig
import wendev.acli.core.domain.AcliTemplatesConfig
import wendev.acli.core.domain.FindingSeverity
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CompatibilityValidatorTest {

    private val validator = CompatibilityValidator()
    private val inspector = ProjectInspector()
    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )

    @Test
    fun `generated project with compatible versions has no findings`() = withTempDir { temp ->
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

        val findings = validator.validate(inspector.inspect(target))

        assertTrue(findings.isEmpty(), "Expected no findings but was $findings")
    }

    @Test
    fun `reports incompatible Gradle, JDK, Kotlin, and SDK ordering`() = withTempDir { temp ->
        val target = temp.resolve("bad")
        write(target, "settings.gradle.kts", "rootProject.name = \"bad\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
                id("org.jetbrains.kotlin.android") version "2.0.0"
            }

            android {
                namespace = "com.example.bad"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.bad"
                    minSdk = 30
                    targetSdk = 24
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_11
                    targetCompatibility = JavaVersion.VERSION_11
                }
            }
            """.trimIndent(),
        )
        write(
            target,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.0-bin.zip\n",
        )

        val findings = validator.validate(inspector.inspect(target))
        val byRule = findings.associateBy { it.ruleId }

        assertTrue(byRule.containsKey("gradle-min-for-agp-9.5"))
        assertTrue(byRule.containsKey("jdk-min-for-agp-9"))
        assertTrue(byRule.containsKey("kotlin-min-for-agp-9"))
        assertTrue(byRule.containsKey("sdk-level-order"))
        assertTrue(findings.all { it.severity == FindingSeverity.ERROR })

        val gradleFinding = byRule.getValue("gradle-min-for-agp-9.5")
        assertEquals("gradle/wrapper/gradle-wrapper.properties", gradleFinding.file)
        assertContains(gradleFinding.value.orEmpty(), "gradle=9.3.0")
        assertContains(gradleFinding.value.orEmpty(), "required>=9.6.0")
        assertContains(gradleFinding.message, "9.6.0 or newer")

        val jdkFinding = byRule.getValue("jdk-min-for-agp-9")
        assertEquals("build.gradle.kts", jdkFinding.file)
        assertContains(jdkFinding.value.orEmpty(), "jdk=11")
        assertTrue(jdkFinding.remediation?.isNotBlank() == true)

        val kotlinFinding = byRule.getValue("kotlin-min-for-agp-9")
        assertContains(kotlinFinding.value.orEmpty(), "kotlin=2.0.0")

        val sdkFinding = byRule.getValue("sdk-level-order")
        assertContains(sdkFinding.message, "Module : declares minSdk 30 greater than targetSdk 24")
        assertEquals("build.gradle.kts", sdkFinding.file)
    }

    @Test
    fun `reports minSdk greater than compileSdk when targetSdk is absent`() = withTempDir { temp ->
        val target = temp.resolve("sdk-order")
        write(target, "settings.gradle.kts", "rootProject.name = \"sdk-order\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
                id("org.jetbrains.kotlin.android") version "2.4.10"
            }

            android {
                namespace = "com.example.sdkorder"
                compileSdk = 34
                defaultConfig {
                    applicationId = "com.example.sdkorder"
                    minSdk = 36
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
            """.trimIndent(),
        )
        write(
            target,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.6.0-bin.zip\n",
        )

        val findings = validator.validate(inspector.inspect(target))
        val sdkFinding = findings.single { it.ruleId == "sdk-level-order" }

        assertEquals(FindingSeverity.ERROR, sdkFinding.severity)
        assertContains(sdkFinding.message, "Module : declares minSdk 36 greater than compileSdk 34")
        assertEquals("build.gradle.kts", sdkFinding.file)
    }

    @Test
    fun `reports informational findings for unknown Gradle and JDK versions`() = withTempDir { temp ->
        val target = temp.resolve("partial")
        write(target, "settings.gradle.kts", "rootProject.name = \"partial\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            android {
                namespace = "com.example.partial"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.partial"
                }
            }
            """.trimIndent(),
        )

        val findings = validator.validate(inspector.inspect(target))

        assertEquals(
            setOf("gradle-min-for-agp-9.5-unknown-gradle", "jdk-min-for-agp-9-unknown-jdk"),
            findings.map { it.ruleId }.toSet(),
        )
        assertTrue(findings.all { it.severity == FindingSeverity.INFO })
        assertTrue(findings.all { it.message.contains("unknown") })
        // Kotlin is absent in this fixture; the Kotlin requirement is skipped rather than reported.
        assertTrue(findings.none { it.ruleId.contains("kotlin") })
    }

    @Test
    fun `reports informational finding when AGP version is unknown`() = withTempDir { temp ->
        val target = temp.resolve("agp-unknown")
        write(target, "settings.gradle.kts", "rootProject.name = \"agp-unknown\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application")
            }

            android {
                namespace = "com.example.agpunknown"
            }
            """.trimIndent(),
        )

        val findings = validator.validate(inspector.inspect(target))

        assertEquals(listOf("agp-unknown"), findings.map { it.ruleId })
        assertEquals(FindingSeverity.INFO, findings.single().severity)
        assertContains(findings.single().message, "unknown")
    }

    @Test
    fun `reports informational finding when no rule covers the AGP version`() = withTempDir { temp ->
        val target = temp.resolve("uncovered")
        write(target, "settings.gradle.kts", "rootProject.name = \"uncovered\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "8.7.3"
                id("org.jetbrains.kotlin.android") version "2.5.0"
            }

            android {
                namespace = "com.example.uncovered"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.uncovered"
                    minSdk = 24
                    targetSdk = 36
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
            """.trimIndent(),
        )
        write(
            target,
            "gradle/wrapper/gradle-wrapper.properties",
            "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.7.0-bin.zip\n",
        )

        val findings = validator.validate(inspector.inspect(target))

        assertEquals(listOf("agp-no-rule"), findings.map { it.ruleId })
        assertEquals(FindingSeverity.INFO, findings.single().severity)
        assertContains(findings.single().message, "No compatibility rule")
    }

    @Test
    fun `uses configuration values as fallback when inspection facts are unknown`() = withTempDir { temp ->
        val target = temp.resolve("fallback")
        write(target, "settings.gradle.kts", "rootProject.name = \"fallback\"\n")
        write(
            target,
            "build.gradle.kts",
            """
            plugins {
                id("com.android.application") version "9.5.3"
            }

            android {
                namespace = "com.example.fallback"
                compileSdk = 36
                defaultConfig {
                    applicationId = "com.example.fallback"
                    minSdk = 24
                    targetSdk = 36
                }
            }
            """.trimIndent(),
        )
        val configuration = AcliConfiguration(
            version = 1,
            project = AcliProjectConfig(
                name = "Fallback",
                packageName = "com.example.fallback",
                applicationId = "com.example.fallback",
                language = ProjectLanguage.KOTLIN,
                ui = UiToolkit.XML,
            ),
            build = AcliBuildConfig(gradle = "9.6.0", agp = "9.5.3", kotlin = "2.5.0", jdk = "17"),
            android = AcliAndroidConfig(compileSdk = 36, minSdk = 24, targetSdk = 36),
            templates = AcliTemplatesConfig(),
            generation = AcliGenerationConfig(),
        )

        val findings = validator.validate(inspector.inspect(target), configuration)

        // Gradle/JDK/Kotlin unknown inspection facts are satisfied by acli.yaml values, so no
        // compatibility findings remain (SDK ordering facts are unknown in inspection and skipped).
        assertTrue(findings.isEmpty(), "Expected no findings but was $findings")
    }

    @Test
    fun `compares and parses tool versions numerically`() {
        val agp95 = ToolVersion.parse("9.5.3")!!
        val gradle96 = ToolVersion.parse("9.6.0")!!
        val gradle10 = ToolVersion.parse("10.0.0")!!
        val jdk17 = ToolVersion.parse("17")!!

        assertTrue(agp95 < gradle96)
        assertTrue(gradle10 > gradle96)
        assertEquals(0, jdk17.compareTo(ToolVersion.parse("17.0.0")!!))
        assertEquals(null, ToolVersion.parse("9.6.0-beta1"))
        assertEquals(null, ToolVersion.parse(""))
    }

    private fun write(root: Path, relative: String, content: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-compatibility-validator-test-")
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
