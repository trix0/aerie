package app.aerie.automation.api

import app.aerie.automation.application.AutomationException
import app.aerie.automation.application.AerieAutomation
import app.aerie.automation.application.SyncAutomation
import app.aerie.sync.domain.SyncPart
import app.aerie.canvas.domain.Tint
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.tasks.domain.Assignee
import app.aerie.tasks.domain.TaskEdit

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
class Args(
    private val raw: Map<*, *>,
    /** The terminal the call came from, if its MCP config says (Aerie's config for workspaces does); else null. */
    val caller: String? = null,
) {
    fun string(name: String): String =
        (raw[name] as? String)?.takeIf { it.isNotBlank() } ?: throw AutomationException("Missing required argument '$name'")
    fun stringOrNull(name: String): String? = raw[name] as? String
    fun bool(name: String): Boolean? = raw[name] as? Boolean
    fun number(name: String): Double? = (raw[name] as? Number)?.toDouble()
    fun strings(name: String): List<String> = stringsOrNull(name) ?: emptyList()
    fun stringsOrNull(name: String): List<String>? = (raw[name] as? List<*>)?.map { it.toString() }
    fun objects(name: String): List<Map<*, *>> = (raw[name] as? List<*>).orEmpty().map { it as? Map<*, *> ?: throw AutomationException("Each of '$name' is an object.") }
    fun stringMap(name: String): Map<String, String> =
        stringMapOrNull(name) ?: emptyMap()
    fun stringMapOrNull(name: String): Map<String, String>? =
        (raw[name] as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v.toString() }

    /** The optional `project` argument shared by most tools; null means the active project. */
    val project: String? get() = stringOrNull(PROJECT)

    companion object {
        const val PROJECT = "project"
    }
}

