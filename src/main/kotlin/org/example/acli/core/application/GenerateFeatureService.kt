package org.example.acli.core.application

import org.example.acli.core.common.BuildValidator
import org.example.acli.core.common.GenerationPlanApplier
import org.example.acli.core.configuration.AcliConfigLoader
import org.example.acli.core.configuration.ConfigLoadResult
import org.example.acli.core.domain.AcliConfiguration
import org.example.acli.core.domain.BuildValidationResult
import org.example.acli.core.domain.BuildValidationStatus
import org.example.acli.core.domain.Fact
import org.example.acli.core.domain.GenerationChangePlan
import org.example.acli.core.domain.GenerationConflictException
import org.example.acli.core.domain.InvalidGenerationInputException
import org.example.acli.core.domain.ModuleSnapshot
import org.example.acli.core.domain.ProjectLanguage
import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.core.domain.UiToolkit
import org.example.acli.engines.generator.GenerationOperation
import org.example.acli.engines.generator.GenerationPlanBuilder
import org.example.acli.engines.generator.Integration
import org.example.acli.engines.generator.IntegrationPlanner
import org.example.acli.engines.project.ProjectInspector
import java.io.IOException
import java.nio.file.Path

data class GenerateResult(
    val plan: GenerationChangePlan,
    val dryRun: Boolean,
    val applied: Boolean,
    val rolledBack: Boolean,
    val buildValidation: BuildValidationResult? = null,
)

/**
 * Generates core Android feature and integration templates into an existing project using the
 * ACLI-030 change-plan and safe-apply boundary.
 */
