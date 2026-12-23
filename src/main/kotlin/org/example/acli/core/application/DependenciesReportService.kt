package org.example.acli.core.application

import org.example.acli.core.domain.DependencyReport
import org.example.acli.engines.dependency.DependencyReportBuilder
import org.example.acli.engines.project.ProjectInspector
import java.nio.file.Path

/** Orchestrates the read-only dependency report use case. */
class DependenciesReportService(
    private val inspector: ProjectInspector,
    private val reportBuilder: DependencyReportBuilder = DependencyReportBuilder(),
) {

    fun report(target: Path): DependencyReport = reportBuilder.build(inspector.inspect(target))
}
