package app.aerie.automation.application

import app.aerie.agents.application.CreatePreset
import app.aerie.agents.application.DeletePreset
import app.aerie.agents.application.PresetStore
import app.aerie.agents.application.UpdatePreset
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.McpInput
import app.aerie.agents.domain.TaskInput
import app.aerie.canvas.application.AddNoteItem
import app.aerie.canvas.application.MoveNoteItem
import app.aerie.canvas.domain.TaskDetails
import app.aerie.canvas.application.ArrangeBoard
import app.aerie.canvas.application.SetBoardRule
import app.aerie.canvas.application.SetCanvasBackground
import app.aerie.canvas.application.SetCanvasPicture
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.canvas.domain.BoardRule
import app.aerie.canvas.domain.Collect
import app.aerie.canvas.application.CanvasStore
import app.aerie.canvas.application.CreateBoard
import app.aerie.canvas.application.CreateNote
import app.aerie.canvas.application.DeleteNote
import app.aerie.canvas.application.EditNoteText
import app.aerie.canvas.application.EditNoteItemDetails
import app.aerie.canvas.application.RenameNote
import app.aerie.canvas.application.LinkNoteItem
import app.aerie.canvas.application.MoveNote
import app.aerie.canvas.application.MoveWorkspace
import app.aerie.canvas.application.RemoveNoteItem
import app.aerie.canvas.application.RenameBoard
import app.aerie.canvas.application.RenameWorkspace
import app.aerie.canvas.application.ResizeNote
import app.aerie.canvas.application.StyleBoardItems
import app.aerie.canvas.application.ToggleNoteItem
import app.aerie.canvas.domain.Tint
import app.aerie.projects.application.SetLinkRules
import app.aerie.projects.domain.LinkRule
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.BoardLayout
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.GitException
import app.aerie.git.domain.WorkAtRisk
import app.aerie.master.application.StartMasterTerminal
import app.aerie.master.domain.MasterTerminal
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.monitoring.domain.StatusSummary
import app.aerie.projects.application.AddMcpServer
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.RemoveMcpServer
import app.aerie.projects.application.UpdateMcpServer
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.application.SetExternalWorkspaces
import app.aerie.projects.application.SwitchProject
import app.aerie.projects.application.UpdateProjectSettings
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.Project
import app.aerie.sessions.application.SendInput
import app.aerie.sessions.application.SessionRegistry
import app.aerie.sessions.application.StartSession
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldSize
import app.aerie.workspaces.application.CloseWorkspace
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ForceCloseWorkspace
import app.aerie.workspaces.application.ImportExternalWorkspaces
import app.aerie.workspaces.application.DeleteBoard
import app.aerie.workspaces.application.ListBranches
import app.aerie.workspaces.application.ListLeftovers
import app.aerie.workspaces.application.RemoveLeftover
import app.aerie.workspaces.application.RetryWorkspaceSetup
import app.aerie.windows.application.CanvasWindows
import app.aerie.windows.application.CloseTerminalWindow
import app.aerie.windows.application.OpenCanvasWindow
import app.aerie.windows.application.OpenTerminalWindow
import app.aerie.windows.application.TerminalWindows
import app.aerie.settings.application.SettingsStore
import app.aerie.settings.application.UpdateSettings
import app.aerie.settings.domain.AppSettings
import kotlinx.coroutines.flow.StateFlow

/** A request the automation API cannot carry out; the message is shown to the caller (e.g. Claude). */
class AutomationException(message: String) : RuntimeException(message)

/**
 * Application service that lets an outside caller (Claude via MCP, scripts) do everything a user can do.
 * It only orchestrates existing use cases; it adds no rules of its own. Projects, boards and workspaces can be
 * referred to by id or by name/title ("Implementing", "fix login"). Calls that take a project act on the active one
 * when it is not given; a workspace given by id is found in any project.
 */
