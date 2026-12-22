package org.example.acli.core.application

import org.example.acli.core.domain.ProjectSnapshot
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Path

/** Orchestrates the read-only project inspection use case. */
class InspectProjectService(private val inspector: ProjectInspector) {

    /** Inspects the project at [path] without modifying it or executing target code. */
    fun inspect(path: Path): ProjectSnapshot = inspector.inspect(path)
}