/** The MCP tools: a thin mapping from tool calls to [AerieAutomation]. */
class McpTools(
    private val automation: AerieAutomation,
    private val sync: SyncAutomation,
    private val summaries: app.aerie.automation.application.SummaryAutomation,
    private val sharing: app.aerie.automation.application.SharingAutomation? = null,
    private val tasks: app.aerie.automation.application.TaskAutomation? = null,
) {

    private val statusNames = SessionStatus.entries.map { it.name }

    private val project = Param(Args.PROJECT, "string", "Project id or name (default: the active project, the one on screen)")
    private fun workspace(what: String = "Workspace") = Param("workspace", "string", "$what id or title", required = true)
    private val terminal = Param("workspace", "string", "Workspace id or title, or 'master' for the project's master terminal", required = true)
    private val note = Param("note", "string", "Note id, or part of its first line", required = true)
    private val item = Param("item", "string", "Checklist item id, or part of its text", required = true)

    val all: List<Tool> = listOf(
        // ------------------------------------------------------------- projects

        Tool(
            "list_projects",
            "List the projects (one git repository each) with their ids, repository paths, base branches, how many " +
                "workspaces they have and a status summary (e.g. '2 need input'). One project is active (on screen); " +
                "the others keep running in the background.",
            emptyList(),
        ) { automation.listProjects() },

        Tool(
            "add_project",
            "Add a git repository as a project and make it the active one. If the repository is already a project, that project is opened.",
            listOf(Param("folder", "string", "Any folder inside the repository, e.g. C:\\code\\api or ~/repo", required = true)),
        ) { a -> automation.addProject(a.string("folder")) },

        Tool(
            "open_project",
            "Bring a project on screen (make it the active one) in the window the user last worked in. The other projects' " +
                "terminals keep running.",
            listOf(Param(Args.PROJECT, "string", "Project id or name", required = true)),
        ) { a -> automation.openProject(a.string(Args.PROJECT)) },

        Tool(
            "get_sync",
            "Sync status: the git repository Aerie pushes an encrypted snapshot of its state to (Ctrl+S / ⌘S), whether this " +
                "computer is connected (the user enters the password in Settings › Sync), which parts are synced and when it last pushed.",
            emptyList(),
        ) { sync.status() },

        Tool(
            "set_sync",
            "Choose the sync repository, its branch and/or which parts are synced; values not given stay as they are. A new " +
                "repository needs the user to connect again with a password in Settings › Sync (and resets the branch).",
            listOf(
                Param("repository", "string", "Git URL of the user's own (private) repository, e.g. git@github.com:me/aerie-state.git; empty to clear"),
                Param("branch", "string", "Branch to push to and restore from (created on the first push if missing); empty for the repository's default branch"),
                Param("parts", "object", "Part name to \"true\"/\"false\": ${SyncPart.entries.joinToString { it.name.lowercase() }}"),
            ),
        ) { a ->
            a.stringOrNull("repository")?.let { sync.setRepository(it) }
            a.stringOrNull("branch")?.let { sync.setBranch(it) }
            a.stringMapOrNull("parts")?.let { parts -> sync.setParts(parts.mapValues { it.value.toBoolean() }) }
            sync.status()
        },

        Tool(
            "check_sync_repository",
            "Reach a sync repository (default: the chosen one) and download its snapshot: whether git can reach it, its " +
                "branches, and the snapshot on the branch (which computer pushed it, how long ago, its size). Needs no password; " +
                "restoring it does, and the user types that in Settings › Sync.",
            listOf(
                Param("repository", "string", "Git URL to check; default: the sync repository"),
                Param("branch", "string", "Branch to look at; default: the chosen one, or the repository's default branch"),
            ),
        ) { a -> sync.check(a.stringOrNull("repository"), a.stringOrNull("branch")) },

        Tool(
            "check_this_computer",
            "What Aerie did at start to make the synced state work on this computer, and what still needs the user: terminal " +
                "commands made for this computer's shell, missing repositories cloned (and their workspaces made again), projects " +
                "whose repository address is unknown (fix with clone_project), bash scripts on Windows without Git Bash.",
            listOf(Param("again", "boolean", "Run the check again first (default false)")),
        ) { a -> sync.thisComputer(a.bool("again") ?: a.stringOrNull("again")?.toBoolean() ?: false) },

        Tool(
            "clone_project",
            "Clone a project's repository that is not on this computer into the project's folder, from the given address " +
                "(remembered for other computers), then make its missing workspaces again. Takes a while for big repositories.",
            listOf(
                Param(Args.PROJECT, "string", "Project id or name", required = true),
                Param("repository", "string", "Git URL to clone from, e.g. https://github.com/me/app.git", required = true),
            ),
        ) { a -> sync.cloneProject(a.string(Args.PROJECT), a.string("repository")) },

        Tool(
            "list_sync_branches",
            "The branches of the sync repository (asks the repository through git), its default branch and the one Aerie pushes to.",
            emptyList(),
        ) { sync.branches() },

        Tool(
            "push_sync",
            "Save everything and push an encrypted snapshot of the synced parts to the sync repository now (what Ctrl+S / ⌘S does).",
            emptyList(),
        ) { sync.pushNow() },

        // ------------------------------------------------------------- sharing a setup with a colleague

        Tool(
            "export_setup",
            "Save how Aerie is set up here to a setup file (.aerie-setup) to import into another Aerie: app settings, agent presets, and per " +
                "project its MCP servers, links, terminal buttons (with pictures and scripts), workspace scripts (create/launch/remove), " +
                "files copied into worktrees and canvas background. Not canvases, workspaces, terminals or conversations. Values " +
                "that look like secrets are left blank unless leave_out_secrets is false (ask the user first).",
            listOf(
                Param("path", "string", "Where to save the file (full path; .aerie-setup is added if missing)", required = true),
                Param("settings", "boolean", "Include the app settings (default true)"),
                Param("presets", "array", "Preset ids or names to include (default: the user's own and changed built-in ones)", itemType = "string"),
                Param("projects", "array", "Project ids or names to include (default: every project with a repository)", itemType = "string"),
                Param("parts", "array", "Project parts to include (default: all)", itemType = "string"),
                Param("leave_out_secrets", "boolean", "Blank values that look like tokens, passwords or keys (default true)"),
            ),
        ) { a ->
            sharing().exportSetup(
                a.string("path"), a.bool("settings") ?: true, a.stringsOrNull("presets"), a.stringsOrNull("projects"),
                a.stringsOrNull("parts"), a.bool("leave_out_secrets") ?: true,
            )
        },

        Tool(
            "read_setup",
            "Show what a setup file holds (settings, presets, projects and their parts), where each project would go on this computer " +
                "(the user's project with the same repository, or a folder to clone into), and which secrets were left out.",
            listOf(Param("path", "string", "The .aerie-setup file", required = true)),
        ) { a -> sharing().readSetup(a.string("path")) },

        Tool(
            "import_setup",
            "Import a colleague's setup file. Settings replace the user's; presets are added (or replace the same preset); each " +
                "project's parts merge into the user's project with the same repository, or a new project in a folder (a repository " +
                "there is added, a missing folder gets a clone). Buttons and scripts run commands: confirm with the user first. " +
                "Blank secrets stay blank for the user to fill in in the app.",
            listOf(
                Param("path", "string", "The .aerie-setup file", required = true),
                Param("settings", "boolean", "Take the app settings (default true)"),
                Param("presets", "boolean", "Take the presets (default true)"),
                Param("projects", "array", "Names of the setup's projects to take (default: all)", itemType = "string"),
                Param("folders", "object", "Project name in the setup → folder for it on this computer (instead of the suggested place)"),
            ),
        ) { a ->
            sharing().importSetup(a.string("path"), a.bool("settings") ?: true, a.bool("presets") ?: true, a.stringsOrNull("projects"), a.stringMap("folders"))
        },

        Tool(
            "get_settings",
            "Aerie's settings for all projects and windows: theme, terminal colours, terminal font and size, interface size.",
            emptyList(),
        ) { automation.settings() },

        Tool(
            "update_settings",
            "Change how Aerie looks; values not given stay as they are. The change shows at once in every window.",
            listOf(
                Param("theme", "string", "Aerie's theme", enum = listOf("system", "dark", "light")),
                Param("terminal_colors", "string", "Terminal colours: follow the theme, or always dark or light", enum = listOf("follow_theme", "dark", "light")),
                Param("terminal_font", "string", "An installed monospaced font, e.g. Consolas or JetBrains Mono; empty for the default"),
                Param("terminal_font_size", "number", "Text size of open terminals in points (9-28)"),
                Param("interface_size", "string", "Size of everything in Aerie's windows", enum = listOf("small", "normal", "large")),
            ),
        ) { a ->
            automation.updateSettings(
                a.stringOrNull("theme"), a.stringOrNull("terminal_colors"), a.stringOrNull("terminal_font"),
                a.number("terminal_font_size")?.toInt(), a.stringOrNull("interface_size"),
            )
        },

        Tool(
            "open_window",
            "Open another Aerie window (own sidebar, canvas and master panel) showing a project, e.g. to put two projects " +
                "on two monitors. The active project is the one in the window the user last worked in.",
            listOf(project),
        ) { a -> automation.openWindow(a.project) },

        Tool(
            "list_windows",
            "List Aerie's windows: the canvas windows with the project each shows (focused: the one the user last worked " +
                "in), and the workspaces whose terminal is in its own window.",
            emptyList(),
        ) { automation.listWindows() },

        Tool(
            "list_branches",
            "List a project's local git branches and which one new workspaces start from by default.",
            listOf(project),
        ) { a -> automation.listBranches(a.project) },

        // ------------------------------------------------------------- agent presets

        Tool(
            "list_presets",
            "List the agent presets (named ways to start a workspace's terminal, e.g. Claude Code, Codex, Shell), shared by " +
                "all projects: their command line, whether they take the workspace's task as their last argument, and environment.",
            emptyList(),
        ) { _ -> automation.listPresets() },

        Tool(
            "create_preset",
            "Add an agent preset, e.g. name 'Claude Opus', command 'claude --model opus', takes_task true.",
            listOf(
                Param("name", "string", "Name shown in the New workspace dialog", required = true),
                Param("command", "string", "Command line typed into the shell: program and fixed arguments (empty for a plain shell)"),
                Param("takes_task", "boolean", "Append the workspace's task, quoted, as the last argument (default false)"),
                Param("env", "object", "Environment variables for its terminals, e.g. {\"PORT\": \"3001\"}"),
                Param("passes_mcp", "boolean", "Give it the project's MCP servers as `--mcp-config <file>`, like Claude Code (default false)"),
            ),
        ) { a ->
            automation.createPreset(
                a.string("name"), a.stringOrNull("command").orEmpty(), a.bool("takes_task") ?: false, a.stringMap("env"), a.bool("passes_mcp") ?: false,
            )
        },

        Tool(
            "update_preset",
            "Change an agent preset; only the given values change. Running workspaces keep their command.",
            listOf(
                Param("preset", "string", "Preset id or name", required = true),
                Param("name", "string", "New name"),
                Param("command", "string", "New command line (empty for a plain shell)"),
                Param("takes_task", "boolean", "Append the workspace's task as the last argument"),
                Param("env", "object", "Replaces its environment variables"),
                Param("passes_mcp", "boolean", "Give it the project's MCP servers (`--mcp-config <file>`)"),
            ),
        ) { a ->
            automation.updatePreset(
                a.string("preset"), a.stringOrNull("name"), a.stringOrNull("command"), a.bool("takes_task"), a.stringMapOrNull("env"),
                a.bool("passes_mcp"),
            )
        },

        Tool(
            "delete_preset",
            "Delete an agent preset (not Shell). Projects that used it by default start Shell instead.",
            listOf(Param("preset", "string", "Preset id or name", required = true)),
        ) { a -> automation.deletePreset(a.string("preset")) },

        Tool(
            "set_default_preset",
            "Choose the agent preset a project's new workspaces start when create_workspace gets no preset.",
            listOf(Param("preset", "string", "Preset id or name", required = true), project),
        ) { a -> automation.setDefaultPreset(a.string("preset"), a.project) },

        Tool(
            "set_worktree_copies",
            "Set the files git does not track that every new workspace's worktree needs anyway, e.g. .env: paths relative " +
                "to the repository's folder, copied from it when a worktree is made (files already there are kept). * and ? " +
                "work in the last part (config/*.local.json); a folder is copied with its contents. An empty list turns it off.",
            listOf(Param("files", "array", "Paths relative to the repository, e.g. [\".env\", \".env.local\"]", required = true, itemType = "string"), project),
        ) { a -> automation.setWorktreeCopies(a.strings("files"), a.project) },

        Tool(
            "stay_awake_with_lid_closed",
            "Read or change whether the computer keeps running (Aerie and its agents too) when its lid is closed. macOS: " +
                "pmset disablesleep, on battery too; the user types their password in macOS's dialog. Windows: the power " +
                "plan's lid action while plugged in (Do nothing / Sleep). Without awake it only reads the setting.",
            listOf(Param("awake", "boolean", "true: keep running with the lid closed; false: sleep again. Leave out to read it")),
        ) { a -> automation.stayAwakeWithLidClosed(a.bool("awake")) },

        Tool(
            "set_force_delete_command",
            "Set the command run when a workspace of the project is force-deleted (close_workspace with force: true, or " +
                "Force delete in the app), after its terminal stopped and it left the canvas. Runs in the repository (or the " +
                "workspace's folder in a project without one) with bash, or PowerShell if it reads like PowerShell. " +
                "{slug} is the workspace's name, {folder} its folder, {branch} its branch, {repo} the repository folder. " +
                "Empty turns it off.",
            listOf(Param("command", "string", "e.g. './session remove {slug} --force'", required = true), project),
        ) { a -> automation.setForceDeleteCommand(a.string("command"), a.project) },

        Tool(
            "set_link_rules",
            "Replace the text in a project's terminals and notes that becomes clickable links, e.g. Jira keys. Each rule maps a " +
                "pattern to a link: {number} stands for digits, {word} for letters/digits/_/-, or a regular expression " +
                "between slashes; the matched text is appended to the link, or put where {match} is (anywhere, e.g. " +
                "https://jira.example.com/browse/{match}/select). {number}/{word} in the link take just that part of the " +
                "match, {1}, {2}… a regular expression's groups. " +
                "Example: {\"INT-{number}\": \"https://jira.example.com/browse/\"}. An empty object removes all rules.",
            listOf(
                Param("rules", "object", "Pattern to link, in the order tried", required = true),
                project,
            ),
        ) { a -> automation.setLinkRules(a.stringMapOrNull("rules") ?: emptyMap(), a.project) },
        Tool(
            "set_terminal_actions",
            "Replace the buttons on every terminal of a project (shown on the card, the opened terminal and its window). Each " +
                "action: name (e.g. \"Open in Android Studio\"), kind \"type\" (default: writes text into the terminal, then " +
                "Enter unless enter=false), \"run\" (runs text as a command in the workspace's folder with the user's shell, in " +
                "the background) or \"script\" (types the command that runs a script file into the workspace's terminal, so its output shows there; in Claude Code workspaces as a ! shell command unless shell_in_claude=false, which sends it as a message; text being its " +
                "arguments; give script_file, the path of the script: Aerie keeps a copy, synced with the projects). Optional " +
                "icon_file: the path of a PNG/JPEG/GIF/BMP picture for the button (copied in too). To keep an existing button's " +
                "picture or script, pass its icon / script as listed by get_canvas. {folder} in text is the workspace's folder. " +
                "Example: [{\"name\": \"Open in Android Studio\", \"kind\": \"run\", \"text\": \"studio64 {folder}\", " +
                "\"icon_file\": \"C:/icons/studio.png\"}, {\"name\": \"Build\", \"kind\": \"script\", \"script_file\": " +
                "\"C:/tools/build.ps1\", \"text\": \"--release\"}]. An empty list removes all.",
            listOf(
                Param(
                    "actions", "array",
                    "Actions in the order shown: objects with name, kind, text, enter, icon_file or icon, script_file or script, shell_in_claude",
                    required = true, itemType = "object",
                ),
                project,
            ),
        ) { a -> automation.setTerminalActions(a.objects("actions"), a.project) },
        Tool(
            "run_terminal_action",
            "Press one of the project's terminal actions (see set_terminal_actions) on a workspace. A run action waits for its " +
                "command and returns the end of its output.",
            listOf(
                Param("workspace", "string", "Workspace title or id", required = true),
                Param("action", "string", "The action's name", required = true),
                project,
            ),
        ) { a -> automation.runTerminalAction(a.string("workspace"), a.string("action"), a.project) },

        Tool(
            "set_external_workspaces",
            "Say where a project's workspaces made outside Aerie live (e.g. by the repository's own setup script), so " +
                "list_external_workspaces can find them: every folder in `folder` that holds the `marker` file is one workspace, " +
                "and its terminal starts in the checkout `start_in` inside it. Example: folder '.intempus-workspaces', marker " +
                "'.intempus-workspace', start_in 'native-app-agent-context'. With a `create` command the script also makes new " +
                "workspaces: create_workspace runs it in the repository (setup 'preparing' meanwhile), expects " +
                "<folder>/<slug>/<start_in> afterwards and starts the agent through `launch`; close_workspace can run `remove`. " +
                "Commands are run by the user's shell and may use {slug}, {repo} (the repository folder) and, in launch, {command}. " +
                "Replaces all six settings; omit folder (or pass '') to clear them.",
            listOf(
                Param("folder", "string", "Folder holding the workspace folders: relative to the project's repository (.. allowed), or a full path"),
                Param("marker", "string", "File name every workspace folder holds (default: none, every folder counts)"),
                Param("start_in", "string", "Path inside each workspace folder of the git checkout to start in (default: the workspace folder itself)"),
                Param("create", "string", "Makes workspace {slug} without starting an agent, e.g. './session new {slug} --no-launch' (default: none)"),
                Param("launch", "string", "Runs the agent inside workspace {slug}, e.g. '{repo}/session launch {slug} -- {command}' (default: the agent runs directly)"),
                Param("remove", "string", "Deletes workspace {slug}, e.g. './session remove {slug}' (default: none)"),
                project,
            ),
        ) { a ->
            automation.setExternalWorkspaces(
                a.stringOrNull("folder"), a.stringOrNull("marker"), a.stringOrNull("start_in"),
                a.stringOrNull("create"), a.stringOrNull("launch"), a.stringOrNull("remove"), a.project,
            )
        },

        Tool(
            "list_external_workspaces",
            "List the workspaces made outside Aerie in a project's workspaces folder (see set_external_workspaces): name, " +
                "the checkout the terminal starts in, its branch, and whether it can be imported (or which workspace already uses it).",
            listOf(project),
        ) { a -> automation.listExternalWorkspaces(a.project) },

        Tool(
            "import_external_workspaces",
            "Add workspaces made outside Aerie (see list_external_workspaces) to a board, titled by their folder name. They " +
                "get owner external: closing them only removes them from the canvas and never deletes their folders or branches.",
            listOf(
                Param("board", "string", "Board id or title to add them to", required = true),
                Param("names", "array", "Names to import (default: every one that can be)", itemType = "string"),
                Param("preset", "string", "Agent preset they run (default: the project's default preset)"),
                project,
            ),
        ) { a -> automation.importExternalWorkspaces(a.string("board"), a.stringsOrNull("names"), a.stringOrNull("preset"), a.project) },

        // ------------------------------------------------------------- project MCP servers

        Tool(
            "list_mcp_servers",
            "List the MCP servers every agent started in a project gets (if its preset passes MCP servers, like Claude Code), " +
                "and whether they also get Aerie's own tools. Values of environment variables and headers are not shown.",
            listOf(project),
        ) { a -> automation.listMcpServers(a.project) },

        Tool(
            "add_mcp_server",
            "Give every agent started (or restarted) from now on in a project an MCP server: one started by a command " +
                "(e.g. command 'npx', args ['-y', '@modelcontextprotocol/server-filesystem', '/repo']) or one running at a url. " +
                "Running agents are not changed.",
            listOf(
                Param("name", "string", "Name agents see, letters, digits, - and _ (unique in the project)", required = true),
                Param("command", "string", "Program that starts the server (for a server started by command)"),
                Param("args", "array", "Its arguments", itemType = "string"),
                Param("env", "object", "Its environment variables"),
                Param("url", "string", "http(s) URL of a running server (instead of command)"),
                Param("headers", "object", "HTTP headers, e.g. {\"Authorization\": \"Bearer …\"}"),
                project,
            ),
        ) { a ->
            automation.addMcpServer(
                a.string("name"), a.stringOrNull("command"), a.strings("args"), a.stringMap("env"),
                a.stringOrNull("url"), a.stringMap("headers"), a.project,
            )
        },

        Tool(
            "update_mcp_server",
            "Change a project's MCP server; only the given values change (env and headers are replaced as a whole). Giving a " +
                "url makes it a server running at that url; giving a command, one started by that command.",
            listOf(
                Param("server", "string", "Its current name", required = true),
                Param("name", "string", "New name"),
                Param("command", "string", "New command"),
                Param("args", "array", "New arguments", itemType = "string"),
                Param("env", "object", "New environment variables"),
                Param("url", "string", "New url"),
                Param("headers", "object", "New headers"),
                project,
            ),
        ) { a ->
            automation.updateMcpServer(
                a.string("server"), a.stringOrNull("name"), a.stringOrNull("command"), a.stringsOrNull("args"),
                a.stringMapOrNull("env"), a.stringOrNull("url"), a.stringMapOrNull("headers"), a.project,
            )
        },

        Tool(
            "remove_mcp_server", "Remove an MCP server from a project. Agents already running keep it until restarted.",
            listOf(Param("server", "string", "Its name", required = true), project),
        ) { a -> automation.removeMcpServer(a.string("server"), a.project) },

        Tool(
            "share_aerie_tools",
            "Give the agents started in a project Aerie's own tools too (these tools: read terminals, edit notes, …), or stop doing so.",
            listOf(Param("enabled", "boolean", "true to give them, false to stop", required = true), project),
        ) { a -> automation.shareAerieTools(a.bool("enabled") ?: true, a.project) },

        // ------------------------------------------------------------- canvas and boards

        Tool(
            "get_canvas",
            "List every board (a user-named group, like a column) on a project's canvas with its workspaces, and the " +
                "canvas's sticky notes with their checklists (linked items show their workspace's status). Workspaces: ids, titles, commands, branches, setup (preparing, ready, failed, missing) and live terminal status " +
                "(Starting, Working, NeedsInput, Idle, Exited, Error). A board with kind 'tasks' is a task board: it holds " +
                "numbered tasks (T-7) and text, not workspaces; read them with read_task_board (list_task_boards lists them all). " +
                "Call this first to see what exists.",
            listOf(project),
        ) { a -> automation.canvas(a.project) },

        Tool(
            "create_board",
            "Create a new board (a titled group, like a column). Placed to the right of existing boards unless x/y are given.",
            listOf(
                Param("title", "string", "Title of the board, e.g. 'Implementing'", required = true),
                Param("x", "number", "Optional canvas x position"),
                Param("y", "number", "Optional canvas y position"),
                Param("auto_arrange", "boolean", "Keep workspaces in tidy rows automatically (default true)"),
                project,
            ),
        ) { a ->
            automation.createBoard(a.string("title"), a.project, a.number("x")?.toFloat(), a.number("y")?.toFloat(), a.bool("auto_arrange") ?: true)
        },

        Tool(
            "rename_board", "Rename a board.",
            listOf(Param("board", "string", "Board id or title", required = true), Param("title", "string", "New title", required = true), project),
        ) { a -> automation.renameBoard(a.string("board"), a.string("title"), a.project) },

        Tool(
            "delete_board",
            "Delete a board and close its workspaces (worktrees and branches deleted, plain terminals stopped). Refused when " +
                "that would lose work in any of them (like close_workspace); the refusal lists it. Pass discard_work: true to delete anyway.",
            listOf(
                Param("board", "string", "Board id or title", required = true),
                Param("discard_work", "boolean", "Delete even if work would be lost (default false)"),
                project,
            ),
        ) { a -> automation.deleteBoard(a.string("board"), a.bool("discard_work") ?: false, a.project) },

        Tool(
            "arrange_board",
            "Tidy a board's workspaces into rows. Without auto_arrange it arranges once; with auto_arrange it turns automatic arranging on or off.",
            listOf(Param("board", "string", "Board id or title", required = true), Param("auto_arrange", "boolean", "Turn automatic arranging on/off"), project),
        ) { a -> automation.arrangeBoard(a.string("board"), a.bool("auto_arrange"), a.project) },

        Tool(
            "set_canvas_background",
            "Change what is drawn behind a project's boards: the pattern (dots, grid or plain), a colour tint (or none) and a " +
                "picture (a PNG, JPEG, GIF or BMP file; Aerie keeps a copy) or none. Values not given stay as they are.",
            listOf(
                Param("pattern", "string", "Background pattern", enum = listOf("dots", "grid", "plain")),
                Param("color", "string", "Tint colour, or none", enum = Tint.entries.map { it.name.lowercase() } + "none"),
                Param("picture", "string", "Path of a picture file, or none to remove the picture"),
                project,
            ),
        ) { a -> automation.setCanvasBackground(a.stringOrNull("pattern"), a.stringOrNull("color"), a.stringOrNull("picture"), a.project) },

        Tool(
            "set_board_auto_sort",
            "Make a board auto-sort: it pulls in every workspace that starts needing input (needs_input), finishes its work " +
                "(finished: working, then idle) or stops (stopped: exited or error), moving it in from its board. With send_back " +
                "(default true) the workspace returns to the board it came from once that is over (e.g. after its question was " +
                "answered). sort_in none makes it an ordinary board again.",
            listOf(
                Param("board", "string", "Board id or title", required = true),
                Param("sort_in", "string", "Which workspaces it pulls in", required = true, enum = listOf("needs_input", "finished", "stopped", "none")),
                Param("send_back", "boolean", "Send workspaces back when that is over (default true)"),
                project,
            ),
        ) { a -> automation.setBoardRule(a.string("board"), a.string("sort_in"), a.bool("send_back") ?: true, a.project) },

        // ------------------------------------------------------------- notes

        Tool(
            "create_note",
            "Put a sticky note on the canvas: free text with checklist items anywhere in it. Notes lie freely on the canvas, not " +
                "inside boards. Placed to the right of everything else unless x/y are given. Returns the note with its item ids.",
            listOf(
                Param("title", "string", "Shown in the note's header, e.g. 'Release checklist'"),
                Param("text", "string", "The note's content, several lines allowed; lines like \"- [ ] task\" or \"- [x] done\" become checklist items"),
                Param("items", "array", "More checklist items added at the end, one line each, e.g. [\"Fix login\", \"Add tests\"]", itemType = "string"),
                Param("x", "number", "Optional canvas x position"),
                Param("y", "number", "Optional canvas y position"),
                Param("width", "number", "Width in canvas units (default 280, min 160)"),
                Param("height", "number", "Height in canvas units (default 220, min 100)"),
                project,
            ),
        ) { a ->
            automation.createNote(
                a.stringOrNull("title"), a.stringOrNull("text").orEmpty(), a.strings("items"),
                a.number("x")?.toFloat(), a.number("y")?.toFloat(), a.number("width")?.toFloat(), a.number("height")?.toFloat(), a.project,
            )
        },

        Tool(
            "update_note",
            "Change a note's title, content, position or size; only the given values change. get_canvas shows each note's content " +
                "(items as \"- [ ] text\" lines) and its item ids.",
            listOf(
                note,
                Param("title", "string", "New title ('' removes it)"),
                Param("text", "string", "Replaces the whole content, written like get_canvas shows it; items whose text stays keep their id and link"),
                Param("x", "number", "New canvas x position"),
                Param("y", "number", "New canvas y position"),
                Param("width", "number", "New width"),
                Param("height", "number", "New height"),
                project,
            ),
        ) { a ->
            automation.updateNote(
                a.string("note"), a.stringOrNull("title"), a.stringOrNull("text"),
                a.number("x")?.toFloat(), a.number("y")?.toFloat(), a.number("width")?.toFloat(), a.number("height")?.toFloat(), a.project,
            )
        },

        Tool(
            "delete_note", "Delete a note with its checklist. Linked workspaces are not touched.",
            listOf(note, project),
        ) { a -> automation.deleteNote(a.string("note"), a.project) },

        Tool(
            "add_note_item", "Add a task to a note's checklist, at the end or at index (0 = first).",
            listOf(
                note, Param("text", "string", "The task's title (one line)", required = true),
                Param("description", "string", "More about the task, several lines allowed; given to an agent started from it"),
                Param("url", "string", "A link for the task, e.g. its Jira ticket"),
                Param("index", "integer", "Position to insert at"), project,
            ),
        ) { a -> automation.addNoteItem(a.string("note"), a.string("text"), a.stringOrNull("description"), a.stringOrNull("url"), a.number("index")?.toInt(), a.project) },

        Tool(
            "update_note_item", "Change a checklist item's title, description, result or link, or tick / untick it.",
            listOf(
                note, item, Param("text", "string", "New title"), Param("description", "string", "New description ('' removes it)"),
                Param("result", "string", "What came of the task, written when it is finished ('' removes it)"),
                Param("url", "string", "A link for the task, e.g. its Jira ticket ('' removes it)"),
                Param("done", "boolean", "Ticked or not"), project,
            ),
        ) { a ->
            automation.updateNoteItem(
                a.string("note"), a.string("item"), a.stringOrNull("text"), a.stringOrNull("description"), a.stringOrNull("result"),
                a.stringOrNull("url"), a.bool("done"), a.project,
            )
        },

        Tool(
            "move_note_item", "Move a checklist item to another position in its note (index 0 = first item).",
            listOf(note, item, Param("index", "integer", "New position among the note's items", required = true), project),
        ) { a -> automation.moveNoteItem(a.string("note"), a.string("item"), a.number("index")!!.toInt(), a.project) },

        Tool(
            "remove_note_item", "Remove a line from a note's checklist. A linked workspace is not touched.",
            listOf(note, item, project),
        ) { a -> automation.removeNoteItem(a.string("note"), a.string("item"), a.project) },

        Tool(
            "link_note_item",
            "Link a checklist item to a workspace of the same project: the item then shows that workspace's live status " +
                "(it never ticks itself). Omit workspace to remove the link. Tip: create_workspace with the item's text as " +
                "task, then link the item to the new workspace.",
            listOf(note, item, Param("workspace", "string", "Workspace id or title (omit to unlink)"), project),
        ) { a -> automation.linkNoteItem(a.string("note"), a.string("item"), a.stringOrNull("workspace"), a.project) },

        // ------------------------------------------------------------- task boards

        Tool(
            "create_task_board",
            "Create a task board: a board on the canvas holding free text and tasks (never workspaces), whose tasks are " +
                "numbered with `prefix` (T gives T-1, T-2, …). Numbers only count up and are never issued twice, also after " +
                "a delete. A project's task boards each have their own prefix.",
            listOf(
                Param("title", "string", "Title, e.g. 'Working tasks'", required = true),
                Param("prefix", "string", "Id prefix: letters and digits, starting with a letter, e.g. T, B, INT", required = true),
                Param("workspace_board", "string", "Board (id or title) that workspaces opened from its tasks go to (default: asked each time)"),
                Param("primary", "boolean", "Make it the canvas's primary task board (the one used when no task board is named; it replaces the current one)"),
                project,
            ),
        ) { a -> tasks().createBoard(a.string("title"), a.string("prefix"), a.stringOrNull("workspace_board"), a.project, a.bool("primary") ?: false) },

        Tool(
            "update_task_board",
            "Change a task board's prefix (only while it has issued no number), the board its tasks' workspaces go to " +
                "(workspace_board; '' to ask each time), or whether it is the canvas's primary task board (at most one per canvas: " +
                "marking one unmarks the other). Rename it with rename_board, delete it with delete_board (its tasks are kept aside).",
            listOf(
                Param("board", "string", "Task board id, title or prefix", required = true),
                Param("prefix", "string", "New id prefix"),
                Param("workspace_board", "string", "Board id or title for workspaces opened from its tasks; '' to clear"),
                Param("primary", "boolean", "true: make it the primary task board; false: unmark it (then none is primary)"),
                project,
            ),
        ) { a -> tasks().updateBoard(a.string("board"), a.stringOrNull("prefix"), a.stringOrNull("workspace_board"), a.project, a.bool("primary")) },

        Tool(
            "list_task_boards",
            "List a project's task boards: id, title, prefix, whether it is the primary one, the next id they will issue, open and closed counts. " +
                "Task tools use the primary task board when no board is given.",
            listOf(project),
        ) { a -> tasks().listBoards(a.project) },

        Tool(
            "list_tasks",
            "The tasks of a task board, in board order: id (e.g. T-7), title, state (open, done, parked), closing note, " +
                "verdict, links, assignee, and the task's workspace found live by its name (none, or its board, whether its " +
                "terminal runs, its status). Closed tasks drop out 14 days after closing unless all is true or states are given. " +
                "Fast: no network, no agents.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("states", "array", "Only these states: open, done, parked (default: open, and closed in the last 14 days)", itemType = "string"),
                Param("all", "boolean", "Include tasks closed more than 14 days ago (default false)"),
                project,
            ),
        ) { a -> tasks().list((a.stringOrNull("board") ?: ""), a.stringsOrNull("states"), a.bool("all") ?: false, a.project) },

        Tool(
            "get_task",
            "Everything about one task: its fields, closing note and every earlier note (history), dates, the workspace names " +
                "it was worked under, its brief (and whether it was edited by hand), and unlinked workspaces that look like it.",
            listOf(Param("board", "string", "Task board id, title or prefix (default: the primary task board)"), Param("task", "string", "Task id (T-7) or number", required = true), project),
        ) { a -> tasks().get((a.stringOrNull("board") ?: ""), a.string("task"), a.project) },

        Tool(
            "find_task",
            "Find tasks by id (T-7), by any alias (a foreign id the task has worn, e.g. from a meeting page; exact, any case) " +
                "or by words of the title, in one task board or all of a project's. Deleted tasks are found too (marked deleted).",
            listOf(
                Param("query", "string", "Id, alias or words", required = true),
                Param("board", "string", "Task board id, title or prefix (default: every task board of the project)"),
                project,
            ),
        ) { a -> tasks().find(a.string("query"), a.stringOrNull("board"), a.project) },

        Tool(
            "add_task",
            "Add a task to a task board; it gets the board's next number (returned as its id). Never invent what a task means: " +
                "leave verdict empty when nobody concluded anything. Tasks from another system's record (source) cannot be " +
                "deleted later, only parked.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("title", "string", "The task's wording, one line", required = true),
                Param("verdict", "string", "One line: what an investigation concluded (default: empty)"),
                Param("links", "array", "Links (Jira, GitHub, Slack …)", itemType = "string"),
                Param("assignee", "string", "mine or unassigned (default mine)", enum = listOf("mine", "unassigned")),
                Param("investigated", "boolean", "Whether it was investigated (default false)"),
                Param("source", "string", "Name of the system it came from, e.g. 'weekly-minutes' (default: typed by the user)"),
                Param("source_ref", "string", "Its id or address in that system"),
                Param("aliases", "array", "Foreign ids it has worn, so find_task recognises it later", itemType = "string"),
                Param("after", "string", "Put it after this task id or text block id (default: at the end)"),
                Param("number", "number", "Only to bring back a task under a reserved number (see import_tasks)"),
                project,
            ),
        ) { a ->
            tasks().add(
                (a.stringOrNull("board") ?: ""), a.string("title"), taskEdit(a, title = false), a.stringOrNull("source"), a.stringOrNull("source_ref"),
                a.strings("aliases"), a.stringOrNull("after"), a.number("number")?.toInt(), a.project,
            )
        },

        Tool(
            "update_task",
            "Change a task's title, verdict, links (replaces them), assignee or investigated, add aliases, or mark it seen again " +
                "in its source (seen: true). Its number, state and notes are not changed here (close_task, reopen_task).",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("task", "string", "Task id (T-7) or number", required = true),
                Param("title", "string", "New wording"),
                Param("verdict", "string", "One line ('' to clear)"),
                Param("links", "array", "All its links", itemType = "string"),
                Param("assignee", "string", "mine or unassigned", enum = listOf("mine", "unassigned")),
                Param("investigated", "boolean", "Whether it was investigated"),
                Param("add_aliases", "array", "Foreign ids to add", itemType = "string"),
                Param("seen", "boolean", "Its source showed it again (updates last seen)"),
                project,
            ),
        ) { a -> tasks().update((a.stringOrNull("board") ?: ""), a.string("task"), taskEdit(a, title = true), a.bool("seen") ?: false, a.project) },

        Tool(
            "close_task",
            "Close a task as done (note: what was done and what is left, incl. what was decided not to do) or parked (note: " +
                "why — reassigned, overtaken, dropped). Closing a closed task again updates its note; the old note is kept in its " +
                "history. A missing note is allowed but answered with a warning. Closing never opens or closes a workspace.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("task", "string", "Task id (T-7) or number", required = true),
                Param("state", "string", "done or parked", required = true, enum = listOf("done", "parked")),
                Param("note", "string", "The closing note"),
                project,
            ),
        ) { a -> tasks().close((a.stringOrNull("board") ?: ""), a.string("task"), a.string("state"), a.stringOrNull("note").orEmpty(), a.project) },

        Tool(
            "reopen_task",
            "Open a closed task again. Its closing note is kept in its history.",
            listOf(Param("board", "string", "Task board id, title or prefix (default: the primary task board)"), Param("task", "string", "Task id (T-7) or number", required = true), project),
        ) { a -> tasks().reopen((a.stringOrNull("board") ?: ""), a.string("task"), a.project) },

        Tool(
            "delete_task",
            "Delete a task the user added (the red ✕): it leaves the board; its number is never issued again. Tasks from another " +
                "system (source) cannot be deleted: park them. Only when the user asks.",
            listOf(Param("board", "string", "Task board id, title or prefix (default: the primary task board)"), Param("task", "string", "Task id (T-7) or number", required = true), project),
        ) { a -> tasks().delete((a.stringOrNull("board") ?: ""), a.string("task"), a.project) },

        Tool(
            "set_task_text",
            "The free text between a task board's tasks: without block, add a text block (after a task id or block id, default " +
                "at the end); with block, change its text, or remove it (remove: true). Returns the board's content in order.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("block", "string", "Text block id to change or remove"),
                Param("text", "string", "The text (any number of lines)"),
                Param("after", "string", "For a new block: after this task id or block id"),
                Param("remove", "boolean", "Remove the block (default false)"),
                project,
            ),
        ) { a -> tasks().text((a.stringOrNull("board") ?: ""), a.stringOrNull("block"), a.stringOrNull("text"), a.stringOrNull("after"), a.bool("remove") ?: false, a.project) },

        Tool(
            "move_task_block",
            "Rearrange a task board (the ⠿ handle): move a task or a text block after another one, to the top, or to a " +
                "position. Text blocks that end up next to each other become one. Returns the board's content in order.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("block", "string", "The task id (T-7) or text block id to move", required = true),
                Param("after", "string", "Put it after this task id or block id; \"top\" puts it first"),
                Param("index", "number", "Or: its position among all blocks, 0 = top"),
                project,
            ),
        ) { a -> tasks().move((a.stringOrNull("board") ?: ""), a.string("block"), a.stringOrNull("after"), a.number("index")?.toInt(), a.project) },

        Tool(
            "get_task_brief",
            "A task's brief: the markdown handoff its agent starts from (title, the task's wording, resolved links, findings, " +
                "open questions, a first move), whether it was edited by hand, and its file.",
            listOf(Param("board", "string", "Task board id, title or prefix (default: the primary task board)"), Param("task", "string", "Task id (T-7) or number", required = true), project),
        ) { a -> tasks().getBrief((a.stringOrNull("board") ?: ""), a.string("task"), a.project) },

        Tool(
            "set_task_brief",
            "Write a task's brief. Briefs are edited by hand after they are written, so an existing brief is only replaced with " +
                "replace: true, and one edited by hand since a tool wrote it only with replace_edited: true (ask the user first). " +
                "Keep an empty '## Open questions' section rather than leaving it out; never invent what a task means.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("task", "string", "Task id (T-7) or number", required = true),
                Param("text", "string", "The brief, markdown", required = true),
                Param("replace", "boolean", "Replace a brief written by a tool (default false)"),
                Param("replace_edited", "boolean", "Replace a brief edited by hand (default false)"),
                project,
            ),
        ) { a -> tasks().setBrief((a.stringOrNull("board") ?: ""), a.string("task"), a.string("text"), a.bool("replace") ?: false, a.bool("replace_edited") ?: false, a.project) },

        Tool(
            "open_task",
            "Open a task in its workspace. Its workspace is found live by name: running → nothing is opened (result live); " +
                "stopped → its terminal restarts and the agent resumes (resumed, the brief is not given again); none → a name " +
                "is needed: the first call returns needs_name with a proposal (from its Jira key, else its topic); ask the user, " +
                "then call again with slug to make it (created: titled 'T-7 · …', its agent given the brief as its task). A taken " +
                "name is refused (slug_taken), never changed. Workspaces that look like the task's but are not linked come back " +
                "as candidate: ask the user, then link_task_workspace, or call again with ignore_candidates.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("task", "string", "Task id (T-7) or number", required = true),
                Param("slug", "string", "The workspace name the user confirmed (becomes the branch and folder)"),
                Param("workspace_board", "string", "Board for the new workspace (default: the task board's workspace board)"),
                Param("adopt_folder", "boolean", "Import the workspace folder with that name the project's script made, if it exists (default false)"),
                Param("ignore_candidates", "boolean", "Go on although unlinked workspaces look like the task's (default false)"),
                project,
            ),
        ) { a ->
            tasks().open(
                (a.stringOrNull("board") ?: ""), a.string("task"), a.stringOrNull("slug"), a.stringOrNull("workspace_board"),
                a.bool("adopt_folder") ?: false, a.bool("ignore_candidates") ?: false, a.project,
            )
        },

        Tool(
            "link_task_workspace",
            "Link a task to an existing workspace of its project (after the user confirmed it is the task's), or unlink it " +
                "(omit workspace). The task keeps the workspace's name and finds it again live; the workspace is not changed.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("task", "string", "Task id (T-7) or number", required = true),
                Param("workspace", "string", "Workspace id or title (omit to unlink)"),
                project,
            ),
        ) { a -> tasks().link((a.stringOrNull("board") ?: ""), a.string("task"), a.stringOrNull("workspace"), a.project) },

        Tool(
            "import_tasks",
            "Bring tasks over from another task store keeping their numbers, into a task board that has never issued a number " +
                "(once). Each task: number (or id), title, state (open, done, parked), note, closed_at, added, first_seen, last_seen " +
                "(ISO dates or millis), verdict, links, assignee, investigated, slug, aliases, source and source_ref (for ones from " +
                "another system), note_history. reserve: numbers that were issued but are not brought now; they stay unused " +
                "except to bring those tasks back later (add_task with number). Briefs come after, with set_task_brief.",
            listOf(
                Param("board", "string", "Task board id, title or prefix (default: the primary task board)"),
                Param("tasks", "array", "The tasks", required = true, itemType = "object"),
                Param("reserve", "array", "Numbers to keep for tasks brought later", itemType = "number"),
                Param("next_at_least", "number", "The old store's own next number, if higher than any task's"),
                project,
            ),
        ) { a ->
            tasks().import(
                (a.stringOrNull("board") ?: ""), a.objects("tasks"), a.stringsOrNull("reserve").orEmpty().map { it.toDouble().toInt() },
                a.number("next_at_least")?.toInt(), a.project,
            )
        },

        Tool(
            "read_task_board",
            "A task board as markdown, to show or read out: its text as written, its tasks as table rows (id, task, state with " +
                "note, workspace, verdict, links). Closed tasks older than 14 days only with all.",
            listOf(Param("board", "string", "Task board id, title or prefix (default: the primary task board)"), Param("all", "boolean", "Include old closed tasks"), project),
        ) { a -> tasks().readOut((a.stringOrNull("board") ?: ""), a.bool("all") ?: false, a.project) },

        // ------------------------------------------------------------- workspaces

        Tool(
            "create_workspace",
            "Create a workspace (one task with one terminal) in a board. In a git project it gets its own branch " +
                "(aerie/<name>) and worktree, created from base_branch in the background: its setup is 'preparing' " +
                "until the terminal starts there (use wait_for_terminal). The user's shell then runs an agent preset " +
                "(e.g. Claude Code), given `task` as its prompt if the preset takes one. Returns the new workspace's id.",
            listOf(
                Param("board", "string", "Board id or title to add the workspace to", required = true),
                Param("title", "string", "Title of the task, e.g. 'Fix login'; the branch name is made from it (default: the start of the task, else the preset name)"),
                Param("preset", "string", "Agent preset id or name, e.g. 'Claude Code', 'Codex', 'Shell' (default: the project's default preset)"),
                Param("task", "string", "What the agent should do, e.g. 'fix the failing tests'; passed on its first start only"),
                Param("command", "string", "Replaces the preset's command line (program and fixed arguments); empty for a plain shell"),
                Param("base_branch", "string", "Branch to start from (default: the project's base branch; see list_branches)"),
                Param("branch_name", "string", "Name for the branch and folder instead of one made from the title, e.g. 'login-fix' (becomes aerie/login-fix)"),
                Param("working_directory", "string", "Only for projects without git: folder to start in (default: the board's default, else home)"),
                Param(
                    "existing_folder", "string",
                    "Full path of a git checkout made outside Aerie (e.g. by the repository's own setup script) to use instead of a new " +
                        "branch and worktree, in any project. The workspace gets owner external: closing it never deletes that folder or branch. " +
                        "branch_name is then ignored and base_branch only noted; the title defaults to the checked-out branch.",
                ),
                Param(
                    "by_script", "boolean",
                    "Let the project's own script make it (its create command, see set_external_workspaces) under the slug of " +
                        "branch_name, else the title; base_branch is then up to the script. Default: true when the project has a create command.",
                ),
                Param("env", "object", "Extra environment variables, e.g. {\"PORT\": \"3001\"}"),
                project,
            ),
        ) { a ->
            automation.createWorkspace(
                a.string("board"), a.stringOrNull("title"), a.stringOrNull("preset"), a.stringOrNull("task"),
                a.stringOrNull("command"), a.stringMap("env"),
                a.stringOrNull("base_branch"), a.stringOrNull("branch_name"), a.stringOrNull("working_directory"),
                a.stringOrNull("existing_folder"), a.bool("by_script"), a.project,
            )
        },

        Tool(
            "send_input",
            "Type into a workspace's terminal, as if the user typed it. By default presses Enter after the text. " +
                "Use keys for special keys, e.g. [\"down\", \"enter\"] to pick the second option of a menu, or [\"ctrl+c\"] to interrupt.",
            listOf(
                terminal,
                Param("text", "string", "Text to type (may be empty when only sending keys)"),
                Param("press_enter", "boolean", "Press Enter after the text (default true when text is given)"),
                Param("keys", "array", "Special keys sent after the text: ${AerieAutomation.KEYS.keys.joinToString()}", itemType = "string"),
                project,
            ),
        ) { a ->
            val text = a.stringOrNull("text") ?: ""
            automation.sendInput(a.string("workspace"), text, a.bool("press_enter") ?: text.isNotEmpty(), a.strings("keys"), a.project)
        },

        Tool(
            "read_terminal",
            "Read what a workspace's terminal currently shows (its visible screen, bottom lines) plus its status.",
            listOf(terminal, Param("lines", "integer", "How many bottom lines to return (default 40)"), project),
        ) { a -> automation.readTerminal(a.string("workspace"), a.project, a.number("lines")?.toInt() ?: 40) },

        Tool(
            "get_workspace_summary",
            "What a workspace's agent was asked, did and still has open, without reading its whole conversation: the summary written by " +
                "the user's Claude Code (points citing entry ids; may be missing or behind, see upToDate) and an outline made from the " +
                "conversation (per prompt: files changed, commands run or failed, questions, last answer, each with its entry id). Then " +
                "read_conversation with around=<entry> for the details. Works for Claude workspaces and the master terminal.",
            listOf(terminal, Param("sections", "integer", "How many of the latest outline sections (one per prompt) to return (default 10)"), project),
        ) { a -> summaries.summary(a.string("workspace"), a.project, a.number("sections")?.toInt() ?: 10) },

        Tool(
            "summarize_workspace",
            "Make or update a workspace's summary with the user's own Claude Code (in the background; it counts toward the user's Claude " +
                "usage, so only when the outline is not enough). keep=true keeps it up to date after each of the agent's turns. " +
                "about: what the user wants to know from the conversation (e.g. 'how sync handles conflicts'); the summary then " +
                "covers only that subject, explained so the user need not read the conversation. A new 'about' replaces the " +
                "summary the user sees in Aerie; ask the user before changing theirs.",
            listOf(
                terminal,
                Param("keep", "boolean", "Keep it up to date after each turn (default: unchanged)"),
                Param("about", "string", "The subject to summarize the conversation about; empty: the whole session (default: unchanged)"),
                project,
            ),
        ) { a -> summaries.summarize(a.string("workspace"), a.project, a.bool("keep"), a.stringOrNull("about")) },

        Tool(
            "read_conversation",
            "Read a workspace's agent conversation as entries (prompts, answers, tool calls with their output, questions): the latest ones, " +
                "or those around an entry id from get_workspace_summary or search_conversations.",
            listOf(
                terminal,
                Param("around", "string", "Entry id to read around (default: the end of the conversation)"),
                Param("before", "integer", "Entries before it (default 10)"),
                Param("after", "integer", "Entries after it (default 10)"),
                project,
            ),
        ) { a -> summaries.read(a.string("workspace"), a.project, a.stringOrNull("around"), a.number("before")?.toInt() ?: 10, a.number("after")?.toInt() ?: 10) },

        Tool(
            "search_conversations",
            "Search the agents' conversations (prompts, answers, file names, commands and their output) of every workspace in the project, " +
                "or of one workspace, or of all projects: which agent touched a file, ran a command, hit an error. All words must appear in an " +
                "entry, \"quoted phrases\" as written. Returns matches with workspace and entry id.",
            listOf(
                Param("query", "string", "Words and \"phrases\" to find (may be empty when filters are given)"),
                Param("filters", "array", "Only these kinds: prompts, agent, edits, commands, errors", itemType = "string"),
                Param("workspace", "string", "Only this workspace (id or title)"),
                Param("all_projects", "boolean", "Search every project's workspaces (default false)"),
                Param("limit", "integer", "Most matches to return (default 50)"),
                project,
            ),
        ) { a ->
            summaries.search(
                a.stringOrNull("query").orEmpty(), a.strings("filters"), a.stringOrNull("workspace"), a.project,
                a.bool("all_projects") == true, a.number("limit")?.toInt() ?: 50,
            )
        },

        Tool(
            "wait_for_terminal",
            "Wait until a workspace's terminal reaches one of the given statuses (default NeedsInput, Idle, Exited or Error), and optionally " +
                "until its screen contains some text. Returns the screen. Use after send_input to wait for a command or agent to finish.",
            listOf(
                terminal,
                Param("until", "array", "Statuses to wait for", itemType = "string"),
                Param("screen_contains", "string", "Also wait until this text is visible on screen"),
                Param("timeout_seconds", "integer", "Give up after this many seconds (default 120, max 600)"),
                project,
            ),
        ) { a ->
            val until = a.strings("until").ifEmpty { listOf("NeedsInput", "Idle", "Exited", "Error") }.map { name ->
                SessionStatus.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: throw AutomationException("Unknown status '$name'. Use: ${statusNames.joinToString()}")
            }.toSet()
            automation.waitForTerminal(
                a.string("workspace"), until, a.stringOrNull("screen_contains"), a.number("timeout_seconds")?.toInt() ?: 120, a.project,
            )
        },

        Tool(
            "move_workspace", "Move a workspace to another board of its project (like moving a ticket to the next column). Its terminal keeps running.",
            listOf(workspace(), Param("to_board", "string", "Target board id or title", required = true), project),
        ) { a -> automation.moveWorkspace(a.string("workspace"), a.string("to_board"), a.project) },

        Tool(
            "set_color",
            "Colour a board or a workspace so it stands out. Use 'none' to remove the colour.",
            listOf(
                Param("target", "string", "Board or workspace, by id or title", required = true),
                Param("color", "string", "Colour name", required = true, enum = Tint.entries.map { it.name.lowercase() } + "none"),
                project,
            ),
        ) { a -> automation.setColor(a.string("target"), a.string("color"), a.project) },

        Tool(
            "set_terminal_color",
            "Tint the background of a workspace's terminal (on the canvas, maximised and in its own window). Use 'none' for the theme's terminal background.",
            listOf(
                workspace(),
                Param("color", "string", "Colour name", required = true, enum = Tint.entries.map { it.name.lowercase() } + "none"),
                project,
            ),
        ) { a -> automation.setTerminalColor(a.string("workspace"), a.string("color"), a.project) },

        Tool(
            "collapse_workspace", "Collapse a workspace to just its title bar (like closing a folder), or expand it again.",
            listOf(workspace(), Param("collapsed", "boolean", "true to collapse, false to expand", required = true), project),
        ) { a -> automation.setCollapsed(a.string("workspace"), a.bool("collapsed") ?: true, a.project) },

        Tool(
            "rename_workspace", "Change a workspace's title. Its branch keeps its name.",
            listOf(workspace(), Param("title", "string", "New title", required = true), project),
        ) { a -> automation.renameWorkspace(a.string("workspace"), a.string("title"), a.project) },

        Tool(
            "restart_terminal", "Restart a workspace's terminal with its original command, directory and environment. Its code is kept.",
            listOf(workspace(), project),
        ) { a -> automation.restartTerminal(a.string("workspace"), a.project) },

        Tool(
            "open_terminal_window",
            "Show a workspace's terminal, or the master terminal, in its own window (e.g. to put it on another monitor). " +
                "A workspace's card on the canvas says 'In its own window'; workspaces show ownWindow: true. Closing that " +
                "window (or close_terminal_window) puts it back.",
            listOf(terminal, project),
        ) { a -> automation.openTerminalWindow(a.string("workspace"), a.project) },

        Tool(
            "close_terminal_window",
            "Close the own window of a workspace's or the master's terminal (see open_terminal_window); the terminal keeps running.",
            listOf(terminal, project),
        ) { a -> automation.closeTerminalWindow(a.string("workspace"), a.project) },

        Tool(
            "retry_workspace_setup",
            "Create a workspace's worktree again when its setup is 'failed' or 'missing' (folder deleted). Uses its branch if it still exists.",
            listOf(workspace(), project),
        ) { a -> automation.retryWorkspaceSetup(a.string("workspace"), a.project) },

        Tool(
            "close_workspace",
            "Close a workspace: stop its terminal and delete its worktree and branch. Refused when that would lose work " +
                "(uncommitted files, or commits that are on no other branch and not pushed); the refusal lists them. " +
                "Ask the workspace's agent to commit and push or open a pull request first, or pass discard_work: true to delete anyway. " +
                "A workspace with owner external (folder and branch made outside Aerie) is only removed from the canvas: " +
                "its folder and branch are never deleted by Aerie. One the project's script made (it has a slug) can be " +
                "removed by the script's remove command with remove_with_script: true. force: true removes a workspace that " +
                "will not close (still preparing, git errors, a close that hangs) whatever happens, deleting its worktree " +
                "and branch as far as possible without checking for work; what could not be deleted is returned as a warning.",
            listOf(
                workspace(),
                Param("discard_work", "boolean", "Delete even if work would be lost (default false)"),
                Param("remove_with_script", "boolean", "Also run the project's remove command for it, e.g. './session remove <slug>' (default false)"),
                Param("force", "boolean", "Force delete: remove it even if closing fails; implies discard_work, never runs the script (default false)"),
                project,
            ),
        ) { a -> automation.closeWorkspace(a.string("workspace"), a.bool("discard_work") ?: false, a.bool("remove_with_script") ?: false, a.project, a.bool("force") ?: false) },

        // ------------------------------------------------------------- cleanup

        Tool(
            "list_leftovers",
            "List what closed or lost workspaces left behind in a project's repository: local branches named aerie/<name> and folders in " +
                "its worktrees folder that no workspace uses. Remove them with remove_leftover.",
            listOf(project),
        ) { a -> automation.listLeftovers(a.project) },

        Tool(
            "remove_leftover",
            "Delete a leftover (see list_leftovers): its worktree folder and its aerie/ branch. Refused when that would lose " +
                "work (uncommitted files, or commits on no other branch and not pushed); the refusal lists them. Folders that " +
                "are not git worktrees are never deleted.",
            listOf(
                Param("name", "string", "The leftover's name (its branch without aerie/, or its folder)", required = true),
                Param("discard_work", "boolean", "Delete even if work would be lost (default false); ask the user first"),
                project,
            ),
        ) { a -> automation.removeLeftover(a.string("name"), a.bool("discard_work") ?: false, a.project) },

        // ------------------------------------------------------------- master terminal

        Tool(
            "report_progress",
            "If you run in an Aerie workspace: say how far you are through your plan, task list or workflow, shown as " +
                "'done/total' and a bar on your card so the user sees it at a glance. Call it when you start (done 0) and " +
                "after each step; total 0 clears it. Without workspace, it is the workspace this call comes from.",
            listOf(
                Param("done", "number", "Steps finished", required = true),
                Param("total", "number", "Steps in all (1-999); 0 clears the progress", required = true),
                Param("step", "string", "What you are doing now, a few words (e.g. 'Writing tests')"),
                Param("workspace", "string", "Workspace id (AERIE_TERMINAL_ID in your terminal), title, or your current folder"),
                project,
            ),
        ) { a ->
            automation.reportProgress(
                a.stringOrNull("workspace"), a.caller,
                a.number("done")?.toInt() ?: throw AutomationException("Missing required argument 'done'"),
                a.number("total")?.toInt() ?: throw AutomationException("Missing required argument 'total'"),
                a.stringOrNull("step").orEmpty(), a.project,
            )
        },

        Tool(
            "restart_master_terminal",
            "Start a project's master terminal again (the orchestrating agent docked at the side of the window), e.g. after " +
                "changing its preset. Starts it if it was not running. The user shows and hides it in the app.",
            listOf(project),
        ) { a -> automation.restartMasterTerminal(a.project) },

        Tool(
            "set_master_preset",
            "Choose the agent preset a project's master terminal runs (default Claude Code). Used from its next start.",
            listOf(Param("preset", "string", "Preset id or name", required = true), project),
        ) { a -> automation.setMasterPreset(a.string("preset"), a.project) },
    )

    private fun sharing() = sharing ?: throw AutomationException("Sharing setups is not available.")

    private fun tasks() = tasks ?: throw AutomationException("Task boards are not available.")

    /** A task's own fields as tool parameters, read into a [TaskEdit]. */
    private fun taskEdit(a: Args, title: Boolean) = TaskEdit(
        title = if (title) a.stringOrNull("title") else null,
        verdict = a.stringOrNull("verdict"),
        links = a.stringsOrNull("links"),
        assignee = a.stringOrNull("assignee")?.let { v ->
            Assignee.entries.firstOrNull { it.name.equals(v.trim(), ignoreCase = true) } ?: throw AutomationException("assignee is 'mine' or 'unassigned'.")
        },
        investigated = a.bool("investigated"),
        addAliases = a.strings("add_aliases"),
    )

    private val byName = all.associateBy { it.name }

    fun find(name: String): Tool? = byName[name]
}
