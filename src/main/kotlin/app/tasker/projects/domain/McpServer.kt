package app.tasker.projects.domain

/**
 * An MCP server every agent started in a project's workspaces gets (if its preset takes MCP servers). [name] is the
 * key agents see, unique within the project.
 */
sealed interface McpServer {
    val name: String

    /** A program the agent starts and talks to over stdin/stdout. */
    data class Stdio(
        override val name: String,
        val command: String,
        val args: List<String> = emptyList(),
        val environment: Map<String, String> = emptyMap(),
    ) : McpServer

    /** A server already running somewhere, reached over HTTP. */
    data class Http(
        override val name: String,
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    ) : McpServer

    companion object {
        private val NAME = Regex("[A-Za-z0-9_-]{1,64}")

        /** Why [server] cannot be used, or null if it can. */
        fun problemWith(server: McpServer): String? = when {
            !NAME.matches(server.name) -> "A server name uses only letters, digits, - and _ (at most 64)."
            server is Stdio && server.command.isBlank() -> "A server started by command needs the command."
            server is Http && !(server.url.startsWith("http://") || server.url.startsWith("https://")) ->
                "The URL must start with http:// or https://."
            else -> null
        }

        /** [server] with outer spaces trimmed and empty args, variables and headers dropped. */
        fun cleaned(server: McpServer): McpServer = when (server) {
            is Stdio -> server.copy(
                name = server.name.trim(),
                command = server.command.trim(),
                args = server.args.map { it.trim() }.filter { it.isNotEmpty() },
                environment = server.environment.mapKeys { it.key.trim() }.filterKeys { it.isNotEmpty() },
            )
            is Http -> server.copy(
                name = server.name.trim(),
                url = server.url.trim(),
                headers = server.headers.mapKeys { it.key.trim() }.filterKeys { it.isNotEmpty() },
            )
        }
    }
}
