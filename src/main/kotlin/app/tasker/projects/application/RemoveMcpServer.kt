package app.tasker.projects.application

import app.tasker.shared.kernel.ProjectId

/** Use case: the user removes an MCP server from a project. Agents already running keep it until restarted. */
class RemoveMcpServer(private val store: ProjectStore) {
    /** False if the project has no server with that name. */
    operator fun invoke(project: ProjectId, name: String): Boolean {
        if (store.projects.value.find(project)?.mcpServer(name) == null) return false
        store.change(null) { it.removeMcpServer(project, name) }
        return true
    }
}