class GenerateFeatureService(
    private val inspector: ProjectInspector,
    private val planBuilder: GenerationPlanBuilder,
    private val applier: GenerationPlanApplier,
    private val buildValidator: BuildValidator,
    private val configLoader: AcliConfigLoader = AcliConfigLoader(),
    private val integrationPlanner: IntegrationPlanner = IntegrationPlanner(),
) {

    fun generateScreen(
        target: Path,
        rawName: String,
        packageOverride: String?,
        dryRun: Boolean,
        validate: Boolean,
    ): GenerateResult {
        val name = normalizeScreenName(rawName)
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        requireAndroidProject(snapshot)

        val configuration = loadConfiguration(root)
        val module = primaryModule(snapshot)
            ?: throw GenerationConflictException("No module was detected in the target project.")
        val language = resolveLanguage(snapshot, configuration)
        val ui = resolveUi(snapshot, configuration)
        if (language == ProjectLanguage.JAVA && ui == UiToolkit.COMPOSE) {
            throw InvalidGenerationInputException(
                "Java with Jetpack Compose is not supported. Choose a Kotlin Compose project or an XML Views project.",
            )
        }
        val packageName = resolvePackage(module, configuration, packageOverride)
        val namespace = (module.namespace as? Fact.Detected)?.value
            ?: configuration?.project?.namespace
            ?: packageName
        val modulePrefix = modulePrefix(module)

        val operations = when (ui) {
            UiToolkit.COMPOSE -> listOf(
                GenerationOperation.CreateFile(
                    relativePath = "$modulePrefix/src/main/kotlin/${packageName.replace('.', '/')}/ui/${name}Screen.kt",
                    content = composeScreen(packageName, name),
                    description = "Add ${name}Screen composable",
                ),
            )
            UiToolkit.XML -> {
                val snake = toSnakeCase(name)
                val manifestPath = "$modulePrefix/src/main/AndroidManifest.xml"
                val sourceDir = if (language == ProjectLanguage.KOTLIN) "kotlin" else "java"
                val extension = if (language == ProjectLanguage.KOTLIN) "kt" else "java"
                listOf(
                    GenerationOperation.CreateFile(
                        relativePath = "$modulePrefix/src/main/res/layout/$snake.xml",
                        content = xmlLayout(name),
                        description = "Add $snake layout",
                    ),
                    GenerationOperation.CreateFile(
                        relativePath = "$modulePrefix/src/main/$sourceDir/${packageName.replace('.', '/')}/ui/${name}Activity.$extension",
                        content = if (language == ProjectLanguage.KOTLIN) {
                            kotlinXmlActivity(packageName, namespace, name, snake)
                        } else {
                            javaXmlActivity(packageName, namespace, name, snake)
                        },
                        description = "Add ${name}Activity",
                    ),
                    GenerationOperation.InsertBefore(
                        relativePath = manifestPath,
                        anchor = "</application>",
                        text = manifestActivityEntry(packageName, name),
                        description = "Register ${name}Activity in AndroidManifest.xml",
                    ),
                )
            }
        }

        val plan = planBuilder.build(root, operations)
        return executePlan(root, plan, dryRun, validate)
    }

    fun generateIntegration(
        target: Path,
        rawIntegration: String,
        packageOverride: String?,
        dryRun: Boolean,
        validate: Boolean,
    ): GenerateResult {
        val integration = Integration.parse(rawIntegration)
        val root = target.toAbsolutePath().normalize()
        val snapshot = inspector.inspect(root)
        requireAndroidProject(snapshot)

        val configuration = loadConfiguration(root)
        val module = primaryModule(snapshot)
            ?: throw GenerationConflictException("No module was detected in the target project.")
        val language = resolveLanguage(snapshot, configuration)
        if (language != ProjectLanguage.KOTLIN) {
            throw InvalidGenerationInputException(
                "Integration '${integration.id}' requires a Kotlin project; Java projects are not supported.",
            )
        }
        val ui = resolveUiOrNull(snapshot, configuration)
        val packageName = resolvePackage(module, configuration, packageOverride)
        val operations = integrationPlanner.plan(
            root = root,
            modulePrefix = modulePrefix(module),
            packageName = packageName,
            ui = ui,
            integration = integration,
        )
        val plan = planBuilder.build(root, operations)
        return executePlan(root, plan, dryRun, validate)
    }

    private fun executePlan(
        root: Path,
        plan: GenerationChangePlan,
        dryRun: Boolean,
        validate: Boolean,
    ): GenerateResult {
        if (dryRun) {
            return GenerateResult(plan = plan, dryRun = true, applied = false, rolledBack = false)
        }
        try {
            applier.apply(root, plan)
        } catch (error: IOException) {
            throw GenerationConflictException("Could not write generated changes: ${error.message}")
        }
        if (!validate) {
            return GenerateResult(plan = plan, dryRun = false, applied = true, rolledBack = false)
        }
        val validation = buildValidator.validate(root)
        if (validation.status == BuildValidationStatus.FAILED) {
            try {
                applier.restore(root, plan)
            } catch (error: Exception) {
                throw GenerationConflictException(
                    "Build validation failed and generated changes could not be rolled back: ${error.message}",
                )
            }
            return GenerateResult(
                plan = plan,
                dryRun = false,
                applied = false,
                rolledBack = true,
                buildValidation = validation,
            )
        }
        return GenerateResult(
            plan = plan,
            dryRun = false,
            applied = true,
            rolledBack = false,
            buildValidation = validation,
        )
    }

    private fun requireAndroidProject(snapshot: ProjectSnapshot) {
        val android = snapshot.androidProject
        if (android !is Fact.Detected || !android.value) {
            val reason = when (android) {
                is Fact.Detected -> "no Android Gradle Plugin declaration was found"
                is Fact.Unknown -> android.reason
                is Fact.Inferred -> "Android project detection is inferred only"
            }
            throw UnsupportedProjectException("Target is not a recognized native Android project: $reason")
        }
    }

    private fun loadConfiguration(root: Path): AcliConfiguration? =
        when (val loaded = configLoader.loadFile(root.resolve("acli.yaml"))) {
            is ConfigLoadResult.Missing -> null
            is ConfigLoadResult.Invalid -> throw GenerationConflictException(
                "acli.yaml is invalid; run `acli validate` and fix it before generating.",
            )
            is ConfigLoadResult.Valid -> loaded.configuration
        }

    private fun primaryModule(snapshot: ProjectSnapshot): ModuleSnapshot? =
        snapshot.modules.firstOrNull { it.applicationId is Fact.Detected }
            ?: snapshot.modules.firstOrNull { it.namespace is Fact.Detected }
            ?: snapshot.modules.firstOrNull()

    private fun resolveLanguage(snapshot: ProjectSnapshot, configuration: AcliConfiguration?): ProjectLanguage {
        if (snapshot.modules.any { it.languages.kotlin is Fact.Detected && it.languages.kotlin.value }) {
            return ProjectLanguage.KOTLIN
        }
        if (snapshot.modules.any { it.languages.java is Fact.Detected && it.languages.java.value }) {
            return ProjectLanguage.JAVA
        }
        return configuration?.project?.language
            ?: throw GenerationConflictException("Could not determine project language from sources; pass a supported project.")
    }

    private fun resolveUi(snapshot: ProjectSnapshot, configuration: AcliConfiguration?): UiToolkit =
        resolveUiOrNull(snapshot, configuration)
            ?: throw GenerationConflictException("Could not determine UI toolkit from Compose or XML layout signals.")

    private fun resolveUiOrNull(snapshot: ProjectSnapshot, configuration: AcliConfiguration?): UiToolkit? {
        if (snapshot.modules.any { it.ui.compose is Fact.Detected && it.ui.compose.value }) {
            return UiToolkit.COMPOSE
        }
        val xmlLayouts = snapshot.modules.sumOf { module ->
            ((module.ui.xmlLayoutCount as? Fact.Detected)?.value ?: 0)
        }
        if (xmlLayouts > 0) {
            return UiToolkit.XML
        }
        return configuration?.project?.ui
    }

    private fun resolvePackage(
        module: ModuleSnapshot,
        configuration: AcliConfiguration?,
        packageOverride: String?,
    ): String {
        if (packageOverride != null) {
            return ProjectValidation.requireValidPackageName(packageOverride)
        }
        val detected = (module.namespace as? Fact.Detected)?.value
            ?: (module.applicationId as? Fact.Detected)?.value
            ?: configuration?.project?.packageName
        if (detected != null) {
            return ProjectValidation.requireValidPackageName(detected)
        }
        throw GenerationConflictException("Could not determine project package/namespace; pass --package <package>.")
    }

    private fun modulePrefix(module: ModuleSnapshot): String =
        if (module.directory.isEmpty() || module.directory == ".") "" else "${module.directory}/"

    private fun normalizeScreenName(raw: String): String {
        val trimmed = raw.trim()
        if (!SCREEN_NAME_REGEX.matches(trimmed)) {
            throw InvalidGenerationInputException(
                "Invalid screen name '$raw'; use letters and digits starting with a letter (for example Home or HomeScreen).",
            )
        }
        return trimmed.replaceFirstChar { it.uppercaseChar() }
    }

    private fun toSnakeCase(name: String): String =
        name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

    private fun composeScreen(packageName: String, name: String): String =
        """
        package $packageName.ui

        import androidx.compose.foundation.layout.Box
        import androidx.compose.foundation.layout.fillMaxSize
        import androidx.compose.material3.MaterialTheme
        import androidx.compose.material3.Text
        import androidx.compose.runtime.Composable
        import androidx.compose.ui.Alignment
        import androidx.compose.ui.Modifier

        @Composable
        fun ${name}Screen(modifier: Modifier = Modifier) {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$name",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
        """.trimIndent() + "\n"

    private fun xmlLayout(name: String): String =
        """
        <?xml version="1.0" encoding="utf-8"?>
        <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
            android:layout_width="match_parent"
            android:layout_height="match_parent"
            android:gravity="center"
            android:orientation="vertical">

            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:text="$name" />

        </LinearLayout>
        """.trimIndent() + "\n"

    private fun kotlinXmlActivity(packageName: String, namespace: String, name: String, layoutName: String): String =
        """
        package $packageName.ui

        import android.os.Bundle
        import androidx.appcompat.app.AppCompatActivity
        import $namespace.R

        class ${name}Activity : AppCompatActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                setContentView(R.layout.$layoutName)
            }
        }
        """.trimIndent() + "\n"

    private fun javaXmlActivity(packageName: String, namespace: String, name: String, layoutName: String): String =
        """
        package $packageName.ui;

        import android.os.Bundle;
        import androidx.appcompat.app.AppCompatActivity;
        import $namespace.R;

        public class ${name}Activity extends AppCompatActivity {
            @Override
            protected void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
                setContentView(R.layout.$layoutName);
            }
        }
        """.trimIndent() + "\n"

    private fun manifestActivityEntry(packageName: String, name: String): String =
        "    <activity\n" +
            "            android:name=\"$packageName.ui.${name}Activity\"\n" +
            "            android:exported=\"false\" />\n" +
            "    "

    private companion object {
        val SCREEN_NAME_REGEX = Regex("""^[A-Za-z][A-Za-z0-9]*$""")
    }
}
