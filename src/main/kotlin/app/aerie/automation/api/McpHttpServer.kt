package app.aerie.automation.api

import app.aerie.automation.application.AutomationException
import app.aerie.automation.infrastructure.ApiSettings
import app.aerie.shared.json.MiniJson
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Model Context Protocol server over Streamable HTTP (JSON responses, no SSE stream), listening on
 * 127.0.0.1 only and requiring the bearer token from [ApiSettings]. Claude Code connects with
 * `claude mcp add --transport http ...` (see [ApiSettings.claudeCodeCommand]).
 */
class McpHttpServer(private val tools: McpTools, private val settings: ApiSettings) {
    private var server: HttpServer? = null

    /** The URL the server is listening on, once started. */
    var url: String? = null
        private set

    fun start(): McpHttpServer {
        val loopback = InetAddress.getLoopbackAddress()
        for (port in settings.preferredPort until settings.preferredPort + 10) {
            try {
                val s = HttpServer.create(InetSocketAddress(loopback, port), 0)
                s.createContext("/mcp") { exchange -> safely(exchange) { handle(exchange) } }
                s.executor = Executors.newCachedThreadPool { r -> Thread(r, "aerie-mcp").apply { isDaemon = true } }
                s.start()
                server = s
                url = "http://127.0.0.1:$port/mcp"
                settings.publish(url!!)
                return this
            } catch (_: BindException) {
                // Port taken (another Aerie?), try the next one.
            }
        }
        System.err.println("Aerie: automation API not started, ports ${settings.preferredPort}..+9 are busy")
        return this
    }

    fun stop() {
        server?.stop(0)
    }

    private fun handle(exchange: HttpExchange) {
        val origin = exchange.requestHeaders.getFirst("Origin")
        if (origin != null && !LOCAL_ORIGIN.matches(origin)) return reply(exchange, 403, null)
        if (exchange.requestHeaders.getFirst("Authorization") != "Bearer ${settings.token}") {
            exchange.responseHeaders.add("WWW-Authenticate", "Bearer")
            return reply(exchange, 401, mapOf("error" to "Missing or wrong token. See api.json in the Aerie data folder."))
        }
        if (exchange.requestMethod != "POST") {
            exchange.responseHeaders.add("Allow", "POST")
            return reply(exchange, 405, null)
        }

        val caller = callerOf(exchange)
        val message = try {
            MiniJson.parse(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
        } catch (e: Exception) {
            return reply(exchange, 400, rpcError(null, -32700, "Parse error: ${e.message}"))
        }

        when (message) {
            is Map<*, *> -> {
                val response = dispatch(message, caller)
                if (response == null) reply(exchange, 202, null) else reply(exchange, 200, response)
            }
            is List<*> -> {
                val responses = message.filterIsInstance<Map<*, *>>().mapNotNull { dispatch(it, caller) }
                if (responses.isEmpty()) reply(exchange, 202, null) else reply(exchange, 200, responses)
            }
            else -> reply(exchange, 400, rpcError(null, -32600, "Invalid request"))
        }
    }

    /**
     * The terminal a call came from: the [CALLER_HEADER] Aerie's workspace MCP config sets to `${AERIE_TERMINAL_ID}`.
     * Left unexpanded (an agent that doesn't expand variables) or missing, there is none.
     */
    private fun callerOf(exchange: HttpExchange): String? =
        exchange.requestHeaders.getFirst(app.aerie.projects.application.AerieServer.CALLER_HEADER)?.trim()?.takeIf { it.isNotEmpty() && '$' !in it && '{' !in it }

    /** Handles one JSON-RPC message. Returns null for notifications (no reply). */
    private fun dispatch(message: Map<*, *>, caller: String? = null): Any? {
        val id = message["id"]
        val method = message["method"] as? String ?: return if (id == null) null else rpcError(id, -32600, "Invalid request")
        val params = message["params"] as? Map<*, *> ?: emptyMap<String, Any?>()
        if (id == null) return null // notifications/initialized etc.

        return when (method) {
            "initialize" -> {
                val requested = params["protocolVersion"] as? String
                rpcResult(
                    id,
                    mapOf(
                        "protocolVersion" to if (requested in SUPPORTED_VERSIONS) requested else SUPPORTED_VERSIONS.last(),
                        "capabilities" to mapOf("tools" to mapOf("listChanged" to false)),
                        "serverInfo" to mapOf("name" to "aerie", "version" to "1.0.11"),
                        "instructions" to INSTRUCTIONS,
                    ),
                )
            }
            "ping" -> rpcResult(id, emptyMap<String, Any?>())
            "tools/list" -> rpcResult(id, mapOf("tools" to tools.all.map { it.schema() }))
            "tools/call" -> {
                val name = params["name"] as? String
                val tool = name?.let(tools::find) ?: return rpcError(id, -32602, "Unknown tool: $name")
                val result = try {
                    toolResult(MiniJson.write(tool.run(Args(params["arguments"] as? Map<*, *> ?: emptyMap<String, Any?>(), caller))), isError = false)
                } catch (e: AutomationException) {
                    toolResult(e.message ?: "Failed", isError = true)
                } catch (e: Throwable) {
                    // Errors too (e.g. NoClassDefFoundError after the jar was rebuilt under a running app): the caller
                    // must get an answer, not wait forever.
                    toolResult("${e::class.simpleName}: ${e.message}", isError = true)
                }
                rpcResult(id, result)
            }
            else -> rpcError(id, -32601, "Method not found: $method")
        }
    }

    private fun toolResult(text: String, isError: Boolean) =
        mapOf("content" to listOf(mapOf("type" to "text", "text" to text)), "isError" to isError)

    private fun rpcResult(id: Any?, result: Any?) = mapOf("jsonrpc" to "2.0", "id" to id, "result" to result)

    private fun rpcError(id: Any?, code: Int, message: String) =
        mapOf("jsonrpc" to "2.0", "id" to id, "error" to mapOf("code" to code, "message" to message))

    private fun reply(exchange: HttpExchange, status: Int, body: Any?) {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1)
        } else {
            val bytes = MiniJson.write(body).toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        exchange.close()
    }

    private inline fun safely(exchange: HttpExchange, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            try { reply(exchange, 500, mapOf("error" to (e.message ?: "internal error"))) } catch (_: Exception) { exchange.close() }
        }
    }

    private companion object {
        val SUPPORTED_VERSIONS = listOf("2024-11-05", "2025-03-26", "2025-06-18")
        val LOCAL_ORIGIN = Regex("""^https?://(localhost|127\.0\.0\.1|\[::1])(:\d+)?$""")
        const val INSTRUCTIONS =
            "Aerie shows projects (one git repository each). Each project has a canvas of boards (user-named groups, like " +
                "columns) holding workspaces: one task each, with its own git branch and worktree and one live terminal. " +
                "Call list_projects and get_canvas first; tools act on the active project unless you pass project. " +
                "Refer to projects, boards and workspaces by id or name. To run work: create_workspace with a title and a command " +
                "(arguments included), then wait_for_terminal and read_terminal; answer prompts with send_input. A workspace " +
                "with status NeedsInput is waiting for an answer. Before close_workspace, have its agent commit and push or " +
                "open a pull request: closing deletes the branch (except for workspaces with owner external, made outside Aerie: " +
                "closing only removes them from the canvas). list_leftovers and remove_leftover clean up old aerie/ branches and " +
                "worktree folders no workspace uses. If AERIE_TERMINAL_ID is set you run in an Aerie workspace yourself: " +
                "when you work through a plan, task list or workflow, call report_progress at the start and after each step."
    }
}
