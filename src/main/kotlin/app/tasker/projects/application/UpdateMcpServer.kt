package app.tasker.projects.application

import app.tasker.projects.domain.McpServer
import app.tasker.shared.kernel.ProjectId

/** Use case: the user changes a project's MCP server [name] (it may get a new name). Running agents keep the old one. */
class UpdateMcpServer(private val store: ProjectStore) {
    /** Null when changed, else why not (shown to the user). */
    operator fun invoke(project: ProjectId, name: String, server: McpServer): String? {
        store.projects.value.mcpServerProblem(project, server, replacing = name)?.let { return it }
        store.change(null) { it.putMcpServer(project, server, replacing = name) }
        return null
    }
}
