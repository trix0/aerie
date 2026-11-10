package app.aerie.projects.application

import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.ProjectId

/** Where Aerie's own MCP server listens and the bearer token it wants. */
data class AerieServer(val url: String, val token: String) {
    companion object {
        /** Header naming the terminal a call comes from; agents expand it from their environment. */
        const val CALLER_HEADER = "X-Aerie-Terminal"
        const val CALLER_VALUE = "\${AERIE_TERMINAL_ID}"
    }
}

/** Port: the generated MCP config file of each project, which agents' command lines name (`--mcp-config <file>`). */
interface McpConfigFiles {
    /** The path of [project]'s file; stable, so saved command lines keep working. */
    fun pathOf(project: ProjectId): String

    /** The path of the file [project]'s master terminal gets: Aerie's own server always, plus the project's. */
    fun masterPathOf(project: ProjectId): String

    /** Writes both files of [project]: its servers, plus Aerie's own ([aerie]) when the project shares it (always for the master). */
    fun write(project: Project, aerie: AerieServer?)

    fun delete(project: ProjectId)
}
