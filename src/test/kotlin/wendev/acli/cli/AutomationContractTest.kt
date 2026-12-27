package wendev.acli.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import wendev.acli.AcliCommand
import wendev.acli.core.application.CreateProjectRequest
import wendev.acli.core.application.CreateProjectService
import wendev.acli.core.application.InitProjectRequest
import wendev.acli.core.application.InitProjectService
import wendev.acli.core.common.BuildValidator
import wendev.acli.core.common.ProjectFileWriter
import wendev.acli.core.domain.ProjectLanguage
import wendev.acli.core.domain.ProjectSpec
import wendev.acli.core.domain.UiToolkit
import wendev.acli.engines.generator.ProjectGenerator
import wendev.acli.engines.project.ProjectInspector
import wendev.acli.automationExitCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutomationContractTest {

    private val creator = CreateProjectService(
        ProjectGenerator(),
        ProjectFileWriter(),
        BuildValidator { error("validation not used") },
    )
    private val initializer = InitProjectService(ProjectInspector(), ProjectFileWriter())

    @Test
    fun `inspect json is a single deterministic valid document with errors on stderr`() = withTempDir { temp ->
        val target = newProject(temp.resolve("project"))

        val first = runJson("inspect \"${target.toCliPath()}\" --json")
        val second = runJson("inspect \"${target.toCliPath()}\" --json")

        assertEquals(0, first.statusCode)
        assertEquals("", first.stderr.trim())
        assertEquals(first.stdout, second.stdout)
        assertMachineReadable(first, "inspect")
        val body = assertNotNull(first.body)
        assertEquals(1, body["schemaVersion"])
        assertEquals("inspect", body.string("command"))
        assertEquals(expectedTarget(target), body.string("target"))
        assertEquals("detected", body.obj("projectName").string("state"))
        assertEquals("Demo App", body.obj("projectName")["value"])
        assertEquals("detected", body.obj("androidProject").string("state"))
        assertEquals(true, body.obj("androidProject")["value"])
        val modules = body.array("modules")
        assertEquals(1, modules.size)
        val module = modules.single().asObject()
        assertEquals(":app", module.string("name"))
        assertEquals("detected", module.obj("buildScript").string("state"))
        assertEquals(36, module.obj("androidSdk").obj("compileSdk")["value"])
        assertTrue(module.array("dependencies").isNotEmpty())
        val catalog = body.obj("versionCatalog")
        assertEquals(true, catalog.obj("present")["value"])
        assertTrue(catalog.array("libraries").isNotEmpty())
        assertTrue(body.array("diagnostics").isEmpty())

        val missing = runJson("inspect \"${temp.resolve("missing").toCliPath()}\" --json")
        assertEquals(1, missing.statusCode)
        assertEquals("", missing.stdout)
        assertContains(missing.stderr, "does not exist")
        assertNull(missing.body)
    }

    @Test
    fun `validate and doctor json reports findings and preserve exit codes and stream separation`() = withTempDir { temp ->
        val clean = newProject(temp.resolve("clean"))
        val validateClean = runJson("validate \"${clean.toCliPath()}\" --json")

        assertEquals(0, validateClean.statusCode)
        assertEquals("", validateClean.stderr.trim())
        assertMachineReadable(validateClean, "validate clean")
        val cleanBody = assertNotNull(validateClean.body)
        assertEquals(1, cleanBody["schemaVersion"])
        assertEquals("validate", cleanBody.string("command"))
        assertEquals(true, cleanBody["valid"])
        assertEquals(0, cleanBody.obj("summary")["total"])
        assertTrue(cleanBody.array("findings").isEmpty())

        val doctorClean = runJson("doctor \"${clean.toCliPath()}\" --json")
        assertEquals(0, doctorClean.statusCode)
        assertEquals("", doctorClean.stderr.trim())
        assertMachineReadable(doctorClean, "doctor clean")
        val doctorCleanBody = assertNotNull(doctorClean.body)
        assertEquals("doctor", doctorCleanBody.string("command"))
        assertEquals(0, doctorCleanBody.obj("summary")["total"])
        assertTrue(doctorCleanBody.array("findings").isEmpty())

        val broken = newProject(temp.resolve("broken"))
        val wrapper = broken.resolve("gradle/wrapper/gradle-wrapper.properties")
        Files.writeString(wrapper, Files.readString(wrapper).replace("9.6.0", "9.3.0"))

        val validateBad = runJson("validate \"${broken.toCliPath()}\" --json")
        assertEquals(3, validateBad.statusCode)
        assertMachineReadable(validateBad, "validate bad")
        assertContains(validateBad.stderr, "Validation failed")
        val badBody = assertNotNull(validateBad.body)
        assertEquals(false, badBody["valid"])
        assertTrue((badBody.obj("summary")["errors"] as Int) >= 1)
        val validateFindings = badBody.array("findings").map { it.asObject() }
        assertTrue(validateFindings.any { it["ruleId"] == "gradle-min-for-agp-9.5" })
        assertTrue(validateFindings.all { it["severity"] == "ERROR" })

        val doctorBad = runJson("doctor \"${broken.toCliPath()}\" --json")
        assertEquals(3, doctorBad.statusCode)
        assertMachineReadable(doctorBad, "doctor bad")
        assertContains(doctorBad.stderr, "Doctor found")
        val doctorFindings = assertNotNull(doctorBad.body).array("findings").map { it.asObject() }
        assertTrue(doctorFindings.any { it["ruleId"] == "gradle-min-for-agp-9.5" })
    }

    @Test
    fun `doctor fix json reports dry run, apply and no-op remediation deterministically`() = withTempDir { temp ->
        val target = newProject(temp.resolve("remediation"))
        initializer.initialize(InitProjectRequest(target))
        val config = target.resolve("acli.yaml")
        val mismatched = Files.readString(config).replace("name: \"Demo App\"", "name: \"Wrong App\"")
        Files.writeString(config, mismatched)

        val dryRun = runJson("doctor \"${target.toCliPath()}\" --fix --dry-run --json")
        assertEquals(0, dryRun.statusCode)
        assertEquals("", dryRun.stderr.trim())
        assertMachineReadable(dryRun, "doctor fix dry-run")
        val dryBody = assertNotNull(dryRun.body)
        assertEquals("doctor", dryBody.string("command"))
        val dryRemediation = dryBody.obj("remediation")
        assertEquals(true, dryRemediation["enabled"])
        assertEquals(true, dryRemediation["dryRun"])
        assertEquals("acli-remediation-catalogue/1", dryRemediation.string("catalogueVersion"))
        assertEquals(false, dryRemediation["applied"])
        assertEquals(false, dryRemediation["rolledBack"])
        assertEquals(1, dryRemediation.array("changes").size)
        val dryAction = dryRemediation.array("actions")
            .map { it.asObject() }
            .single { it["ruleId"] == "config-mismatch" && it["field"] == "project.name" }
        assertEquals("fixable", dryAction["status"])
        assertEquals(mismatched, Files.readString(config))

        val dryRunAgain = runJson("doctor \"${target.toCliPath()}\" --fix --dry-run --json")
        assertEquals(dryRun.stdout, dryRunAgain.stdout)

        val applied = runJson("doctor \"${target.toCliPath()}\" --fix --json")
        assertEquals(0, applied.statusCode)
        assertEquals("", applied.stderr.trim())
        assertMachineReadable(applied, "doctor fix apply")
        val appliedBody = assertNotNull(applied.body)
        assertTrue(appliedBody.array("findings").isEmpty())
        val appliedRemediation = appliedBody.obj("remediation")
        assertEquals(true, appliedRemediation["applied"])
        assertEquals(false, appliedRemediation["dryRun"])
        assertEquals(false, appliedRemediation["rolledBack"])
        val appliedAction = appliedRemediation.array("actions")
            .map { it.asObject() }
            .single { it["ruleId"] == "config-mismatch" && it["field"] == "project.name" }
        assertEquals("applied", appliedAction["status"])
        assertContains(Files.readString(config), "name: \"Demo App\"")

        val noOp = runJson("doctor \"${target.toCliPath()}\" --fix --json")
        assertEquals(0, noOp.statusCode)
        assertMachineReadable(noOp, "doctor fix no-op")
        val noOpRemediation = assertNotNull(noOp.body).obj("remediation")
        assertEquals(false, noOpRemediation["applied"])
        assertTrue(noOpRemediation.array("changes").isEmpty())
        assertTrue(noOpRemediation.array("actions").isEmpty())

        val validateAfterFix = runJson("validate \"${target.toCliPath()}\" --json")
        assertEquals(0, validateAfterFix.statusCode)
        assertMachineReadable(validateAfterFix, "validate after fix")
        val validateBody = assertNotNull(validateAfterFix.body)
        assertEquals(true, validateBody["valid"])
        assertTrue(validateBody.array("findings").isEmpty())
    }

    @Test
    fun `setup json reports dry run apply and no-op deterministically and refuses missing flags`() = withTempDir { temp ->
        val target = newProject(temp.resolve("setup"))
        initializer.initialize(InitProjectRequest(target))
        val cliPath = target.toCliPath()

        val dryRun = runJson("setup \"$cliPath\" --database room --di hilt --dry-run --json")
        assertEquals(0, dryRun.statusCode)
        assertEquals("", dryRun.stderr.trim())
        assertMachineReadable(dryRun, "setup dry-run")
        val dryBody = assertNotNull(dryRun.body)
        assertEquals("setup", dryBody.string("command"))
        assertEquals("reconfigure", dryBody.string("mode"))
        assertEquals("dry-run", dryBody.string("result"))
        assertEquals(true, dryBody["dryRun"])
        assertEquals("none", dryBody.obj("currentSelections").string("database"))
        assertEquals("room", dryBody.obj("selections").string("database"))
        assertEquals("hilt", dryBody.obj("selections").string("di"))
        assertEquals("none", dryBody.obj("selections").string("networking"))
        assertEquals(6, dryBody.array("changes").size)
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))
        val dryAgain = runJson("setup \"$cliPath\" --database room --di hilt --dry-run --json")
        assertEquals(dryRun.stdout, dryAgain.stdout)

        val applied = runJson("setup \"$cliPath\" --database room --di hilt --json")
        assertEquals(0, applied.statusCode)
        assertEquals("", applied.stderr.trim())
        assertMachineReadable(applied, "setup apply")
        val appliedBody = assertNotNull(applied.body)
        assertEquals("applied", appliedBody.string("result"))
        assertEquals(false, appliedBody["rolledBack"])
        assertEquals(6, appliedBody.array("changes").size)
        assertEquals("room", appliedBody.obj("selections").string("database"))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  database: room")
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/data/local/AppDatabase.kt")))

        val noOp = runJson("setup \"$cliPath\" --database room --json")
        assertEquals(0, noOp.statusCode)
        assertMachineReadable(noOp, "setup no-op")
        val noOpBody = assertNotNull(noOp.body)
        assertEquals("no-op", noOpBody.string("result"))
        assertEquals("hilt", noOpBody.obj("selections").string("di"))
        assertTrue(noOpBody.array("changes").isEmpty())

        val missingFlags = runJson("setup \"$cliPath\" --json")
        assertEquals(2, missingFlags.statusCode)
        assertEquals("", missingFlags.stdout)
        assertContains(missingFlags.stderr, "explicit selection flags")

        val validate = runJson("validate \"$cliPath\" --json")
        assertEquals(0, validate.statusCode)
        assertMachineReadable(validate, "validate after setup")
        assertEquals(true, assertNotNull(validate.body)["valid"])
    }

    @Test
    fun `setup json reports extended state management selection as a single deterministic document`() = withTempDir { temp ->
        val target = newProject(temp.resolve("setup-state"))
        initializer.initialize(InitProjectRequest(target))
        val cliPath = target.toCliPath()

        val dryRun = runJson("setup \"$cliPath\" --state orbit --dry-run --json")
        assertEquals(0, dryRun.statusCode)
        assertEquals("", dryRun.stderr.trim())
        assertMachineReadable(dryRun, "setup extended dry-run")
        val dryBody = assertNotNull(dryRun.body)
        assertEquals("none", dryBody.obj("currentSelections").string("stateManagement"))
        assertEquals("orbit", dryBody.obj("selections").string("stateManagement"))
        assertEquals("none", dryBody.obj("selections").string("database"))
        assertEquals("none", dryBody.obj("selections").string("networking"))
        assertEquals("none", dryBody.obj("selections").string("di"))
        assertEquals(4, dryBody.array("changes").size)
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppOrbitViewModel.kt")))
        val dryAgain = runJson("setup \"$cliPath\" --state orbit --dry-run --json")
        assertEquals(dryRun.stdout, dryAgain.stdout)

        val applied = runJson("setup \"$cliPath\" --state orbit --json")
        assertEquals(0, applied.statusCode)
        assertEquals("", applied.stderr.trim())
        assertMachineReadable(applied, "setup extended apply")
        val appliedBody = assertNotNull(applied.body)
        assertEquals(
            setOf(
                "schemaVersion", "command", "target", "mode", "result", "dryRun", "currentSelections",
                "selections", "changes", "rolledBack", "failureMessage", "configFile", "buildValidation",
            ),
            appliedBody.keys,
        )
        assertEquals(
            setOf("database", "networking", "di", "stateManagement", "backend"),
            appliedBody.obj("selections").keys,
        )
        assertEquals(
            setOf("database", "networking", "di", "stateManagement", "backend"),
            appliedBody.obj("currentSelections").keys,
        )
        assertEquals("none", appliedBody.obj("selections").string("backend"))
        assertEquals("none", appliedBody.obj("currentSelections").string("backend"))
        assertEquals("orbit", appliedBody.obj("selections").string("stateManagement"))
        assertEquals("applied", appliedBody.string("result"))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  stateManagement: orbit")
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/presentation/AppOrbitViewModel.kt")))

        val noOp = runJson("setup \"$cliPath\" --state orbit --json")
        assertEquals(0, noOp.statusCode)
        assertMachineReadable(noOp, "setup extended no-op")
        val noOpBody = assertNotNull(noOp.body)
        assertEquals("no-op", noOpBody.string("result"))
        assertEquals("orbit", noOpBody.obj("selections").string("stateManagement"))
        assertTrue(noOpBody.array("changes").isEmpty())
    }

    @Test
    fun `setup json reports firebase backend as a single deterministic document`() = withTempDir { temp ->
        val target = newProject(temp.resolve("setup-backend"))
        initializer.initialize(InitProjectRequest(target))
        val cliPath = target.toCliPath()

        val dryRun = runJson("setup \"$cliPath\" --backend firebase --dry-run --json")
        assertEquals(0, dryRun.statusCode)
        assertEquals("", dryRun.stderr.trim())
        assertMachineReadable(dryRun, "setup backend dry-run")
        val dryBody = assertNotNull(dryRun.body)
        assertEquals("none", dryBody.obj("currentSelections").string("backend"))
        assertEquals("firebase", dryBody.obj("selections").string("backend"))
        assertEquals("none", dryBody.obj("selections").string("database"))
        assertTrue(dryBody.array("changes").isNotEmpty())
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/data/backend/FirebaseProvider.kt")))
        assertFalse(Files.exists(target.resolve("app/google-services.json")))
        val dryAgain = runJson("setup \"$cliPath\" --backend firebase --dry-run --json")
        assertEquals(dryRun.stdout, dryAgain.stdout)

        val applied = runJson("setup \"$cliPath\" --backend firebase --json")
        assertEquals(0, applied.statusCode)
        assertEquals("", applied.stderr.trim())
        assertMachineReadable(applied, "setup backend apply")
        val appliedBody = assertNotNull(applied.body)
        assertEquals("applied", appliedBody.string("result"))
        assertEquals("firebase", appliedBody.obj("selections").string("backend"))
        assertEquals("none", appliedBody.obj("currentSelections").string("backend"))
        assertEquals(
            setOf("database", "networking", "di", "stateManagement", "backend"),
            appliedBody.obj("selections").keys,
        )
        assertEquals(
            setOf("database", "networking", "di", "stateManagement", "backend"),
            appliedBody.obj("currentSelections").keys,
        )
        assertFalse(appliedBody.containsKey("guidance"))
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: firebase")
        assertTrue(
            Files.isRegularFile(
                target.resolve("app/src/main/kotlin/com/example/demo/data/backend/FirebaseProvider.kt"),
            ),
        )
        assertFalse(Files.exists(target.resolve("app/google-services.json")))

        val noOp = runJson("setup \"$cliPath\" --backend firebase --json")
        assertEquals(0, noOp.statusCode)
        assertMachineReadable(noOp, "setup backend no-op")
        val noOpBody = assertNotNull(noOp.body)
        assertEquals("no-op", noOpBody.string("result"))
        assertEquals("firebase", noOpBody.obj("selections").string("backend"))
        assertTrue(noOpBody.array("changes").isEmpty())
    }

    @Test
    fun `deps report and edit commands emit structured output and errors stay on stderr`() = withTempDir { temp ->
        val target = newProject(temp.resolve("deps"))
        val report = runJson("deps \"${target.toCliPath()}\" --json")

        assertEquals(0, report.statusCode)
        assertMachineReadable(report, "deps report")
        val reportBody = assertNotNull(report.body)
        assertEquals("deps", reportBody.string("command"))
        assertEquals(":app", reportBody.array("modules").single().asObject().string("name"))
        assertTrue(reportBody.array("findings").isEmpty())

        val buildFile = target.resolve("app/build.gradle.kts")
        val buildBefore = Files.readString(buildFile)
        val dryRun = runJson("deps add com.example:lib:1.0 --path \"${target.toCliPath()}\" --dry-run --json")
        assertEquals(0, dryRun.statusCode)
        assertMachineReadable(dryRun, "deps add dry-run")
        val dryBody = assertNotNull(dryRun.body)
        assertEquals("deps add", dryBody.string("command"))
        assertEquals("dry-run", dryBody.string("result"))
        assertEquals(true, dryBody["dryRun"])
        assertEquals(false, dryBody["applied"])
        assertEquals(false, dryBody["rolledBack"])
        assertEquals("app/build.gradle.kts", dryBody.array("changes").single().asObject().string("path"))
        assertTrue(dryBody.containsKey("buildValidation"))
        assertNull(dryBody["buildValidation"])
        assertEquals(buildBefore, Files.readString(buildFile))

        val applied = runJson("deps add com.example:lib:1.0 --path \"${target.toCliPath()}\" --json")
        assertEquals(0, applied.statusCode)
        assertMachineReadable(applied, "deps add apply")
        val appliedBody = assertNotNull(applied.body)
        assertEquals("applied", appliedBody.string("result"))
        assertEquals(true, appliedBody["applied"])
        assertContains(Files.readString(buildFile), "implementation(\"com.example:lib:1.0\")")

        val duplicate = runJson("deps add com.example:lib:1.0 --path \"${target.toCliPath()}\" --json")
        assertEquals(1, duplicate.statusCode)
        assertEquals("", duplicate.stdout)
        assertContains(duplicate.stderr, "com.example:lib:1.0")
        assertNull(duplicate.body)

        val catalogAdd = runJson(
            "deps catalog add com.example:other:2.0 --alias demo-other --path \"${target.toCliPath()}\" --json",
        )
        assertEquals(0, catalogAdd.statusCode)
        assertMachineReadable(catalogAdd, "deps catalog add")
        val catalogBody = assertNotNull(catalogAdd.body)
        assertEquals("deps catalog add", catalogBody.string("command"))
        assertEquals("applied", catalogBody.string("result"))
        assertEquals("gradle/libs.versions.toml", catalogBody.array("changes").single().asObject().string("path"))
        assertContains(Files.readString(target.resolve("gradle/libs.versions.toml")), "demo-other")
    }

    @Test
    fun `create init generate and migrate json outputs are structured and non-interactive`() = withTempDir { temp ->
        val target = temp.resolve("demo")
        val cliPath = target.toCliPath()

        val create = runJson(
            "create \"$cliPath\" --name \"Demo App\" --package com.example.demo --language kotlin --ui compose --json",
        )
        assertEquals(0, create.statusCode)
        assertMachineReadable(create, "create")
        val createBody = assertNotNull(create.body)
        assertEquals("create", createBody.string("command"))
        assertEquals("created", createBody.string("result"))
        assertEquals(false, createBody["dryRun"])
        assertTrue(createBody.array("files").map { it as String }.contains("settings.gradle.kts"))
        assertNull(createBody["buildValidation"])

        val createConflict = runJson(
            "create \"$cliPath\" --name \"Demo App\" --package com.example.demo --language kotlin --ui compose --json",
        )
        assertEquals(1, createConflict.statusCode)
        assertEquals("", createConflict.stdout)
        assertContains(createConflict.stderr, "not empty")

        val init = runJson("init \"$cliPath\" --json")
        assertEquals(0, init.statusCode)
        assertMachineReadable(init, "init")
        val initBody = assertNotNull(init.body)
        assertEquals("init", initBody.string("command"))
        assertEquals("acli.yaml", initBody.string("configFile"))
        assertEquals(false, initBody["overwritten"])
        assertContains(initBody.string("content"), "version: 4")
        assertContains(initBody.string("content"), "  database: none")
        assertContains(initBody.string("content"), "  backend: none")

        val initConflict = runJson("init \"$cliPath\" --json")
        assertEquals(1, initConflict.statusCode)
        assertEquals("", initConflict.stdout)
        assertContains(initConflict.stderr, "already exists")

        val screenDryRun = runJson("generate screen Home --path \"$cliPath\" --dry-run --json")
        assertEquals(0, screenDryRun.statusCode)
        assertMachineReadable(screenDryRun, "generate screen dry-run")
        val screenDryBody = assertNotNull(screenDryRun.body)
        assertEquals("generate screen", screenDryBody.string("command"))
        assertEquals("dry-run", screenDryBody.string("result"))
        assertEquals("create", screenDryBody.array("changes").single().asObject().string("action"))
        assertFalse(Files.exists(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))

        val screenApplied = runJson("generate screen Home --path \"$cliPath\" --json")
        assertEquals(0, screenApplied.statusCode)
        assertMachineReadable(screenApplied, "generate screen apply")
        assertEquals("applied", assertNotNull(screenApplied.body).string("result"))
        assertTrue(Files.isRegularFile(target.resolve("app/src/main/kotlin/com/example/demo/ui/HomeScreen.kt")))

        val screenDuplicate = runJson("generate screen Home --path \"$cliPath\" --json")
        assertEquals(1, screenDuplicate.statusCode)
        assertEquals("", screenDuplicate.stdout)
        assertContains(screenDuplicate.stderr, "already exists")

        val integration = runJson("generate integration room --path \"$cliPath\" --json")
        assertEquals(0, integration.statusCode)
        assertMachineReadable(integration, "generate integration")
        val integrationBody = assertNotNull(integration.body)
        assertEquals("generate integration", integrationBody.string("command"))
        assertEquals("applied", integrationBody.string("result"))
        assertEquals(3, integrationBody.array("changes").size)

        val integrationDuplicate = runJson("generate integration room --path \"$cliPath\" --json")
        assertEquals(1, integrationDuplicate.statusCode)
        assertEquals("", integrationDuplicate.stdout)
        assertContains(integrationDuplicate.stderr, "already present")

        val list = runJson("migrate --list --json")
        assertEquals(0, list.statusCode)
        assertMachineReadable(list, "migrate list")
        val listBody = assertNotNull(list.body)
        assertEquals("migrate", listBody.string("command"))
        assertEquals("list", listBody.string("action"))
        assertEquals(4, listBody["latestVersion"])
        assertEquals(
            listOf(
                "config-v1-to-v2-namespace",
                "config-v2-to-v3-structure",
                "config-v3-to-v4-backend",
            ),
            listBody.array("steps").map { it.asObject().string("id") },
        )

        val alreadyCurrent = runJson("migrate \"$cliPath\" --json")
        assertEquals(0, alreadyCurrent.statusCode)
        assertMachineReadable(alreadyCurrent, "migrate already-current")
        val currentBody = assertNotNull(alreadyCurrent.body)
        assertEquals("already-current", currentBody.string("result"))
        assertEquals(true, currentBody["alreadyCurrent"])
        assertEquals(4, currentBody["currentVersion"])
        assertEquals(4, currentBody["targetVersion"])
        assertTrue(currentBody.array("steps").isEmpty())
        assertTrue(currentBody.array("changes").isEmpty())
        assertNull(currentBody["backup"])

        Files.writeString(target.resolve("acli.yaml"), V1_CONFIG)
        val migrateDryRun = runJson("migrate \"$cliPath\" --dry-run --json")
        assertEquals(0, migrateDryRun.statusCode)
        assertMachineReadable(migrateDryRun, "migrate dry-run")
        val dryRunBody = assertNotNull(migrateDryRun.body)
        assertEquals("dry-run", dryRunBody.string("result"))
        assertEquals(1, dryRunBody["currentVersion"])
        assertEquals(4, dryRunBody["targetVersion"])
        assertEquals(2, dryRunBody.array("changes").size)
        assertEquals("acli.yaml.v1.bak", dryRunBody["backup"])
        assertContains(Files.readString(target.resolve("acli.yaml")), "version: 1")

        val migrateApplied = runJson("migrate \"$cliPath\" --json")
        assertEquals(0, migrateApplied.statusCode)
        assertMachineReadable(migrateApplied, "migrate apply")
        val appliedBody = assertNotNull(migrateApplied.body)
        assertEquals("applied", appliedBody.string("result"))
        assertEquals(true, appliedBody["applied"])
        assertEquals("acli.yaml.v1.bak", appliedBody["backup"])
        assertTrue(appliedBody.array("validationErrors").isEmpty())
        assertContains(Files.readString(target.resolve("acli.yaml")), "version: 4")
        assertContains(Files.readString(target.resolve("acli.yaml")), "  backend: none")
        assertTrue(Files.isRegularFile(target.resolve("acli.yaml.v1.bak")))
    }

    @Test
    fun `every command exposes json flag and usage errors map to exit code 2 without styling`() {
        val helpCommands = listOf(
            "inspect --help",
            "validate --help",
            "deps --help",
            "deps add --help",
            "deps remove --help",
            "deps update --help",
            "deps catalog add --help",
            "deps catalog update --help",
            "deps catalog remove --help",
            "doctor --help",
            "create --help",
            "init --help",
            "migrate --help",
            "setup --help",
            "generate screen --help",
            "generate integration --help",
        )
        for (helpCommand in helpCommands) {
            val result = AcliCommand().test(helpCommand)
            assertEquals(0, result.statusCode, helpCommand)
            assertContains(result.stdout, "--json", message = helpCommand)
            assertFalse(result.stdout.contains('\u001b'), "$helpCommand: unexpected ANSI escape")
            assertFalse(result.stderr.contains('\u001b'), "$helpCommand: unexpected ANSI escape")
        }

        val usageError = assertFailsWith<CliktError> {
            AcliCommand().parse(listOf("create"))
        }
        assertTrue(usageError is UsageError)
        assertEquals(2, automationExitCode(usageError))

        val manualError = assertFailsWith<CliktError> {
            AcliCommand().parse(listOf("generate"))
        }
        assertEquals(2, automationExitCode(manualError))

        val invalid = AcliCommand().test("create")
        assertTrue(invalid.stdout.isBlank())
        assertTrue(invalid.stderr.isNotBlank())
        assertFalse(invalid.stderr.contains('\u001b'))
        val noGenerator = AcliCommand().test("generate")
        assertEquals(2, noGenerator.statusCode)
        assertTrue(noGenerator.stdout.isBlank())
        assertContains(noGenerator.stderr, "Specify a generator")
    }

    private fun runJson(commandLine: String): JsonRun {
        val result = AcliCommand().test(commandLine)
        return JsonRun(result.statusCode, result.stdout, result.stderr, parseBody(result.stdout))
    }

    private fun parseBody(stdout: String): Map<String, Any?>? {
        val text = stdout.trim()
        if (text.isEmpty()) {
            return null
        }
        @Suppress("UNCHECKED_CAST")
        return MiniJson.parse(text) as? Map<String, Any?>
    }

    private fun assertMachineReadable(run: JsonRun, label: String) {
        assertFalse(run.stdout.contains('\u001b'), "$label: ANSI escape in stdout")
        assertEquals(1, run.stdout.trimEnd().lines().size, "$label: JSON output must be one line")
        assertNotNull(run.body, "$label: stdout is not a JSON object: ${run.stdout}")
    }

    private fun newProject(parent: Path): Path {
        val target = parent.resolve("demo")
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
        return target
    }

    private fun expectedTarget(target: Path): String =
        target.toAbsolutePath().normalize().toString().replace('\\', '/')

    private fun Path.toCliPath(): String = toString().replace('\\', '/')

    private fun withTempDir(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("acli-automation-contract-test-")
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

    private data class JsonRun(
        val statusCode: Int,
        val stdout: String,
        val stderr: String,
        val body: Map<String, Any?>?,
    )

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.obj(key: String): Map<String, Any?> = this[key] as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.array(key: String): List<Any?> = this[key] as List<Any?>

    private fun Map<String, Any?>.string(key: String): String = this[key] as String

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObject(): Map<String, Any?> = this as Map<String, Any?>

    /** Tiny JSON parser for test assertions; validates that CLI output is real JSON. */
    private object MiniJson {
        fun parse(text: String): Any? {
            val parser = Parser(text)
            val value = parser.parseValue()
            parser.skipWhitespace()
            require(parser.atEnd()) { "Trailing content at ${parser.index}" }
            return value
        }

        private class Parser(val text: String) {
            var index: Int = 0

            fun atEnd(): Boolean = index >= text.length

            fun skipWhitespace() {
                while (index < text.length && text[index].isWhitespace()) {
                    index++
                }
            }

            fun parseValue(): Any? {
                skipWhitespace()
                require(index < text.length) { "Unexpected end of JSON" }
                return when (val char = text[index]) {
                    '{' -> parseObject()
                    '[' -> parseArray()
                    '"' -> parseString()
                    't' -> {
                        expect("true")
                        true
                    }
                    'f' -> {
                        expect("false")
                        false
                    }
                    'n' -> {
                        expect("null")
                        null
                    }
                    else -> if (char == '-' || char.isDigit()) parseNumber() else error("Unexpected '$char' at $index")
                }
            }

            private fun parseObject(): Map<String, Any?> {
                expect("{")
                skipWhitespace()
                val result = linkedMapOf<String, Any?>()
                if (peek() == '}') {
                    index++
                    return result
                }
                while (true) {
                    skipWhitespace()
                    val key = parseString()
                    skipWhitespace()
                    expect(":")
                    result[key] = parseValue()
                    skipWhitespace()
                    when (peek()) {
                        ',' -> index++
                        '}' -> {
                            index++
                            return result
                        }
                        else -> error("Expected ',' or '}' at $index")
                    }
                }
            }

            private fun parseArray(): List<Any?> {
                expect("[")
                skipWhitespace()
                val result = mutableListOf<Any?>()
                if (peek() == ']') {
                    index++
                    return result
                }
                while (true) {
                    result.add(parseValue())
                    skipWhitespace()
                    when (peek()) {
                        ',' -> index++
                        ']' -> {
                            index++
                            return result
                        }
                        else -> error("Expected ',' or ']' at $index")
                    }
                }
            }

            private fun parseString(): String {
                expect("\"")
                val result = StringBuilder()
                while (index < text.length) {
                    val char = text[index++]
                    when (char) {
                        '"' -> return result.toString()
                        '\\' -> {
                            require(index < text.length) { "Unterminated escape" }
                            when (val escaped = text[index++]) {
                                '"' -> result.append('"')
                                '\\' -> result.append('\\')
                                '/' -> result.append('/')
                                'b' -> result.append('\b')
                                'f' -> result.append('\u000C')
                                'n' -> result.append('\n')
                                'r' -> result.append('\r')
                                't' -> result.append('\t')
                                'u' -> {
                                    require(index + 4 <= text.length) { "Bad unicode escape" }
                                    result.append(text.substring(index, index + 4).toInt(16).toChar())
                                    index += 4
                                }
                                else -> error("Bad escape \\$escaped")
                            }
                        }
                        else -> result.append(char)
                    }
                }
                error("Unterminated string")
            }

            private fun parseNumber(): Int {
                val start = index
                if (text[index] == '-') {
                    index++
                }
                while (index < text.length && text[index].isDigit()) {
                    index++
                }
                return text.substring(start, index).toInt()
            }

            private fun peek(): Char {
                require(index < text.length) { "Unexpected end of JSON" }
                return text[index]
            }

            private fun expect(token: String) {
                require(text.startsWith(token, index)) { "Expected '$token' at $index" }
                index += token.length
            }
        }
    }

    private companion object {
        val V1_CONFIG = """
            # ACLI project configuration.
            version: 1

            project:
              name: "Demo App"
              package: "com.example.demo"
              applicationId: "com.example.demo"
              language: kotlin
              ui: compose

            templates:
              set: default

            generation:
              tests: true
        """.trimIndent() + "\n"
    }
}
