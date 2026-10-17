package app.tasker.automation.api

import app.tasker.automation.application.AutomationException
import app.tasker.automation.application.TaskerAutomation
import app.tasker.canvas.domain.Tint
import app.tasker.monitoring.domain.SessionStatus

/** One tool parameter, rendered into the tool's JSON Schema. */
class Param(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = false,
    val enum: List<String>? = null,
    val itemType: String? = null,
)

class Tool(val name: String, val description: String, val params: List<Param>, val run: (Args) -> Any?) {
    fun schema(): Map<String, Any?> = mapOf(
        "name" to name,
        "description" to description,
        "inputSchema" to mapOf(
            "type" to "object",
            "properties" to params.associate { p ->
                p.name to buildMap<String, Any?> {
                    put("type", p.type)
                    put("description", p.description)
                    p.enum?.let { put("enum", it) }
                    p.itemType?.let { put("items", mapOf("type" to it)) }
                    if (p.type == "object") put("additionalProperties", mapOf("type" to "string"))
                }
            },
            "required" to params.filter { it.required }.map { it.name },
        ),
    )
}

/** Typed access to a tool call's arguments. */
class Args(private val raw: Map<*, *>) {
    fun string(name: String): String =
        (raw[name] as? String)?.takeIf { it.isNotBlank() } ?: throw AutomationException("Missing required argument '$name'")
    fun stringOrNull(name: String): String? = raw[name] as? String
    fun bool(name: String): Boolean? = raw[name] as? Boolean
    fun number(name: String): Double? = (raw[name] as? Number)?.toDouble()
    fun strings(name: String): List<String> = (raw[name] as? List<*>)?.map { it.toString() } ?: emptyList()
    fun stringMap(name: String): Map<String, String> =
        (raw[name] as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v.toString() } ?: emptyMap()
}

/** The MCP tools: a thin mapping from tool calls to [TaskerAutomation]. */
class McpTools(private val automation: TaskerAutomation) {

    private val statusNames = SessionStatus.entries.map { it.name }

