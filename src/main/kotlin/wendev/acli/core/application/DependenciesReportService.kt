package wendev.acli.core.application

import wendev.acli.core.domain.DependencyReport
import wendev.acli.engines.dependency.DependencyReportBuilder
import wendev.acli.engines.project.ProjectInspector
import java.nio.file.Path

/** Orchestrates the read-only dependency report use case. */
class DependenciesReportService(
    private val inspector: ProjectInspector,
    private val reportBuilder: DependencyReportBuilder = DependencyReportBuilder(),
) {

    fun report(target: Path): DependencyReport = reportBuilder.build(inspector.inspect(target))
}