class AerieAutomation(
    private val projects: ProjectStore,
    private val presets: PresetStore,
    private val createPreset: CreatePreset,
    private val updatePreset: UpdatePreset,
    private val deletePreset: DeletePreset,
    private val updateProjectSettings: UpdateProjectSettings,
    private val addMcpServer: AddMcpServer,
    private val updateMcpServer: UpdateMcpServer,
    private val removeMcpServer: RemoveMcpServer,
    private val addProject: AddProject,
    private val switchProject: SwitchProject,
    private val listBranches: ListBranches,
    private val createBoard: CreateBoard,
    private val renameBoard: RenameBoard,
    private val deleteBoard: DeleteBoard,
    private val arrangeBoard: ArrangeBoard,
    private val styleItems: StyleBoardItems,
    private val createNote: CreateNote,
    private val moveNote: MoveNote,
    private val resizeNote: ResizeNote,
    private val editNoteText: EditNoteText,
    private val renameNote: RenameNote,
    private val editNoteItemDetails: EditNoteItemDetails,
    private val moveNoteItem: MoveNoteItem,
    private val deleteNote: DeleteNote,
    private val addNoteItem: AddNoteItem,
    private val toggleNoteItem: ToggleNoteItem,
    private val removeNoteItem: RemoveNoteItem,
    private val linkNoteItem: LinkNoteItem,
    private val createWorkspace: CreateWorkspace,
    private val closeWorkspace: CloseWorkspace,
    private val retryWorkspaceSetup: RetryWorkspaceSetup,
    private val moveWorkspace: MoveWorkspace,
    private val renameWorkspace: RenameWorkspace,
    private val sessions: SessionRegistry,
    private val startSession: StartSession,
    private val sendInput: SendInput,
    private val statuses: StateFlow<Map<TerminalId, StatusInfo>>,
    private val setBoardRule: SetBoardRule,
    private val setCanvasBackground: SetCanvasBackground,
    private val setCanvasPicture: SetCanvasPicture,
    private val listLeftovers: ListLeftovers,
    private val removeLeftover: RemoveLeftover,
    private val setExternalWorkspaces: SetExternalWorkspaces,
    private val findExternalWorkspaces: FindExternalWorkspaces,
    private val importExternalWorkspaces: ImportExternalWorkspaces,
    private val startMaster: StartMasterTerminal,
    private val windows: TerminalWindows,
    private val openTerminalWindow: OpenTerminalWindow,
    private val closeTerminalWindow: CloseTerminalWindow,
    private val canvasWindows: CanvasWindows,
    private val openCanvasWindow: OpenCanvasWindow,
    private val settings: SettingsStore,
    private val updateSettings: UpdateSettings,
    private val clock: Clock,
    private val setLinkRules: SetLinkRules,
    private val setTerminalActions: app.aerie.projects.application.SetTerminalActions,
    private val runTerminalAction: app.aerie.workspaces.application.RunTerminalAction,
    private val reportProgress: app.aerie.monitoring.application.ReportProgress,
    private val importActionFile: app.aerie.projects.application.ImportActionFile? = null,
    private val forceCloseWorkspace: app.aerie.workspaces.application.ForceCloseWorkspace? = null,
    private val stayAwake: app.aerie.power.application.StayAwakeWithLidClosed? = null,
) {
    // ----------------------------------------------------------------- projects

    fun listProjects(): Map<String, Any?> = mapOf(
        "projects" to projects.all().map { (project, store) -> projectView(project, store) },
    )

    fun addProject(folder: String): Map<String, Any?> {
        val id = when (val result = addProject.invoke(folder.trim())) {
            is AddProject.Result.Added -> result.id
            is AddProject.Result.AlreadyAdded -> result.id
            AddProject.Result.NotARepository -> throw AutomationException("'$folder' is not inside a git repository.")
        }
        return projectView(projects.projects.value.find(id)!!, projects.canvasOf(id)!!)
    }

    fun openProject(projectRef: String): Map<String, Any?> {
        val project = resolveProject(projectRef)
        switchProject.invoke(project.id)
        return projectView(project, store(project))
    }

    fun listBranches(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        return when (val result = listBranches.invoke(project.id)) {
            is ListBranches.Result.Branches -> mapOf("project" to project.name, "branches" to result.branches, "default" to result.default)
            ListBranches.Result.PlainProject -> throw AutomationException("'${project.name}' has no git repository, so it has no branches.")
            ListBranches.Result.ProjectNotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            is ListBranches.Result.Failed -> throw AutomationException("git failed: ${result.reason}")
        }
    }

    // ----------------------------------------------------------------- settings

    fun settings(): Map<String, Any?> = settingsView(settings.settings.value)

    /** Changes the given settings; null leaves one as is. A blank [terminalFont] means the default monospaced font. */
    fun updateSettings(theme: String?, terminalColors: String?, terminalFont: String?, terminalFontSize: Int?, interfaceSize: String?): Map<String, Any?> {
        fun <E : Enum<E>> pick(value: String?, entries: List<E>, what: String): E? = value?.let { v ->
            entries.firstOrNull { it.name.equals(v.replace("_", ""), ignoreCase = true) }
                ?: throw AutomationException("Unknown $what '$v'. Use one of: ${entries.joinToString { snake(it) }}.")
        }
        val t = pick(theme, AppSettings.Theme.entries, "theme")
        val c = pick(terminalColors, AppSettings.TerminalColors.entries, "terminal colours")
        val s = pick(interfaceSize, AppSettings.InterfaceSize.entries, "interface size")
        val updated = updateSettings.invoke { current ->
            current.copy(
                theme = t ?: current.theme,
                terminalColors = c ?: current.terminalColors,
                terminalFont = if (terminalFont == null) current.terminalFont else terminalFont,
                terminalFontSize = terminalFontSize ?: current.terminalFontSize,
                interfaceSize = s ?: current.interfaceSize,
            )
        }
        return settingsView(updated)
    }

    private fun settingsView(s: AppSettings) = mapOf(
        "theme" to snake(s.theme),
        "terminalColors" to snake(s.terminalColors),
        "terminalFont" to s.terminalFont,
        "terminalFontSize" to s.terminalFontSize,
        "interfaceSize" to snake(s.interfaceSize),
    )

    /** FollowTheme as follow_theme, the way the tools spell their choices. */
    private fun snake(value: Enum<*>) = value.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), "_").lowercase()

    // ----------------------------------------------------------------- windows

    /** Opens another canvas window showing a project, e.g. to put two projects on two monitors. */
    fun openWindow(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        openCanvasWindow.invoke(project.id) ?: throw AutomationException("Project '${project.name}' no longer exists.")
        return listWindows()
    }

    /** The canvas windows (which project each shows, which one the user works in) and the terminals in their own windows. */
    fun listWindows(): Map<String, Any?> {
        val list = projects.projects.value
        return mapOf(
            "windows" to canvasWindows.open.value.map { w ->
                mapOf("id" to w.id, "project" to list.find(w.project)?.name, "focused" to (w.id == canvasWindows.focused))
            },
            "terminalWindows" to windows.open.value.mapNotNull { w ->
                projects.findWorkspace(w.terminal)?.let { (project, workspace) -> mapOf("workspace" to workspace.title, "id" to w.terminal.value, "project" to project.name) }
            },
        )
    }

    // ----------------------------------------------------------------- agent presets

    fun listPresets(): Map<String, Any?> = mapOf("presets" to presets.library.value.presets.map(::presetView))

    fun createPreset(name: String, command: String, takesTask: Boolean, environment: Map<String, String>, passesMcp: Boolean): Map<String, Any?> =
        presetView(
            createPreset.invoke(
                name, command, environment,
                if (takesTask) TaskInput.LastArgument else TaskInput.None,
                if (passesMcp) McpInput.ClaudeConfigFile else McpInput.None,
            ),
        )

    /** Changes the given values of a preset; null leaves a value as is. */
    fun updatePreset(
        ref: String,
        name: String?,
        command: String?,
        takesTask: Boolean?,
        environment: Map<String, String>?,
        passesMcp: Boolean?,
    ): Map<String, Any?> {
        val preset = resolvePreset(ref)
        val taskInput = takesTask?.let { if (it) TaskInput.LastArgument else TaskInput.None }
        val mcpInput = passesMcp?.let { if (it) McpInput.ClaudeConfigFile else McpInput.None }
        val updated = updatePreset.invoke(preset.id, name, command, environment, taskInput, mcpInput)
            ?: throw AutomationException("Preset '${preset.name}' no longer exists.")
        return presetView(updated)
    }

    // ----------------------------------------------------------------- project MCP servers

    fun listMcpServers(projectRef: String?): Map<String, Any?> = mcpView(resolveProject(projectRef))

    /** Adds a server started by [command] (with [args] and [environment]) or one running at [url] (with [headers]). */
    fun addMcpServer(
        name: String,
        command: String?,
        args: List<String>,
        environment: Map<String, String>,
        url: String?,
        headers: Map<String, String>,
        projectRef: String?,
    ): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val server = when {
            !url.isNullOrBlank() && !command.isNullOrBlank() -> throw AutomationException("Give either command or url, not both.")
            !url.isNullOrBlank() -> McpServer.Http(name, url, headers)
            !command.isNullOrBlank() -> McpServer.Stdio(name, command, args, environment)
            else -> throw AutomationException("Give the command that starts the server, or the url it runs at.")
        }
        addMcpServer.invoke(project.id, server)?.let { throw AutomationException(it) }
        return mcpView(projects.projects.value.find(project.id)!!)
    }

    /** Changes the given values of a server; a url makes it an HTTP server, a command one started by command. */
    fun updateMcpServer(
        serverRef: String,
        name: String?,
        command: String?,
        args: List<String>?,
        environment: Map<String, String>?,
        url: String?,
        headers: Map<String, String>?,
        projectRef: String?,
    ): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val old = project.mcpServer(serverRef.trim())
            ?: throw AutomationException(noMatch(project.mcpServers, serverRef, "MCP server", "Servers of '${project.name}'") { "'${it.name}'" })
        val oldStdio = old as? McpServer.Stdio
        val oldHttp = old as? McpServer.Http
        val server = when {
            !url.isNullOrBlank() -> McpServer.Http(name ?: old.name, url, headers ?: oldHttp?.headers.orEmpty())
            !command.isNullOrBlank() || oldStdio != null -> McpServer.Stdio(
                name ?: old.name,
                command?.takeIf { it.isNotBlank() } ?: oldStdio?.command.orEmpty(),
                args ?: oldStdio?.args.orEmpty(),
                environment ?: oldStdio?.environment.orEmpty(),
            )
            else -> oldHttp!!.copy(name = name ?: old.name, headers = headers ?: oldHttp.headers)
        }
        updateMcpServer.invoke(project.id, old.name, server)?.let { throw AutomationException(it) }
        return mcpView(projects.projects.value.find(project.id)!!)
    }

    fun removeMcpServer(serverRef: String, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        if (!removeMcpServer.invoke(project.id, serverRef.trim())) {
            throw AutomationException(noMatch(project.mcpServers, serverRef, "MCP server", "Servers of '${project.name}'") { "'${it.name}'" })
        }
        return mcpView(projects.projects.value.find(project.id)!!)
    }

    fun shareAerieTools(enabled: Boolean, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        updateProjectSettings.invoke(project.id, shareAerie = enabled)
        return mcpView(projects.projects.value.find(project.id)!!)
    }

    fun deletePreset(ref: String): Map<String, Any?> {
        val preset = resolvePreset(ref)
        if (!deletePreset.invoke(preset.id)) throw AutomationException("The Shell preset cannot be deleted.")
        return mapOf("deleted" to preset.name)
    }

    /** Makes [presetRef] the preset new workspaces of a project start by default. */
    fun setDefaultPreset(presetRef: String, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val preset = resolvePreset(presetRef)
        updateProjectSettings.invoke(project.id, defaultPreset = preset.id)
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /** Sets the untracked files (e.g. `.env`) copied from the repository into every new workspace's worktree. */
    fun setWorktreeCopies(entries: List<String>, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        if (project.repoPath == null) throw AutomationException("'${project.name}' has no git repository, so its workspaces have no worktrees.")
        when (val result = updateProjectSettings.invoke(project.id, copyIntoWorktrees = entries)) {
            is UpdateProjectSettings.Result.Refused -> throw AutomationException(result.reason)
            UpdateProjectSettings.Result.NotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            UpdateProjectSettings.Result.Updated -> Unit
        }
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /**
     * Whether the computer keeps running with its lid closed; with [awake] it is changed first (on macOS the user
     * confirms in macOS's password dialog).
     */
    fun stayAwakeWithLidClosed(awake: Boolean?): Map<String, Any?> {
        val use = stayAwake ?: throw AutomationException("Not available.")
        val state = if (awake == null) use.refresh() else use(awake)
        if (!state.supported) throw AutomationException("This computer's lid setting cannot be changed from Aerie.")
        return mapOf("staysAwake" to state.staysAwake, "covers" to state.scope, "problem" to state.problem)
    }

    /** Sets the command run when a workspace of the project is force-deleted (blank clears it). */
    fun setForceDeleteCommand(command: String, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        updateProjectSettings.invoke(project.id, forceDeleteCommand = command)
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /** Sets where a project's workspaces made outside Aerie live ([folder] null or blank clears it). */
    fun setExternalWorkspaces(
        folder: String?,
        marker: String?,
        startIn: String?,
        create: String?,
        launch: String?,
        remove: String?,
        projectRef: String?,
    ): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val settings = folder?.takeIf { it.isNotBlank() }?.let {
            ExternalWorkspaces(it, marker.orEmpty(), startIn.orEmpty(), create.orEmpty(), launch.orEmpty(), remove.orEmpty())
        }
        when (val result = setExternalWorkspaces.invoke(project.id, settings)) {
            is SetExternalWorkspaces.Result.Refused -> throw AutomationException(result.reason)
            SetExternalWorkspaces.Result.NotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            SetExternalWorkspaces.Result.Updated -> Unit
        }
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /** Replaces the text in a project's terminals that becomes links (detect pattern to link), in that order. */
    fun setLinkRules(rules: Map<String, String>, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        when (val result = setLinkRules.invoke(project.id, rules.map { (detect, url) -> LinkRule(detect, url) })) {
            is SetLinkRules.Result.Refused -> throw AutomationException(result.reason)
            SetLinkRules.Result.NotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            SetLinkRules.Result.Updated -> Unit
        }
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /**
     * Replaces the buttons on a project's terminals; each map has name, text and optionally kind (type|run|script),
     * enter, icon_file / script_file (paths of files to copy in), or icon / script (names of files already kept).
     */
    fun setTerminalActions(actions: List<Map<*, *>>, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val parsed = actions.map { a ->
            val kind = (a["kind"] as? String)?.trim()?.lowercase() ?: if (a["script_file"] != null) "script" else "type"
            val icon = (a["icon_file"] as? String)?.takeIf { it.isNotBlank() }?.let { path ->
                importActionFile?.icon(path) ?: throw AutomationException("icon_file '$path' is not a picture Aerie can show (PNG, JPEG, GIF or BMP, at most 2 MB).")
            } ?: a["icon"] as? String ?: ""
            val script = (a["script_file"] as? String)?.takeIf { it.isNotBlank() }?.let { path ->
                importActionFile?.script(path) ?: throw AutomationException("script_file '$path' is not a file Aerie can keep (at most 2 MB).")
            } ?: a["script"] as? String ?: ""
            app.aerie.projects.domain.TerminalAction(
                name = a["name"] as? String ?: "", icon = icon,
                kind = app.aerie.projects.domain.TerminalAction.Kind.entries.firstOrNull { it.name.lowercase() == kind }
                    ?: throw AutomationException("kind is type, run or script, not '$kind'."),
                text = a["text"] as? String ?: "", enter = a["enter"] as? Boolean ?: true, script = script,
                shellInClaude = a["shell_in_claude"] as? Boolean ?: true,
            )
        }
        when (val result = setTerminalActions.invoke(project.id, parsed)) {
            is app.aerie.projects.application.SetTerminalActions.Result.Refused -> throw AutomationException(result.reason)
            app.aerie.projects.application.SetTerminalActions.Result.NotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            app.aerie.projects.application.SetTerminalActions.Result.Updated -> Unit
        }
        return projectView(projects.projects.value.find(project.id)!!, store(project))
    }

    /** Presses one of the project's terminal actions on a workspace; a run action waits for its command. */
    fun runTerminalAction(workspaceRef: String, action: String, projectRef: String?): Map<String, Any?> {
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        return when (val result = runTerminalAction.invoke(workspace.id, action)) {
            app.aerie.workspaces.application.RunTerminalAction.Result.Typed -> mapOf("workspace" to workspace.title, "action" to action, "typed" to true)
            is app.aerie.workspaces.application.RunTerminalAction.Result.Ran -> mapOf("workspace" to workspace.title, "action" to action, "output" to result.output.takeLast(4000))
            app.aerie.workspaces.application.RunTerminalAction.Result.NotFound ->
                throw AutomationException("No action '$action' in '${project.name}'. Actions: ${project.terminalActions.joinToString { it.name }.ifEmpty { "none" }}.")
            is app.aerie.workspaces.application.RunTerminalAction.Result.Failed -> throw AutomationException(result.reason)
        }
    }

    /**
     * A workspace's agent says how far it is. Which workspace: [workspaceRef] (id, title or its folder) or else [caller],
     * the terminal the call came from (Aerie's MCP config for workspaces sends it).
     */
    fun reportProgress(workspaceRef: String?, caller: String?, done: Int, total: Int, step: String, projectRef: String?): Map<String, Any?> {
        val workspace = when {
            !workspaceRef.isNullOrBlank() -> workspaceByFolder(workspaceRef) ?: resolveWorkspace(workspaceRef, projectRef).third
            !caller.isNullOrBlank() -> projects.findWorkspace(TerminalId(caller))?.second
                ?: throw AutomationException("The terminal this call came from is not a workspace (the master terminal has no card); pass workspace.")
            else -> throw AutomationException("Pass workspace: your workspace's id is in the AERIE_TERMINAL_ID environment variable, or give its folder.")
        }
        return when (val result = reportProgress.invoke(workspace.id, done, total, step)) {
            is app.aerie.monitoring.application.ReportProgress.Result.Reported ->
                mapOf("workspace" to workspace.title, "progress" to progressView(result.progress))
            app.aerie.monitoring.application.ReportProgress.Result.Cleared -> mapOf("workspace" to workspace.title, "progress" to null)
            is app.aerie.monitoring.application.ReportProgress.Result.Refused -> throw AutomationException(result.reason)
        }
    }

    /** The workspace whose folder (worktree or working directory) is [path] or holds it, e.g. an agent's current folder. */
    private fun workspaceByFolder(path: String): Workspace? {
        val file = runCatching { java.io.File(path.trim()).canonicalFile }.getOrNull()?.takeIf { it.isAbsolute && path.trim().length > 3 } ?: return null
        return projects.all().flatMap { (_, store) -> store.canvas.value.boards.flatMap { it.workspaces } }
            .mapNotNull { w ->
                val folder = runCatching { java.io.File(w.code?.worktreePath ?: w.config.workingDirectory).canonicalFile }.getOrNull()
                // Inside a worktree counts; a plain working directory (often a home folder) must match exactly.
                folder?.takeIf { file == it || (w.code != null && file.startsWith(it)) }?.let { w to it.path.length }
            }
            .maxByOrNull { it.second }?.first
    }

    private fun progressView(p: app.aerie.monitoring.domain.Progress) =
        mapOf("done" to p.done, "total" to p.total, "step" to p.step.ifEmpty { null })

    private fun actionView(a: app.aerie.projects.domain.TerminalAction) =
        mapOf(
            "name" to a.name, "icon" to a.icon.ifEmpty { null }, "kind" to a.kind.name.lowercase(), "text" to a.text, "enter" to a.enter,
            "script" to a.script.takeIf { a.kind == app.aerie.projects.domain.TerminalAction.Kind.Script && it.isNotEmpty() },
            "shell_in_claude" to a.shellInClaude.takeIf { a.kind == app.aerie.projects.domain.TerminalAction.Kind.Script },
        )

    /** The workspaces made outside Aerie in a project's workspaces folder, and which can be imported. */
    fun listExternalWorkspaces(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val listed = listed(project, findExternalWorkspaces.invoke(project.id))
        return mapOf(
            "project" to project.name,
            "folder" to listed.folder,
            "workspaces" to listed.workspaces.map {
                mapOf(
                    "name" to it.name, "folder" to it.folder, "checkout" to it.checkout, "branch" to it.branch,
                    "importable" to it.importable, "workspace" to it.onCanvas, "problem" to it.problem,
                )
            },
        )
    }

    /** Adds workspaces made outside Aerie to a board as external workspaces: [names], or all that can be. */
    fun importExternalWorkspaces(boardRef: String, names: List<String>?, presetRef: String?, projectRef: String?): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        val preset = presetRef?.let { resolvePreset(it) }
        return when (val result = importExternalWorkspaces.invoke(project.id, board.id, names?.takeIf { it.isNotEmpty() }, preset?.id)) {
            is ImportExternalWorkspaces.Result.NotListed -> notListed(project, result.listing)
            is ImportExternalWorkspaces.Result.Imported -> {
                val canvas = store(project).canvas.value
                mapOf(
                    "imported" to result.workspaces.mapNotNull { (_, id) -> canvas.findWorkspace(id)?.second?.let { workspaceView(it) } },
                    "skipped" to result.skipped.map { (name, reason) -> mapOf("name" to name, "reason" to reason) },
                )
            }
        }
    }

    private fun listed(project: Project, result: FindExternalWorkspaces.Result): FindExternalWorkspaces.Result.Listed =
        result as? FindExternalWorkspaces.Result.Listed ?: notListed(project, result)

    private fun notListed(project: Project, result: FindExternalWorkspaces.Result): Nothing = when (result) {
        is FindExternalWorkspaces.Result.Listed -> throw AutomationException("Could not import from ${result.folder}.")
        FindExternalWorkspaces.Result.NotSet -> throw AutomationException(
            "'${project.name}' does not say where its external workspaces are: call set_external_workspaces first.",
        )
        FindExternalWorkspaces.Result.ProjectNotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
        is FindExternalWorkspaces.Result.Failed -> throw AutomationException(result.reason)
    }

    // ----------------------------------------------------------------- queries

    fun canvas(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val canvas = store(project).canvas.value
        return mapOf(
            "project" to project.name,
            "boards" to canvas.boards.map { boardView(it) },
            "notes" to canvas.notes.map { noteView(canvas, it) },
            "background" to backgroundView(canvas.background),
        )
    }

    fun readTerminal(workspaceRef: String, projectRef: String? = null, lines: Int = 40): Map<String, Any?> {
        val workspace = resolveTerminal(workspaceRef, projectRef)
        val screen = sessions[workspace.id]?.screen?.value?.lines?.map { it.text.trimEnd() }.orEmpty()
            .dropLastWhile { it.isBlank() }
            .takeLast(lines.coerceIn(1, 500))
        return workspace.view() + ("screen" to screen.joinToString("\n"))
    }

    // ----------------------------------------------------------------- boards

    fun createBoard(title: String, projectRef: String?, x: Float? = null, y: Float? = null, autoArrange: Boolean = true): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val id = if (x != null && y != null) createBoard.invoke(WorldPoint(x, y), title, project.id) else createBoard.atFreeSpot(title, project.id)
        if (!autoArrange) arrangeBoard.setAutoArrange(id, false, project.id)
        return boardView(store(project).canvas.value.board(id) ?: throw AutomationException("Could not create the board."))
    }

    fun renameBoard(boardRef: String, title: String, projectRef: String?): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        renameBoard.invoke(board.id, title, project.id)
        return boardView(store(project).canvas.value.board(board.id)!!)
    }

    /** Deletes a board and closes its workspaces. Refuses while that would lose work, unless [discardWork]. */
    fun deleteBoard(boardRef: String, discardWork: Boolean, projectRef: String?): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        if (!discardWork) {
            val atRisk = deleteBoard.workAtRisk(board.id, project.id).filter { it.work?.isEmpty != true }
            if (atRisk.isNotEmpty()) {
                throw AutomationException(
                    "Deleting '${board.title}' would delete work that exists nowhere else. Ask the workspaces' agents to " +
                        "commit and push or merge it first, or pass discard_work: true.\n" +
                        atRisk.joinToString("\n") { risk ->
                            val work = risk.work
                            "'${risk.workspace.title}':\n" +
                                if (work == null) "Could not check for unsaved work (${risk.error}).\n" else workAtRiskText(work, risk.workspace.code!!.branch)
                        },
                )
            }
        }
        return when (val result = deleteBoard.invoke(board.id, project.id)) {
            is DeleteBoard.Result.Deleted -> mapOf(
                "deleted" to board.title,
                "closedWorkspaces" to board.workspaces.map { it.title },
                "warnings" to result.warnings.ifEmpty { null },
            )
            DeleteBoard.Result.NotFound -> throw AutomationException("'${board.title}' no longer exists.")
            is DeleteBoard.Result.Failed ->
                throw AutomationException("Could not close '${result.workspace}': ${result.reason}. The board was kept with its remaining workspaces.")
        }
    }

    fun arrangeBoard(boardRef: String, autoArrange: Boolean?, projectRef: String?): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        if (autoArrange == null) arrangeBoard.now(board.id, project.id) else arrangeBoard.setAutoArrange(board.id, autoArrange, project.id)
        return boardView(store(project).canvas.value.board(board.id)!!)
    }

    /** Makes a board collect workspaces by status ([collect]: needs_input, finished, stopped) or ordinary again (none). */
    fun setBoardRule(boardRef: String, collect: String, sendBack: Boolean, projectRef: String?): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        val what = when (collect.trim().lowercase().replace(' ', '_')) {
            "needs_input" -> Collect.NeedsInput
            "finished" -> Collect.Finished
            "stopped" -> Collect.Stopped
            "none", "" -> null
            else -> throw AutomationException("Unknown value '$collect' for sort_in. Use needs_input, finished, stopped or none.")
        }
        setBoardRule.invoke(board.id, what?.let { BoardRule(it, sendBack) }, project.id)
        return boardView(store(project).canvas.value.board(board.id)!!)
    }

    /** Changes the pattern ([pattern]: dots, grid, plain) and/or colour drawn behind a project's boards; null keeps a value. */
    fun setCanvasBackground(pattern: String?, color: String?, picture: String?, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val current = store(project).canvas.value.background
        val p = pattern?.let { ref ->
            CanvasBackground.Pattern.entries.firstOrNull { it.name.equals(ref.trim(), ignoreCase = true) }
                ?: throw AutomationException("Unknown pattern '$ref'. Use dots, grid or plain.")
        } ?: current.pattern
        val tint = if (color == null) current.tint else parseTint(color)
        setCanvasBackground.invoke(current.copy(pattern = p, tint = tint), project.id)
        if (picture != null) {
            val path = picture.takeUnless { it.trim().equals("none", ignoreCase = true) }
            when (setCanvasPicture.invoke(path, project.id)) {
                SetCanvasPicture.Result.Set -> Unit
                SetCanvasPicture.Result.NotAPicture -> throw AutomationException("'$picture' is not a picture Aerie can show (PNG, JPEG, GIF or BMP file).")
                SetCanvasPicture.Result.ProjectNotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            }
        }
        return mapOf("project" to project.name) + backgroundView(store(project).canvas.value.background)
    }

    private fun backgroundView(b: CanvasBackground) =
        mapOf("pattern" to b.pattern.name.lowercase(), "color" to b.tint?.name?.lowercase(), "picture" to (b.picture != null))

    // ----------------------------------------------------------------- notes

    /** Puts a sticky note on the canvas, at (x, y) or next to everything else, with optional checklist [items]. */
    fun createNote(title: String?, text: String, items: List<String>, x: Float?, y: Float?, width: Float?, height: Float?, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val at = if (x != null && y != null) WorldPoint(x, y) else null
        val id = createNote.invoke(at, text, project.id) ?: throw AutomationException("Could not create the note.")
        if (!title.isNullOrBlank()) renameNote.invoke(id, title, project.id)
        items.forEach { addNoteItem.invoke(id, it, project = project.id) }
        if (width != null || height != null) resizeNoteTo(id, width, height, project)
        return noteView(project, id)
    }

    /** Changes a note's text, position or size; only the given values change. */
    fun updateNote(noteRef: String, title: String?, text: String?, x: Float?, y: Float?, width: Float?, height: Float?, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        if (title != null) renameNote.invoke(note.id, title, project.id)
        if (text != null) editNoteText.replaceAll(note.id, text, project.id)
        if (x != null || y != null) moveNote.invoke(note.id, WorldPoint(x ?: note.bounds.x, y ?: note.bounds.y), project.id)
        if (width != null || height != null) resizeNoteTo(note.id, width, height, project)
        return noteView(project, note.id)
    }

    fun deleteNote(noteRef: String, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        deleteNote.invoke(note.id, project.id)
        return mapOf("deleted" to note.id.value)
    }

    fun addNoteItem(noteRef: String, text: String, description: String?, url: String?, index: Int?, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        val id = addNoteItem.invoke(note.id, text, index, project.id) ?: throw AutomationException("An item needs some text.")
        if (!description.isNullOrBlank() || !url.isNullOrBlank()) {
            editNoteItemDetails.invoke(note.id, id, TaskDetails(text, description.orEmpty(), url = url.orEmpty()), project.id)
        }
        return noteView(project, note.id)
    }

    /** Changes an item's text, description, result, link and/or tick; null leaves that part as it is. */
    fun updateNoteItem(
        noteRef: String, itemRef: String, text: String?, description: String?, result: String?, url: String?, done: Boolean?, projectRef: String?,
    ): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        val item = resolveItem(note, itemRef)
        if (text != null) {
            if (text.isBlank()) throw AutomationException("An item needs some text; use remove_note_item to remove it.")
            editNoteText.invoke(note.id, item.id, text, project.id)
        }
        if (description != null || result != null || url != null) {
            val details = TaskDetails(text ?: item.text, description ?: item.description, result ?: item.result, url ?: item.url)
            editNoteItemDetails.invoke(note.id, item.id, details, project.id)
        }
        if (done != null) toggleNoteItem.invoke(note.id, item.id, done, project.id)
        return noteView(project, note.id)
    }

    /** Moves an item to position [index] among the note's items (0 = first). */
    fun moveNoteItem(noteRef: String, itemRef: String, index: Int, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        moveNoteItem.invoke(note.id, resolveItem(note, itemRef).id, index, project.id)
        return noteView(project, note.id)
    }

    fun removeNoteItem(noteRef: String, itemRef: String, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        removeNoteItem.invoke(note.id, resolveItem(note, itemRef).id, project.id)
        return noteView(project, note.id)
    }

    /** Links an item to a workspace of the note's project so it shows that workspace's status; null [workspaceRef] unlinks. */
    fun linkNoteItem(noteRef: String, itemRef: String, workspaceRef: String?, projectRef: String?): Map<String, Any?> {
        val (project, note) = resolveNote(noteRef, projectRef)
        val item = resolveItem(note, itemRef)
        if (workspaceRef.isNullOrBlank()) {
            linkNoteItem.unlink(note.id, item.id, project.id)
        } else {
            val (workspaceProject, _, workspace) = resolveWorkspace(workspaceRef, project.id.value)
            if (workspaceProject.id != project.id) {
                throw AutomationException("'${workspace.title}' is in project '${workspaceProject.name}'; an item can only link to a workspace of its own project.")
            }
            linkNoteItem.link(note.id, item.id, workspace.id, project.id)
        }
        return noteView(project, note.id)
    }

    private fun resizeNoteTo(id: NoteId, width: Float?, height: Float?, project: Project) {
        val bounds = store(project).canvas.value.note(id)?.bounds ?: return
        resizeNote.invoke(id, WorldSize(width ?: bounds.width, height ?: bounds.height), project.id)
    }

    // ----------------------------------------------------------------- workspaces

    /**
     * Creates a workspace in a board. In a git project it gets its own branch and worktree (made in the background:
     * its setup is "preparing" until the terminal starts), or uses an [existingFolder] made outside Aerie. [presetRef] null means the project's default preset;
     * [command] replaces the preset's command line.
     */
    fun createWorkspace(
        boardRef: String,
        title: String?,
        presetRef: String?,
        task: String?,
        command: String?,
        environment: Map<String, String>,
        baseBranch: String?,
        branchName: String?,
        workingDirectory: String?,
        existingFolder: String?,
        byScript: Boolean?,
        projectRef: String?,
    ): Map<String, Any?> {
        val (project, board) = resolveBoard(boardRef, projectRef)
        val preset = presetRef?.let { resolvePreset(it) }
        val result = createWorkspace.invoke(
            CreateWorkspace.Input(
                boardId = board.id,
                title = title.orEmpty(),
                preset = preset?.id,
                task = task.orEmpty(),
                command = command,
                environment = environment,
                baseBranch = baseBranch,
                name = branchName?.trim()?.removePrefix("aerie/"),
                workingDirectory = workingDirectory?.takeIf { it.isNotBlank() } ?: board.defaultWorkingDirectory ?: "~",
                existingFolder = existingFolder,
                byScript = byScript,
                project = project.id,
            ),
        )
        val id = when (result) {
            is CreateWorkspace.Result.Created -> result.id
            CreateWorkspace.Result.ProjectNotFound -> throw AutomationException("Project '${project.name}' no longer exists.")
            CreateWorkspace.Result.BoardNotFound -> throw AutomationException("Board '${board.title}' no longer exists.")
            CreateWorkspace.Result.NoBaseBranch -> throw AutomationException("The repository has no branch to start from yet (make a first commit).")
            is CreateWorkspace.Result.Failed -> throw AutomationException("Could not create the workspace: ${result.reason}")
        }
        return workspaceView(store(project).canvas.value.findWorkspace(id)!!.second)
    }

    /**
     * Closes a workspace: stops its terminal and deletes its worktree and branch. Refuses while that would lose
     * uncommitted files or commits only its branch has, unless [discardWork]. External workspaces are only removed,
     * unless [removeWithScript] runs the project's remove command on one its script made.
     */
    fun closeWorkspace(workspaceRef: String, discardWork: Boolean, removeWithScript: Boolean, projectRef: String?, force: Boolean = false): Map<String, Any?> {
        val (_, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        if (force) {
            val forcing = forceCloseWorkspace ?: throw AutomationException("Force delete is not available.")
            return when (val result = forcing(workspace.id)) {
                is ForceCloseWorkspace.Result.Closed -> mapOf("closed" to workspace.title, "forced" to true, "warning" to result.warning)
                ForceCloseWorkspace.Result.NotFound -> throw AutomationException("'${workspace.title}' no longer exists.")
            }
        }
        val code = workspace.code?.takeIf { it.ownedByAerie }
        if (code != null && !discardWork) {
            val risk = try {
                closeWorkspace.workAtRisk(workspace.id)
            } catch (e: GitException) {
                throw AutomationException("Could not check '${workspace.title}' for unsaved work (${e.message}). Pass discard_work: true to close it anyway.")
            }
            if (!risk.isEmpty) {
                throw AutomationException(
                    "Closing '${workspace.title}' would delete work that exists nowhere else. Commit and push or merge it first, " +
                        "or pass discard_work: true.\n" +
                        workAtRiskText(risk, code.branch),
                )
            }
        }
        val removeCommand = closeWorkspace.removeCommand(workspace.id)
        return when (val result = closeWorkspace.invoke(workspace.id, removeWithScript)) {
            is CloseWorkspace.Result.Closed -> mapOf(
                "closed" to workspace.title,
                "warning" to result.warning,
                "removedBy" to removeCommand?.takeIf { removeWithScript },
                "kept" to workspace.code?.takeIf { !it.ownedByAerie && !removeWithScript }?.let {
                    "${it.worktreePath} (branch ${it.branch}): made outside Aerie, left as it is" +
                        (removeCommand?.let { line -> "; remove_with_script: true would run “$line”" } ?: "")
                },
            )
            CloseWorkspace.Result.NotFound -> throw AutomationException("'${workspace.title}' no longer exists.")
            is CloseWorkspace.Result.Failed -> throw AutomationException("Could not close '${workspace.title}': ${result.reason}")
        }
    }

    private fun workAtRiskText(risk: WorkAtRisk, branch: String): String =
        (if (risk.uncommittedFiles.isEmpty()) "" else "Uncommitted files:\n" + risk.uncommittedFiles.joinToString("\n") + "\n") +
            (if (risk.unsavedCommits.isEmpty()) "" else "Commits only on $branch:\n" + risk.unsavedCommits.joinToString("\n") + "\n")

    /** Creates a failed or missing workspace's worktree again; its terminal starts once it is ready. */
    fun retryWorkspaceSetup(workspaceRef: String, projectRef: String?): Map<String, Any?> {
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        if (!retryWorkspaceSetup.invoke(workspace.id)) {
            throw AutomationException("'${workspace.title}' does not need its worktree made again (setup is ${setupName(workspace.setup)}).")
        }
        return workspaceView(store(project).canvas.value.findWorkspace(workspace.id)!!.second)
    }

    /**
     * Types [text] into a terminal, then presses Enter if [pressEnter], then sends [keys] in order.
     * Enter goes in separately after a short pause so TUIs (Claude Code) treat it as a key, not pasted text.
     */
    fun sendInput(workspaceRef: String, text: String, pressEnter: Boolean, keys: List<String>, projectRef: String? = null): Map<String, Any?> {
        val workspace = resolveTerminal(workspaceRef, projectRef)
        requireRunning(workspace)
        if (text.isNotEmpty()) sendInput.invoke(workspace.id, text)
        if (pressEnter) {
            if (text.isNotEmpty()) Thread.sleep(150)
            sendInput.invoke(workspace.id, "\r")
        }
        keys.forEach { key ->
            val bytes = KEYS[key.trim().lowercase()] ?: throw AutomationException(
                "Unknown key '$key'. Known keys: ${KEYS.keys.joinToString()}",
            )
            Thread.sleep(60)
            sendInput.invoke(workspace.id, bytes)
        }
        return mapOf("sent" to true, "workspace" to workspace.title)
    }

    fun moveWorkspace(workspaceRef: String, toBoardRef: String, projectRef: String?): Map<String, Any?> {
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        val target = resolveBoardIn(project, toBoardRef)
        // Drop at the end of the target: below its last workspace.
        val bottom = target.workspaces.maxOfOrNull { it.position.y + it.displaySize.height } ?: Board.CONTENT_TOP
        val drop = WorldPoint(target.bounds.x + Board.PADDING, target.bounds.y + bottom + Board.PADDING)
        moveWorkspace.invoke(workspace.id, drop, workspace.displaySize, project.id)
        val (board, moved) = store(project).canvas.value.findWorkspace(workspace.id)!!
        return workspaceView(moved) + ("board" to board.title)
    }

    /** Colours a board or a workspace. [target] is tried as a board first, then as a workspace. */
    fun setColor(target: String, color: String?, projectRef: String?): Map<String, Any?> {
        val tint = parseTint(color)
        val project = resolveProject(projectRef)
        val board = runCatching { resolveBoardIn(project, target) }.getOrNull()
        if (board != null) {
            styleItems.tintBoard(board.id, tint, project.id)
            return boardView(store(project).canvas.value.board(board.id)!!)
        }
        val (owner, _, workspace) = resolveWorkspace(target, projectRef)
        styleItems.tintWorkspace(workspace.id, tint, owner.id)
        return workspaceView(store(owner).canvas.value.findWorkspace(workspace.id)!!.second)
    }

    /** Tints the background of a workspace's terminal (null or "none": the theme's terminal background). */
    fun setTerminalColor(workspaceRef: String, color: String?, projectRef: String?): Map<String, Any?> {
        val tint = parseTint(color)
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        styleItems.tintTerminal(workspace.id, tint, project.id)
        return workspaceView(store(project).canvas.value.findWorkspace(workspace.id)!!.second)
    }

    fun setCollapsed(workspaceRef: String, collapsed: Boolean, projectRef: String?): Map<String, Any?> {
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        styleItems.setCollapsed(workspace.id, collapsed, project.id)
        return workspaceView(store(project).canvas.value.findWorkspace(workspace.id)!!.second)
    }

    private fun parseTint(color: String?): Tint? {
        if (color.isNullOrBlank() || color.equals("none", true) || color.equals("default", true)) return null
        return Tint.entries.firstOrNull { it.name.equals(color.trim(), ignoreCase = true) }
            ?: throw AutomationException("Unknown colour '$color'. Use one of: ${Tint.entries.joinToString { it.name.lowercase() }}, none")
    }

    fun renameWorkspace(workspaceRef: String, title: String, projectRef: String?): Map<String, Any?> {
        val (project, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        renameWorkspace.invoke(workspace.id, title, project.id)
        return workspaceView(store(project).canvas.value.findWorkspace(workspace.id)!!.second)
    }

    /** Opens a workspace's terminal, or the master terminal, in its own window (e.g. for another monitor). */
    fun openTerminalWindow(workspaceRef: String, projectRef: String?): Map<String, Any?> {
        val target = resolveTerminal(workspaceRef, projectRef)
        when (openTerminalWindow.invoke(target.id)) {
            OpenTerminalWindow.Result.Opened, OpenTerminalWindow.Result.AlreadyOpen -> Unit
            OpenTerminalWindow.Result.NotFound -> throw AutomationException("'${target.title}' no longer exists.")
            OpenTerminalWindow.Result.CannotRun -> throw AutomationException("'${target.title}' has no terminal yet: its worktree is not ready.")
        }
        return target.view() + ("ownWindow" to true)
    }

    /** Closes a terminal's own window; it is shown on the canvas (or in the master panel) again. */
    fun closeTerminalWindow(workspaceRef: String, projectRef: String?): Map<String, Any?> {
        val target = resolveTerminal(workspaceRef, projectRef)
        if (!closeTerminalWindow.invoke(target.id)) throw AutomationException("'${target.title}' is not in its own window.")
        return target.view() + ("ownWindow" to false)
    }

    fun restartTerminal(workspaceRef: String, projectRef: String?): Map<String, Any?> {
        val (_, _, workspace) = resolveWorkspace(workspaceRef, projectRef)
        if (!workspace.canRun) throw AutomationException("'${workspace.title}' cannot start yet: its worktree is ${setupName(workspace.setup)}.")
        startSession(workspace.id, workspace.config.command, workspace.config.workingDirectory, workspace.config.environment, !workspace.config.resumesConversation)
        return workspaceView(workspace)
    }

    /**
     * Blocks until the terminal reaches one of [until] (and, if given, its screen contains [screenContains]),
     * or [timeoutSeconds] pass. Lets Claude orchestrate: start a job, wait for Needs input or Idle, read, answer.
     */
    fun waitForTerminal(
        workspaceRef: String,
        until: Set<SessionStatus>,
        screenContains: String?,
        timeoutSeconds: Int,
        projectRef: String? = null,
    ): Map<String, Any?> {
        val workspace = resolveTerminal(workspaceRef, projectRef)
        val deadline = clock.nowMillis() + timeoutSeconds.coerceIn(1, 600) * 1000L
        while (true) {
            val status = statuses.value[workspace.id]?.status
            val screenOk = screenContains.isNullOrEmpty() ||
                sessions[workspace.id]?.screen?.value?.lines?.any { it.text.contains(screenContains, ignoreCase = true) } == true
            if (status != null && status in until && screenOk) return readTerminal(workspace.id.value, lines = 30) + ("timedOut" to false)
            if (clock.nowMillis() > deadline) return readTerminal(workspace.id.value, lines = 30) + ("timedOut" to true)
            Thread.sleep(250)
        }
    }

    // ----------------------------------------------------------------- cleanup

    /** The branches named aerie/<name> and worktree folders of a project that no workspace uses. */
    fun listLeftovers(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        return when (val result = listLeftovers.invoke(project.id)) {
            is ListLeftovers.Result.Found -> mapOf(
                "project" to project.name,
                "worktreesFolder" to result.worktreesFolder,
                "leftovers" to result.leftovers.map { mapOf("name" to it.name, "branch" to it.branch, "folder" to it.folder) },
            )
            else -> throw AutomationException(leftoverProblem(project, result))
        }
    }

    /** Deletes a leftover's folder and branch; refuses while that would lose work, unless [discardWork]. */
    fun removeLeftover(name: String, discardWork: Boolean, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        return when (val result = removeLeftover.invoke(project.id, name, discardWork)) {
            is RemoveLeftover.Result.Removed -> mapOf("removed" to result.leftover.name, "branch" to result.leftover.branch, "folder" to result.leftover.folder)
            is RemoveLeftover.Result.WouldLoseWork -> throw AutomationException(
                "Removing '${result.leftover.name}' would delete work that exists nowhere else. Pass discard_work: true to delete it anyway " +
                    "(ask the user first).\n" + workAtRiskText(result.work, result.leftover.branch ?: "its branch"),
            )
            is RemoveLeftover.Result.NotALeftover -> throw AutomationException(
                "'${result.name}' is not a leftover. Leftovers: " + result.leftovers.joinToString { "'${it.name}'" }.ifEmpty { "none" },
            )
            is RemoveLeftover.Result.NotAWorktree -> throw AutomationException("${result.folder} is not a git worktree, so Aerie leaves it alone. Delete it by hand if it is not needed.")
            is RemoveLeftover.Result.Failed -> throw AutomationException("git failed: ${result.reason}")
            is RemoveLeftover.Result.NoRepository -> throw AutomationException(leftoverProblem(project, result.listing))
        }
    }

    private fun leftoverProblem(project: Project, result: ListLeftovers.Result): String = when (result) {
        ListLeftovers.Result.PlainProject -> "'${project.name}' has no git repository, so it has no branches or worktrees."
        ListLeftovers.Result.ProjectNotFound -> "Project '${project.name}' no longer exists."
        is ListLeftovers.Result.Failed -> "git failed: ${result.reason}"
        is ListLeftovers.Result.Found -> ""
    }

    // ----------------------------------------------------------------- master terminal

    /** Starts a project's master terminal again (or for the first time); the user sees it when they show it. */
    fun restartMasterTerminal(projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val id = startMaster.invoke(project.id, restart = true) ?: throw AutomationException("Project '${project.name}' no longer exists.")
        return mapOf("project" to project.name, "terminal" to id.value, "preset" to MasterTerminal.presetFor(project, presets.library.value).name)
    }

    /** Makes [presetRef] the preset a project's master terminal runs (from its next start). */
    fun setMasterPreset(presetRef: String, projectRef: String?): Map<String, Any?> {
        val project = resolveProject(projectRef)
        val preset = resolvePreset(presetRef)
        updateProjectSettings.invoke(project.id, masterPreset = preset.id)
        return mapOf(
            "project" to project.name,
            "masterPreset" to preset.name,
            "note" to "Used from the master terminal's next start (restart_master_terminal)." +
                if (preset.mcpInput == McpInput.None) " This preset does not take MCP servers, so the master will not have Aerie's tools." else "",
        )
    }

    // ----------------------------------------------------------------- lookup

    /** The project named by id or name; null or blank means the active project. */
    fun resolveProject(ref: String?): Project {
        val list = projects.projects.value
        val r = ref?.trim()?.takeIf { it.isNotEmpty() } ?: return list.active
        list.projects.firstOrNull { it.id.value == r }?.let { return it }
        return pick(list.projects, r, "project") { it.name }
            ?: throw AutomationException(noMatch(list.projects, r, "project", "Projects") { "'${it.name}' (${it.id.value})" })
    }

    fun resolveBoard(ref: String, projectRef: String?): Pair<Project, Board> {
        val project = resolveProject(projectRef)
        return project to resolveBoardIn(project, ref)
    }

    private fun resolveBoardIn(project: Project, ref: String): Board {
        val boards = store(project).canvas.value.boards
        val r = ref.trim()
        boards.firstOrNull { it.id.value == r }?.let { return it }
        return pick(boards, r, "board") { it.title }
            ?: throw AutomationException(noMatch(boards, r, "board", "Boards in '${project.name}'") { "'${it.title}' (${it.id.value})" })
    }

    /** A workspace by id (in any project) or by title (in [projectRef], else the active project), with its project and board. */
    fun resolveWorkspace(ref: String, projectRef: String?): Triple<Project, Board, Workspace> {
        val r = ref.trim()
        projects.all().forEach { (project, store) ->
            store.canvas.value.findWorkspace(TerminalId(r))?.let { (board, workspace) -> return Triple(project, board, workspace) }
        }
        val project = resolveProject(projectRef)
        val all = store(project).canvas.value.boards.flatMap { b -> b.workspaces.map { b to it } }
        val (board, workspace) = pick(all, r, "workspace") { it.second.title }
            ?: throw AutomationException(
                noMatch(all, r, "workspace", "Workspaces in '${project.name}'") { "'${it.second.title}' in '${it.first.title}' (${it.second.id.value})" },
            )
        return Triple(project, board, workspace)
    }

    /** A terminal the terminal tools act on: a workspace's, or a project's master terminal. */
    private class TerminalTarget(val id: TerminalId, val title: String, val restartTool: String, val view: () -> Map<String, Any?>)

    /**
     * The terminal [ref] names ("master", a master's id, or a workspace's id or title) and its title, whether it runs
     * or not (its conversation may still be read).
     */
    fun terminalNamed(ref: String, projectRef: String?): Pair<TerminalId, String> {
        val r = ref.trim()
        val master = MasterTerminal.projectOf(TerminalId(r))?.let { projects.projects.value.find(it) }
            ?: if (r.equals(MASTER, ignoreCase = true)) resolveProject(projectRef) else null
        if (master != null) return MasterTerminal.idOf(master.id) to "Master (${master.name})"
        val (_, _, workspace) = resolveWorkspace(r, projectRef)
        return workspace.id to workspace.title
    }

    /**
     * The terminal [ref] names: "master" (the master terminal of [projectRef], else the active project), a master
     * terminal's id, or a workspace by id or title.
     */
    private fun resolveTerminal(ref: String, projectRef: String?): TerminalTarget {
        val r = ref.trim()
        val master = MasterTerminal.projectOf(TerminalId(r))?.let { projects.projects.value.find(it) }
            ?: if (r.equals(MASTER, ignoreCase = true)) resolveProject(projectRef) else null
        if (master != null) {
            val id = MasterTerminal.idOf(master.id)
            if (sessions[id] == null) throw AutomationException("The master terminal of '${master.name}' is not running. Use restart_master_terminal to start it.")
            return TerminalTarget(id, "Master (${master.name})", "restart_master_terminal") { masterView(master) }
        }
        val (_, _, workspace) = resolveWorkspace(r, projectRef)
        return TerminalTarget(workspace.id, workspace.title, "restart_terminal") { workspaceView(workspace) }
    }

    /** A note by id, or by (part of) its first line, in [projectRef] (else the active project). */
    fun resolveNote(ref: String, projectRef: String?): Pair<Project, Note> {
        val project = resolveProject(projectRef)
        val notes = store(project).canvas.value.notes
        val r = ref.trim()
        notes.firstOrNull { it.id.value == r }?.let { return project to it }
        val note = pick(notes, r, "note") { noteName(it) }
            ?: throw AutomationException(noMatch(notes, r, "note", "Notes in '${project.name}'") { "'${noteName(it).take(40)}' (${it.id.value})" })
        return project to note
    }

    /** What a note is called: its title, else its first line. */
    private fun noteName(note: Note) = note.title.ifBlank { note.content.lineSequence().first() }

    /** A checklist item by id or by (part of) its text. */
    private fun resolveItem(note: Note, ref: String): ChecklistItem {
        val r = ref.trim()
        note.items.firstOrNull { it.id.value == r }?.let { return it }
        return pick(note.items, r, "item") { it.text }
            ?: throw AutomationException(noMatch(note.items, r, "item", "Items") { "'${it.text}' (${it.id.value})" })
    }

    /** The one item named exactly [ref], else the one whose name contains it; null if none. Throws if several match. */
    /** An agent preset by id or name ("Claude Code", "codex"). */
    fun resolvePreset(ref: String): AgentPreset {
        val presets = presets.library.value.presets
        val r = ref.trim()
        presets.firstOrNull { it.id.value == r }?.let { return it }
        return pick(presets, r, "preset") { it.name }
            ?: throw AutomationException(noMatch(presets, r, "preset", "Presets") { "'${it.name}' (${it.id.value})" })
    }

    private fun <T> pick(items: List<T>, ref: String, kind: String, name: (T) -> String): T? {
        val exact = items.filter { name(it).equals(ref, ignoreCase = true) }
        val matches = exact.ifEmpty { items.filter { name(it).contains(ref, ignoreCase = true) } }
        if (matches.size > 1) throw AutomationException("Several ${kind}s match '$ref'; use its id: " + matches.joinToString { "'${name(it)}'" })
        return matches.singleOrNull()
    }

    private fun <T> noMatch(items: List<T>, ref: String, kind: String, label: String, describe: (T) -> String) =
        "No $kind matches '$ref'. $label: " + items.joinToString(transform = describe).ifEmpty { "none yet" }

    private fun store(project: Project): CanvasStore =
        projects.canvasOf(project.id) ?: throw AutomationException("Project '${project.name}' no longer exists.")

    // ----------------------------------------------------------------- views

    private fun projectView(project: Project, store: CanvasStore): Map<String, Any?> {
        val workspaces = store.canvas.value.allWorkspaces
        return mapOf(
            "id" to project.id.value,
            "name" to project.name,
            "active" to (project.id == projects.projects.value.activeId),
            "repoPath" to project.repoPath,
            "baseBranch" to project.baseBranch,
            "defaultPreset" to presets.library.value.resolve(project.defaultPresetId).name,
            "masterPreset" to MasterTerminal.presetFor(project, presets.library.value).name,
            "copyIntoWorktrees" to project.copyIntoWorktrees,
            "forceDeleteCommand" to project.forceDeleteCommand.takeIf { it.isNotBlank() },
            "externalWorkspaces" to project.externalWorkspaces?.let {
                mapOf(
                    "folder" to it.folder, "marker" to it.marker, "startIn" to it.startIn,
                    "create" to it.create, "launch" to it.launch, "remove" to it.remove,
                )
            },
            "linkRules" to project.linkRules.map { mapOf("detect" to it.detect, "url" to it.url) },
            "terminalActions" to project.terminalActions.map(::actionView),
            "boards" to store.canvas.value.boards.size,
            "workspaces" to workspaces.size,
            "summary" to StatusSummary.of(workspaces.map { statuses.value[it.id]?.status }).text,
        )
    }

    private fun presetView(preset: AgentPreset): Map<String, Any?> = mapOf(
        "id" to preset.id.value,
        "name" to preset.name,
        "command" to preset.command,
        "takesTask" to (preset.taskInput == TaskInput.LastArgument),
        "passesMcp" to (preset.mcpInput == McpInput.ClaudeConfigFile),
        "env" to preset.environment,
    )

    private fun boardView(board: Board): Map<String, Any?> = mapOf(
        "id" to board.id.value,
        "title" to board.title,
        "autoArrange" to (board.layout == BoardLayout.Grid),
        "color" to board.tint?.name?.lowercase(),
        "autoSort" to when (board.rule?.collect) {
            Collect.NeedsInput -> "needs_input"
            Collect.Finished -> "finished"
            Collect.Stopped -> "stopped"
            null -> null
        },
        "sendBack" to board.rule?.sendBack,
        // "tasks": a task board, holding numbered tasks and text (read_task_board), never workspaces. "workspaces": the rest.
        "kind" to if (board.isTaskBoard) "tasks" else "workspaces",
        "taskBoard" to board.tasks?.let {
            mapOf("prefix" to it.prefix, "ids" to "${it.prefix}-<number>", "primary" to it.primary, "read" to "read_task_board board=${board.id.value}")
        },
    ) + if (board.isTaskBoard) emptyMap() else mapOf("workspaces" to board.workspaces.map { workspaceView(it) })

    private fun workspaceView(workspace: Workspace): Map<String, Any?> {
        val status = statuses.value[workspace.id]
        return mapOf(
            "id" to workspace.id.value,
            "title" to workspace.title,
            "status" to (status?.status?.name ?: "Starting"),
            "exitCode" to status?.exitCode,
            "command" to workspace.config.command,
            "workingDirectory" to workspace.config.workingDirectory,
            "color" to workspace.tint?.name?.lowercase(),
            "terminalColor" to workspace.terminalTint?.name?.lowercase(),
            "collapsed" to workspace.collapsed,
            "branch" to workspace.code?.branch,
            "baseBranch" to workspace.code?.baseBranch,
            // Who made its folder and branch: "aerie" (closing deletes them) or "external" (never deleted); null: plain.
            "owner" to workspace.code?.owner?.name?.lowercase(),
            // The name the project's own script made it under (see set_external_workspaces); null: not made by it.
            "slug" to workspace.code?.slug,
            "setup" to setupName(workspace.setup),
            // Being closed right now (its terminal stopping, its worktree or the script's remove command running).
            "deleting" to (workspace.id in closeWorkspace.deleting.value),
            "ownWindow" to windows.isOpen(workspace.id),
            "progress" to reportProgress.progress.value[workspace.id]?.let(::progressView),
        )
    }

    private fun masterView(project: Project): Map<String, Any?> {
        val id = MasterTerminal.idOf(project.id)
        val status = statuses.value[id]
        return mapOf(
            "id" to id.value,
            "title" to "Master",
            "project" to project.name,
            "status" to (status?.status?.name ?: "Starting"),
            "exitCode" to status?.exitCode,
            "preset" to MasterTerminal.presetFor(project, presets.library.value).name,
        )
    }

    /** Values of environment variables and headers are left out: they are often secrets. */
    private fun mcpView(project: Project): Map<String, Any?> = mapOf(
        "project" to project.name,
        "shareAerieTools" to project.shareAerie,
        "servers" to project.mcpServers.map { s ->
            when (s) {
                is McpServer.Stdio -> mapOf("name" to s.name, "command" to s.command, "args" to s.args, "envNames" to s.environment.keys.toList())
                is McpServer.Http -> mapOf("name" to s.name, "url" to s.url, "headerNames" to s.headers.keys.toList())
            }
        },
        "note" to "Agents started or restarted from now on in this project get these (if their preset passes MCP servers).",
    )

    private fun noteView(project: Project, id: NoteId): Map<String, Any?> {
        val canvas = store(project).canvas.value
        return noteView(canvas, canvas.note(id) ?: throw AutomationException("The note no longer exists."))
    }

    private fun noteView(canvas: Canvas, note: Note): Map<String, Any?> = mapOf(
        "id" to note.id.value,
        "title" to note.title,
        "content" to note.content,
        "x" to note.bounds.x,
        "y" to note.bounds.y,
        "width" to note.bounds.width,
        "height" to note.bounds.height,
        "items" to note.items.map { item ->
            mapOf(
                "id" to item.id.value,
                "text" to item.text,
                "description" to item.description,
                "result" to item.result,
                "url" to item.url,
                "done" to item.done,
                "workspace" to item.workspace?.let { canvas.findWorkspace(it)?.second }?.let { w ->
                    mapOf("id" to w.id.value, "title" to w.title, "status" to (statuses.value[w.id]?.status?.name ?: "Starting"))
                },
            )
        },
    )

    private fun setupName(setup: WorkspaceSetup): String = when (setup) {
        WorkspaceSetup.Preparing -> "preparing"
        WorkspaceSetup.Ready -> "ready"
        WorkspaceSetup.Missing -> "missing"
        is WorkspaceSetup.Failed -> "failed (${setup.reason})"
    }

    private fun requireRunning(workspace: TerminalTarget) {
        val status = statuses.value[workspace.id]?.status
        if (status == SessionStatus.Exited || status == SessionStatus.Error || sessions[workspace.id] == null) {
            throw AutomationException("'${workspace.title}' is not running (status ${status?.name ?: "unknown"}). Use ${workspace.restartTool} first.")
        }
    }

    companion object {
        /** What the terminal tools take for a project's master terminal. */
        const val MASTER = "master"

        val KEYS: Map<String, String> = linkedMapOf(
            "enter" to "\r", "escape" to "\u001b", "tab" to "\t", "shift+tab" to "\u001b[Z", "backspace" to "\u007f",
            "up" to "\u001b[A", "down" to "\u001b[B", "right" to "\u001b[C", "left" to "\u001b[D", "space" to " ",
            "ctrl+c" to "\u0003", "ctrl+d" to "\u0004", "ctrl+z" to "\u001a", "ctrl+l" to "\u000c",
        )
    }
}
