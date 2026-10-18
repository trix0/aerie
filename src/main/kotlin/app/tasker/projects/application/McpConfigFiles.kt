package app.tasker.projects.application

import app.tasker.projects.domain.Project
import app.tasker.shared.kernel.ProjectId

/** Where Tasker's own MCP server listens and the bearer token it wants. */
data class TaskerServer(val url: String, val token: String)

/** Port: the generated MCP config file of each project, which agents' command lines name (`--mcp-config <file>`). */
interface McpConfigFiles {
    /** The path of [project]'s file; stable, so saved command lines keep working. */
    fun pathOf(project: ProjectId): String

    /** Writes [project]'s servers, plus Tasker's own ([tasker]) when the project shares it. */
    fun write(project: Project, tasker: TaskerServer?)

    fun delete(project: ProjectId)
}
