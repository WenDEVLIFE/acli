package wendev.acli.gradle

import org.gradle.api.Action
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import javax.inject.Inject

/** Structure selections accepted by the ACLI Gradle plugin (catalogue v3 ids). */
abstract class AcliStructureExtension @Inject constructor(objects: ObjectFactory) {
    val database: Property<String> = objects.property(String::class.java)
    val networking: Property<String> = objects.property(String::class.java)
    val di: Property<String> = objects.property(String::class.java)
    val stateManagement: Property<String> = objects.property(String::class.java)
    val backend: Property<String> = objects.property(String::class.java)
}

/** Root `acli { }` extension registered by the ACLI Gradle plugin. */
abstract class AcliExtension @Inject constructor(objects: ObjectFactory) {
    val structure: AcliStructureExtension = objects.newInstance(AcliStructureExtension::class.java)
    val dryRun: Property<Boolean> = objects.property(Boolean::class.java).convention(false)

    /** Kotlin/Groovy DSL configuration block for structure selections. */
    fun structure(action: Action<in AcliStructureExtension>) {
        action.execute(structure)
    }
}
