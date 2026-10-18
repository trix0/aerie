package app.tasker.projects.application

import app.tasker.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Keeps every project's MCP config file in step with its servers: rewritten whenever the project list changes
 * (agents started or restarted afterwards get the change) and on launch, since Tasker's own URL may change.
 */
class McpConfigSync(
    private val projects: ProjectStore,
    private val files: McpConfigFiles,
    private val tasker: () -> TaskerServer?,
) {
    private var written = emptySet<ProjectId>()

    @Synchronized
    fun writeAll() {
        val list = projects.projects.value
        list.projects.forEach { project ->
            try {
                files.write(project, tasker())
            } catch (e: Exception) {
                System.err.println("Tasker: could not write the MCP config of ${project.name}: ${e.message}")
            }
        }
        (written - list.projects.map { it.id }.toSet()).forEach { runCatching { files.delete(it) } }
        written = list.projects.map { it.id }.toSet()
    }

    fun attach(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) { projects.projects.collect { writeAll() } }
    }
}
