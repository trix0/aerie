package app.tasker.projects.application

import app.tasker.projects.domain.McpServer
import app.tasker.shared.kernel.ProjectId

/** Use case: the user adds an MCP server to a project; agents started there afterwards get it. */
class AddMcpServer(private val store: ProjectStore) {
    /** Null when added, else why not (shown to the user). */
    operator fun invoke(project: ProjectId, server: McpServer): String? {
        store.projects.value.mcpServerProblem(project, server)?.let { return it }
        store.change(null) { it.putMcpServer(project, server) }
        return null
    }
}