    val all: List<Tool> = listOf(
        Tool(
            "get_board",
            "List every area (group) on the Tasker board with its terminals, their ids, titles, commands and live status " +
                "(Starting, Working, NeedsInput, Idle, Exited, Error). Call this first to see what exists.",
            emptyList(),
        ) { automation.canvas() },

        Tool(
            "create_area",
            "Create a new area (a titled group, like a board column). Placed to the right of existing areas unless x/y are given.",
            listOf(
                Param("title", "string", "Title of the area, e.g. 'Implementing'", required = true),
                Param("x", "number", "Optional board x position"),
                Param("y", "number", "Optional board y position"),
                Param("auto_arrange", "boolean", "Keep terminals in tidy rows automatically (default true)"),
            ),
        ) { a -> automation.createBoard(a.string("title"), a.number("x")?.toFloat(), a.number("y")?.toFloat(), a.bool("auto_arrange") ?: true) },

        Tool(
            "rename_area", "Rename an area.",
            listOf(Param("area", "string", "Area id or title", required = true), Param("title", "string", "New title", required = true)),
        ) { a -> automation.renameBoard(a.string("area"), a.string("title")) },

        Tool(
            "delete_area", "Delete an area. All terminals in it are closed and their processes stopped.",
            listOf(Param("area", "string", "Area id or title", required = true)),
        ) { a -> automation.deleteBoard(a.string("area")) },

        Tool(
            "arrange_area",
            "Tidy an area's terminals into rows. Without auto_arrange it arranges once; with auto_arrange it turns automatic arranging on or off.",
            listOf(Param("area", "string", "Area id or title", required = true), Param("auto_arrange", "boolean", "Turn automatic arranging on/off")),
        ) { a -> automation.arrangeBoard(a.string("area"), a.bool("auto_arrange")) },

        Tool(
            "add_terminal",
            "Add a terminal to an area and start it. The user's shell starts in working_directory and then runs `command` " +
                "with all its arguments (e.g. `claude \"fix the failing tests\"`, `npm run dev -- --port 3001`). " +
                "env sets environment variables for this terminal only. Returns the new terminal's id.",
            listOf(
                Param("area", "string", "Area id or title to add the terminal to", required = true),
                Param("command", "string", "Command line to run after the shell starts; empty for a plain shell"),
                Param("title", "string", "Title shown above the terminal (default: the command name)"),
                Param("working_directory", "string", "Folder to start in, e.g. C:\\code\\api or ~/repo (default: the area's default, else home)"),
                Param("env", "object", "Extra environment variables, e.g. {\"PORT\": \"3001\"}"),
            ),
        ) { a ->
            automation.addWorkspace(
                a.string("area"), a.stringOrNull("title"), a.stringOrNull("command") ?: "",
                a.stringOrNull("working_directory"), a.stringMap("env"),
            )
        },

        Tool(
            "send_input",
            "Type into a terminal, as if the user typed it. By default presses Enter after the text. " +
                "Use keys for special keys, e.g. [\"down\", \"enter\"] to pick the second option of a menu, or [\"ctrl+c\"] to interrupt.",
            listOf(
                Param("terminal", "string", "Terminal id or title", required = true),
                Param("text", "string", "Text to type (may be empty when only sending keys)"),
                Param("press_enter", "boolean", "Press Enter after the text (default true when text is given)"),
                Param("keys", "array", "Special keys sent after the text: ${TaskerAutomation.KEYS.keys.joinToString()}", itemType = "string"),
            ),
        ) { a ->
            val text = a.stringOrNull("text") ?: ""
            automation.sendInput(a.string("terminal"), text, a.bool("press_enter") ?: text.isNotEmpty(), a.strings("keys"))
        },

        Tool(
            "read_terminal",
            "Read what a terminal currently shows (its visible screen, bottom lines) plus its status.",
            listOf(
                Param("terminal", "string", "Terminal id or title", required = true),
                Param("lines", "integer", "How many bottom lines to return (default 40)"),
            ),
        ) { a -> automation.readTerminal(a.string("terminal"), a.number("lines")?.toInt() ?: 40) },

        Tool(
            "wait_for_terminal",
            "Wait until a terminal reaches one of the given statuses (default NeedsInput, Idle, Exited or Error), and optionally " +
                "until its screen contains some text. Returns the screen. Use after send_input to wait for a command or agent to finish.",
            listOf(
                Param("terminal", "string", "Terminal id or title", required = true),
                Param("until", "array", "Statuses to wait for", itemType = "string"),
                Param("screen_contains", "string", "Also wait until this text is visible on screen"),
                Param("timeout_seconds", "integer", "Give up after this many seconds (default 120, max 600)"),
            ),
        ) { a ->
            val until = a.strings("until").ifEmpty { listOf("NeedsInput", "Idle", "Exited", "Error") }.map { name ->
                SessionStatus.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: throw AutomationException("Unknown status '$name'. Use: ${statusNames.joinToString()}")
            }.toSet()
            automation.waitForTerminal(a.string("terminal"), until, a.stringOrNull("screen_contains"), a.number("timeout_seconds")?.toInt() ?: 120)
        },

        Tool(
            "move_terminal", "Move a terminal to another area (like moving a ticket to the next column). Its process keeps running.",
            listOf(Param("terminal", "string", "Terminal id or title", required = true), Param("to_area", "string", "Target area id or title", required = true)),
        ) { a -> automation.moveWorkspace(a.string("terminal"), a.string("to_area")) },

        Tool(
            "set_color",
            "Colour a board (area) or a workspace (terminal) so it stands out. Use 'none' to remove the colour.",
            listOf(
                Param("target", "string", "Area or terminal, by id or title", required = true),
                Param("color", "string", "Colour name", required = true, enum = Tint.entries.map { it.name.lowercase() } + "none"),
            ),
        ) { a -> automation.setColor(a.string("target"), a.string("color")) },

        Tool(
            "collapse_terminal", "Collapse a terminal to just its title bar (like closing a folder), or expand it again.",
            listOf(Param("terminal", "string", "Terminal id or title", required = true), Param("collapsed", "boolean", "true to collapse, false to expand", required = true)),
        ) { a -> automation.setCollapsed(a.string("terminal"), a.bool("collapsed") ?: true) },

        Tool(
            "rename_terminal", "Change the title shown above a terminal.",
            listOf(Param("terminal", "string", "Terminal id or title", required = true), Param("title", "string", "New title", required = true)),
        ) { a -> automation.renameWorkspace(a.string("terminal"), a.string("title")) },

        Tool(
            "restart_terminal", "Restart a terminal's process with its original command, directory and environment.",
            listOf(Param("terminal", "string", "Terminal id or title", required = true)),
        ) { a -> automation.restartTerminal(a.string("terminal")) },

        Tool(
            "close_terminal", "Close a terminal and stop its process.",
            listOf(Param("terminal", "string", "Terminal id or title", required = true)),
        ) { a -> automation.closeTerminal(a.string("terminal")) },
    )

    private val byName = all.associateBy { it.name }

    fun find(name: String): Tool? = byName[name]
}
