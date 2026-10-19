package app.tasker.projects.application

import app.tasker.projects.domain.Project
import app.tasker.shared.kernel.ProjectId

/** Where Tasker's own MCP server listens and the bearer token it wants. */
data class TaskerServer(val url: String, val token: String)

/** Port: the generated MCP config file of each project, which agents' command lines name (`--mcp-config <file>`). */
interface McpConfigFiles {
    /** The path of [project]'s file; stable, so saved command lines keep working. */
    fun pathOf(project: ProjectId): String

    /** The path of the file [project]'s master terminal gets: Tasker's own server always, plus the project's. */
    fun masterPathOf(project: ProjectId): String

    /** Writes both files of [project]: its servers, plus Tasker's own ([tasker]) when the project shares it (always for the master). */
    fun write(project: Project, tasker: TaskerServer?)

    fun delete(project: ProjectId)
}
