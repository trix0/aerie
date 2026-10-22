package app.aerie.projects.application

import app.aerie.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Keeps every project's MCP config file in step with its servers: rewritten whenever the project list changes
 * (agents started or restarted afterwards get the change) and on launch, since Aerie's own URL may change.
 */
class McpConfigSync(
    private val projects: ProjectStore,
    private val files: McpConfigFiles,
    private val aerie: () -> AerieServer?,
) {
    private var written = emptySet<ProjectId>()

    @Synchronized
    fun writeAll() {
        val list = projects.projects.value
        list.projects.forEach { project ->
            try {
                files.write(project, aerie())
            } catch (e: Exception) {
                System.err.println("Aerie: could not write the MCP config of ${project.name}: ${e.message}")
            }
        }
        (written - list.projects.map { it.id }.toSet()).forEach { runCatching { files.delete(it) } }
        written = list.projects.map { it.id }.toSet()
    }

    fun attach(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) { projects.projects.collect { writeAll() } }
    }
}
