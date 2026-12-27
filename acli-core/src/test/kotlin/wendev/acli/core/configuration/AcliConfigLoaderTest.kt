package wendev.acli.core.configuration

import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.InitProjectRequest
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.AcliAndroidConfig
import wendev.acli.core.domain.AcliBuildConfig
import wendev.acli.core.domain.AcliGenerationConfig
import wendev.acli.core.domain.AcliStructureConfig
import wendev.acli.core.domain.AcliTemplatesConfig
import wendev.acli.core.domain.BackendOption
import wendev.acli.core.domain.DatabaseOption
import wendev.acli.core.domain.DiOption
import wendev.acli.core.domain.NetworkingOption
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.StateManagementOption
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.generator.TemplateVersions
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AcliConfigLoaderTest {

    private val loader = AcliConfigLoader()

    @Test
    fun `loads a complete valid configuration`() {
        val result = loader.loadText(
            """
            # ACLI project configuration.
            version: 1

            project:
              name: "Demo App"
              package: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            build:
              gradle: "9.6.0"
              agp: "9.5.3"
              kotlin: "2.5.0"
              jdk: "21"

            android:
              compileSdk: 36
              minSdk: 24
              targetSdk: 36

            templates:
              set: default

            generation:
              tests: true
            """.trimIndent(),
        )

        val valid = assertIs<ConfigLoadResult.Valid>(result)
        val config = valid.configuration
        assertEquals(1, config.version)
        assertEquals("Demo App", config.project.name)
        assertEquals("com.example.demo", config.project.packageName)
        assertEquals("com.example.demo", config.project.applicationId)
        assertEquals(ProjectLanguage.KOTLIN, config.project.language)
        assertEquals(UiToolkit.COMPOSE, config.project.ui)
        assertEquals(AcliBuildConfig("9.6.0", "9.5.3", "2.5.0", "21"), config.build)
        assertEquals(AcliAndroidConfig(36, 24, 36), config.android)
        assertEquals(AcliTemplatesConfig("default"), config.templates)
        assertEquals(AcliGenerationConfig(true), config.generation)
    }

    @Test
    fun `applies defaults for optional sections`() {
        val result = loader.loadText(
            """
            version: 1
            project:
              name: Minimal
              package: com.example.minimal
              applicationId: com.example.minimal
              language: java
              ui: xml
            """.trimIndent(),
        )

        val config = assertIs<ConfigLoadResult.Valid>(result).configuration
        assertEquals(AcliTemplatesConfig("default"), config.templates)
        assertEquals(AcliGenerationConfig(true), config.generation)
        assertEquals(null, config.build)
        assertEquals(null, config.android)
    }

    @Test
    fun `honors comments and quoted scalar escapes`() {
        val result = loader.loadText(
            """
            version: 1 # schema
            project:
              name: "Demo # App" # trailing comment
              package: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose
            templates:
              set: "custom \"set\""
            generation:
              tests: false
            """.trimIndent(),
        )

        val config = assertIs<ConfigLoadResult.Valid>(result).configuration
        assertEquals("Demo # App", config.project.name)
        assertEquals(AcliTemplatesConfig("custom \"set\""), config.templates)
        assertEquals(AcliGenerationConfig(false), config.generation)
    }

    @Test
    fun `distinguishes missing files from invalid files`() = withTempDir { root ->
        val missing = loader.load(root)
        assertIs<ConfigLoadResult.Missing>(missing)

        Files.writeString(root.resolve("acli.yaml"), "")
        val empty = loader.load(root)
        val invalid = assertIs<ConfigLoadResult.Invalid>(empty)
        assertContains(invalid.errors.single().message, "empty")
    }

    @Test
    fun `round-trips configuration written by acli init`() = withTempDir { root ->
        val target = root.resolve("android")
        val creator = CreateProjectService(
            ProjectGenerator(),
            ProjectFileWriter(),
            BuildValidator { error("validation not used") },
        )
        creator.create(
            CreateProjectRequest(
                target,
                ProjectSpec(
                    projectName = "Demo Roundtrip",
                    packageName = "com.example.roundtrip",
                    applicationId = "com.example.roundtrip",
                    language = ProjectLanguage.KOTLIN,
                    ui = UiToolkit.XML,
                ),
            ),
        )
        InitProjectService(ProjectInspector(), ProjectFileWriter())
            .initialize(InitProjectRequest(target))

        val result = loader.load(target)

        val config = assertIs<ConfigLoadResult.Valid>(result).configuration
        assertEquals(4, config.version)
        assertEquals("Demo Roundtrip", config.project.name)
        assertEquals("com.example.roundtrip", config.project.packageName)
        assertEquals("com.example.roundtrip", config.project.namespace)
        assertEquals("com.example.roundtrip", config.project.applicationId)
        assertEquals(ProjectLanguage.KOTLIN, config.project.language)
        assertEquals(UiToolkit.XML, config.project.ui)
        assertEquals(AcliStructureConfig(), config.structure)
        assertEquals(
            AcliBuildConfig(
                gradle = TemplateVersions.GRADLE,
                agp = TemplateVersions.AGP,
                kotlin = TemplateVersions.KOTLIN,
            ),
            config.build,
        )
        assertEquals(
            AcliAndroidConfig(
                compileSdk = TemplateVersions.COMPILE_SDK,
                minSdk = TemplateVersions.MIN_SDK,
                targetSdk = TemplateVersions.TARGET_SDK,
            ),
            config.android,
        )
    }

    @Test
    fun `rejects duplicate keys and unknown fields with field paths`() {
        val duplicate = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                version: 1
                """.trimIndent(),
            ),
        )
        assertContains(duplicate.errors.single().message, "Duplicate key")
        assertEquals("version", duplicate.errors.single().path)

        val unknown = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                mystery: true
                project:
                  name: Demo
                  package: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                  extra: value
                """.trimIndent(),
            ),
        )
        assertEquals(setOf("mystery", "project.extra"), unknown.errors.map { it.path }.toSet())
        assertTrue(unknown.errors.all { it.message.startsWith("Unknown field") })
    }

    @Test
    fun `rejects missing required fields, unsupported versions, and wrong types`() {
        val missingFields = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: Demo
                """.trimIndent(),
            ),
        )
        assertEquals(
            setOf("project.package", "project.applicationId", "project.language", "project.ui"),
            missingFields.errors.map { it.path }.toSet(),
        )
        assertTrue(missingFields.errors.all { it.message.startsWith("Missing required field") })

        val missingVersion = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                project:
                  name: Demo
                  package: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("version"), missingVersion.errors.map { it.path })

        val unsupported = assertIs<ConfigLoadResult.Invalid>(loader.loadText("version: 5\n"))
        assertTrue(unsupported.errors.any { it.message.contains("Unsupported schema version") })
        assertTrue(unsupported.errors.any { it.message.contains("1, 2, 3, 4") })

        val wrongType = assertIs<ConfigLoadResult.Invalid>(loader.loadText("version: \"1\"\n"))
        assertTrue(wrongType.errors.any { it.message.contains("Expected an integer") })
    }

    @Test
    fun `loads schema version 2 with required namespace and keeps version 1 readable`() {
        val v2 = assertIs<ConfigLoadResult.Valid>(
            loader.loadText(
                """
                version: 2
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        ).configuration
        assertEquals(2, v2.version)
        assertEquals("com.example.demo", v2.project.namespace)

        val missingNamespace = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 2
                project:
                  name: Demo
                  package: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("project.namespace"), missingNamespace.errors.map { it.path })
        assertTrue(missingNamespace.errors.single().message.contains("Missing required field"))

        val invalidNamespace = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 2
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: "bad namespace"
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        )
        assertContains(invalidNamespace.errors.single().message, "Invalid namespace")

        val v1 = assertIs<ConfigLoadResult.Valid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: Demo
                  package: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        ).configuration
        assertEquals(1, v1.version)
        assertEquals(null, v1.project.namespace)

        val v1WithNamespace = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        )
        assertContains(v1WithNamespace.errors.single().message, "Unknown field")
        assertEquals("project.namespace", v1WithNamespace.errors.single().path)
    }

    @Test
    fun `loads schema version 3 with required structure and validates values`() {
        val v3 = assertIs<ConfigLoadResult.Valid>(
            loader.loadText(
                """
                version: 3
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                structure:
                  database: room
                  networking: retrofit
                  di: hilt
                  stateManagement: viewmodel
                """.trimIndent(),
            ),
        ).configuration
        assertEquals(3, v3.version)
        assertEquals(
            AcliStructureConfig(
                database = DatabaseOption.ROOM,
                networking = NetworkingOption.RETROFIT,
                di = DiOption.HILT,
                stateManagement = StateManagementOption.VIEWMODEL,
            ),
            v3.structure,
        )

        val missingStructure = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 3
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("structure"), missingStructure.errors.map { it.path })
        assertContains(missingStructure.errors.single().message, "Missing required field")

        val invalidStructure = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 3
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                structure:
                  database: sqlite
                  networking: volley
                  di: dagger
                  stateManagement: rxjava
                """.trimIndent(),
            ),
        )
        assertEquals(
            setOf("structure.database", "structure.networking", "structure.di", "structure.stateManagement"),
            invalidStructure.errors.map { it.path }.toSet(),
        )
        assertTrue(invalidStructure.errors.all { it.message.startsWith("Invalid value") })

        val v2WithStructure = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 2
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                structure:
                  database: none
                  networking: none
                  di: none
                  stateManagement: none
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("structure"), v2WithStructure.errors.map { it.path })
        assertContains(v2WithStructure.errors.single().message, "Unknown field")
    }

    @Test
    fun `loads extended state management ids in schema version 3 and rejects unknown ids`() {
        val expected = listOf(
            "none" to StateManagementOption.NONE,
            "viewmodel" to StateManagementOption.VIEWMODEL,
            "orbit" to StateManagementOption.ORBIT,
            "molecule" to StateManagementOption.MOLECULE,
            "ballast" to StateManagementOption.BALLAST,
        )
        for ((id, option) in expected) {
            val config = assertIs<ConfigLoadResult.Valid>(loader.loadText(v3Config(id))).configuration
            assertEquals(option, config.structure?.stateManagement, id)
        }

        val invalid = assertIs<ConfigLoadResult.Invalid>(loader.loadText(v3Config("circuit")))
        assertEquals(listOf("structure.stateManagement"), invalid.errors.map { it.path })
        assertContains(invalid.errors.single().message, "Invalid value 'circuit'")
        assertContains(invalid.errors.single().message, "ballast")
    }

    @Test
    fun `loads schema version 4 with backend selection and rejects missing or invalid backend`() {
        val expected = listOf(
            "none" to BackendOption.NONE,
            "firebase" to BackendOption.FIREBASE,
            "supabase" to BackendOption.SUPABASE,
        )
        for ((id, option) in expected) {
            val config = assertIs<ConfigLoadResult.Valid>(loader.loadText(v4Config(id))).configuration
            assertEquals(4, config.version)
            assertEquals(option, config.structure?.backend, id)
        }

        val missingBackend = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 4
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                structure:
                  database: none
                  networking: none
                  di: none
                  stateManagement: none
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("structure.backend"), missingBackend.errors.map { it.path })
        assertTrue(missingBackend.errors.single().message.contains("Missing required field"))

        val invalidBackend = assertIs<ConfigLoadResult.Invalid>(loader.loadText(v4Config("realm")))
        assertEquals(listOf("structure.backend"), invalidBackend.errors.map { it.path })
        assertContains(invalidBackend.errors.single().message, "Invalid value 'realm'")
        assertContains(invalidBackend.errors.single().message, "firebase")
        assertContains(invalidBackend.errors.single().message, "supabase")

        val unknownField = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(v4Config("none").trimEnd() + "\n  extra: none\n"),
        )
        assertEquals(listOf("structure.extra"), unknownField.errors.map { it.path })
        assertContains(unknownField.errors.single().message, "Unknown field")
    }

    @Test
    fun `rejects backend in schema version 3 as an unknown field`() {
        val v3WithBackend = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 3
                project:
                  name: Demo
                  package: com.example.demo
                  namespace: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                structure:
                  database: none
                  networking: none
                  di: none
                  stateManagement: none
                  backend: firebase
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("structure.backend"), v3WithBackend.errors.map { it.path })
        assertContains(v3WithBackend.errors.single().message, "Unknown field")

        val v3 = assertIs<ConfigLoadResult.Valid>(loader.loadText(v3Config("none"))).configuration
        assertEquals(BackendOption.NONE, v3.structure?.backend)
    }

    @Test
    fun `rejects invalid enums, identifiers, versions, and api levels`() {
        val invalid = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: "bad/name"
                  package: "not-a-package"
                  applicationId: "1com.example.app"
                  language: swift
                  ui: flutter
                build:
                  gradle: "9.6.0"
                  agp: "bad version!"
                android:
                  compileSdk: 0
                  minSdk: "24"
                templates:
                  set: " "
                generation:
                  tests: "yes"
                """.trimIndent(),
            ),
        )
        val byPath = invalid.errors.associateBy { it.path }
        assertContains(byPath.getValue("project.name").message, "path separators")
        assertContains(byPath.getValue("project.package").message, "Invalid package")
        assertContains(byPath.getValue("project.applicationId").message, "Invalid applicationId")
        assertContains(byPath.getValue("project.language").message, "Invalid language")
        assertContains(byPath.getValue("project.ui").message, "Invalid ui")
        assertContains(byPath.getValue("build.agp").message, "Invalid version syntax")
        assertContains(byPath.getValue("android.compileSdk").message, "positive integer")
        assertContains(byPath.getValue("android.minSdk").message, "Expected an integer")
        assertContains(byPath.getValue("templates.set").message, "must not be blank")
        assertContains(byPath.getValue("generation.tests").message, "Expected a boolean")
        assertTrue(!byPath.containsKey("build.gradle"))
    }

    @Test
    fun `rejects malformed syntax, tabs, and unsupported collections`() {
        val malformed = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                not a mapping line
                """.trimIndent(),
            ),
        )
        assertContains(malformed.errors.single().message, "key: value")

        val tabs = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText("version: 1\nproject:\n\tname: Demo\n"),
        )
        assertTrue(tabs.errors.any { it.message.contains("Tabs are not allowed") })

        val list = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: Demo
                  package: com.example.demo
                  applicationId: com.example.demo
                  language: kotlin
                  ui: compose
                generation:
                  tests: [true]
                """.trimIndent(),
            ),
        )
        assertContains(list.errors.single().message, "Lists and inline collections are not supported")
        assertEquals("generation.tests", list.errors.single().path)

        val unterminated = assertIs<ConfigLoadResult.Invalid>(
            loader.loadText(
                """
                version: 1
                project:
                  name: "Demo
                """.trimIndent(),
            ),
        )
        assertContains(unterminated.errors.single().message, "Unterminated quoted string")
        assertEquals("project.name", unterminated.errors.single().path)
    }

    private fun v3Config(stateManagement: String): String = """
        version: 3
        project:
          name: Demo
          package: com.example.demo
          namespace: com.example.demo
          applicationId: com.example.demo
          language: kotlin
          ui: compose
        structure:
          database: none
          networking: none
          di: none
          stateManagement: $stateManagement
    """.trimIndent()

    private fun v4Config(backend: String): String = """
        version: 4
        project:
          name: Demo
          package: com.example.demo
          namespace: com.example.demo
          applicationId: com.example.demo
          language: kotlin
          ui: compose
        structure:
          database: none
          networking: none
          di: none
          stateManagement: none
          backend: $backend
    """.trimIndent()

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-config-loader-test-")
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
