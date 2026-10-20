package app.tasker.app

import app.tasker.agents.application.CreatePreset
import app.tasker.agents.application.DeletePreset
import app.tasker.agents.application.PresetStore
import app.tasker.agents.application.UpdatePreset
import app.tasker.agents.domain.ShellSyntax
import app.tasker.agents.infrastructure.JsonPresetRepository
import app.tasker.automation.api.McpHttpServer
import app.tasker.automation.api.McpTools
import app.tasker.automation.application.TaskerAutomation
import app.tasker.automation.infrastructure.ApiSettings
import app.tasker.canvas.application.AddNoteItem
import app.tasker.canvas.application.ArrangeBoard
import app.tasker.canvas.application.AutoBoards
import app.tasker.canvas.application.SetBoardRule
import app.tasker.canvas.application.SetCanvasBackground
import app.tasker.canvas.application.SetCanvasPicture
import app.tasker.canvas.infrastructure.FileBackgroundPictures
import app.tasker.canvas.application.ChangeViewport
import app.tasker.canvas.application.CreateBoard
import app.tasker.canvas.application.CreateNote
import app.tasker.canvas.application.DeleteNote
import app.tasker.canvas.application.ConvertNoteLine
import app.tasker.canvas.application.EditNoteText
import app.tasker.canvas.application.LinkNoteItem
import app.tasker.canvas.application.MoveBoard
import app.tasker.canvas.application.MoveNote
import app.tasker.canvas.application.MoveWorkspace
import app.tasker.canvas.application.RemoveNoteItem
import app.tasker.canvas.application.RenameBoard
import app.tasker.canvas.application.RenameWorkspace
import app.tasker.canvas.application.ResizeBoard
import app.tasker.canvas.application.ResizeNote
import app.tasker.canvas.application.StyleBoardItems
import app.tasker.canvas.application.ToggleNoteItem
import app.tasker.git.infrastructure.GitCliWorktrees
import app.tasker.master.application.MasterReactsToProjects
import app.tasker.master.application.StartMasterTerminal
import app.tasker.master.domain.MasterTerminal
import app.tasker.master.infrastructure.FileMasterBriefs
import app.tasker.projects.application.AddMcpServer
import app.tasker.projects.application.AddProject
import app.tasker.projects.application.McpConfigSync
import app.tasker.projects.application.RemoveMcpServer
import app.tasker.projects.application.TaskerServer
import app.tasker.projects.application.UpdateMcpServer
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.application.RemoveProject
import app.tasker.projects.application.SwitchProject
import app.tasker.projects.application.UpdateProjectSettings
import app.tasker.projects.infrastructure.JsonMcpConfigFiles
import app.tasker.projects.infrastructure.JsonProjectRepository
import app.tasker.monitoring.application.MonitorSessions
import app.tasker.notifications.application.NotifyUser
import app.tasker.notifications.infrastructure.DesktopNotifier
import app.tasker.sessions.application.FocusSession
import app.tasker.sessions.application.SaveTranscripts
import app.tasker.sessions.application.ScrollSession
import app.tasker.sessions.application.SendInput
import app.tasker.sessions.application.SendMouse
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.SessionsReactToCanvas
import app.tasker.sessions.application.StartSession
import app.tasker.sessions.application.StopSession
import app.tasker.sessions.infrastructure.FileTranscripts
import app.tasker.sessions.infrastructure.PtyTerminalRuntime
import app.tasker.sessions.infrastructure.ShellResolver
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.Clock
import app.tasker.workspaces.application.CheckWorkspacesOnLaunch
import app.tasker.workspaces.application.CloseWorkspace
import app.tasker.workspaces.application.CreateWorkspace
import app.tasker.workspaces.application.DeleteBoard
import app.tasker.workspaces.application.ListBranches
import app.tasker.workspaces.application.ListLeftovers
import app.tasker.workspaces.application.RemoveLeftover
import app.tasker.workspaces.application.RetryWorkspaceSetup
import app.tasker.workspaces.application.WorktreeSetup
import app.tasker.windows.application.CanvasWindows
import app.tasker.windows.application.CloseCanvasWindow
import app.tasker.windows.application.CloseTerminalWindow
import app.tasker.windows.application.OpenCanvasWindow
import app.tasker.windows.application.OpenTerminalWindow
import app.tasker.windows.application.RememberWindows
import app.tasker.windows.infrastructure.JsonWindowLayoutRepository
import app.tasker.windows.application.TerminalWindows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import app.tasker.sessions.domain.TerminalPalette
import app.tasker.settings.application.SettingsStore
import app.tasker.settings.application.UpdateSettings
import app.tasker.settings.infrastructure.JsonSettingsRepository
import app.tasker.settings.infrastructure.systemIsDark

/**
 * Composition root: the only place where adapters are wired to ports and features are connected.
 */
class TaskerServices {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = EventBus()
    private val clock = Clock.System

    // Settings (how Tasker looks: theme, terminal colours and font, interface size)
    val settings = SettingsStore(JsonSettingsRepository())
    val updateSettings = UpdateSettings(settings)

    /** Whether the system uses a dark theme now; the UI keeps it current. */
    @Volatile var systemDark: Boolean = systemIsDark()
        set(value) {
            field = value
            sessions.redrawAll()
        }

    /** The terminals' colour scheme for the current settings. */
    fun terminalPalette(): TerminalPalette =
        if (settings.settings.value.darkTerminals(systemDark)) TerminalPalette.Dark else TerminalPalette.Light

    // Git
    private val git = GitCliWorktrees()

    // Projects (each has its own canvas; canvas use cases act on the active one)
    val projects = ProjectStore(JsonProjectRepository(), events, scope)
    val addProject = AddProject(projects, git)
    val switchProject = SwitchProject(projects)
    val updateProjectSettings = UpdateProjectSettings(projects)
    val removeProject = RemoveProject(projects)

    // Project MCP servers, written to one config file per project for the agents started there
    private val mcpConfigFiles = JsonMcpConfigFiles()
    private val mcpConfigSync = McpConfigSync(projects, mcpConfigFiles) { apiServer.url?.let { TaskerServer(it, apiSettings.token) } }
    val addMcpServer = AddMcpServer(projects)
    val updateMcpServer = UpdateMcpServer(projects)
    val removeMcpServer = RemoveMcpServer(projects)

    // Agent presets (one list for all projects)
    val presets = PresetStore(JsonPresetRepository())
    val createPreset = CreatePreset(presets)
    val updatePreset = UpdatePreset(presets)
    val deletePreset = DeletePreset(presets)

    // Canvas
    val createBoard = CreateBoard(projects)
    val renameBoard = RenameBoard(projects)
    val moveBoard = MoveBoard(projects)
    val resizeBoard = ResizeBoard(projects)
    val arrangeBoard = ArrangeBoard(projects)
    val styleItems = StyleBoardItems(projects)
    val setBoardRule = SetBoardRule(projects)
    val setCanvasBackground = SetCanvasBackground(projects)
    val backgroundPictures = FileBackgroundPictures()
    val setCanvasPicture = SetCanvasPicture(projects, backgroundPictures)
    val moveWorkspace = MoveWorkspace(projects)
    val renameWorkspace = RenameWorkspace(projects)
    val changeViewport = ChangeViewport(projects)

    // Notes (sticky notes with checklists on the canvas)
    val createNote = CreateNote(projects)
    val moveNote = MoveNote(projects)
    val resizeNote = ResizeNote(projects)
    val editNoteText = EditNoteText(projects)
    val deleteNote = DeleteNote(projects)
    val addNoteItem = AddNoteItem(projects)
    val convertNoteLine = ConvertNoteLine(projects)
    val toggleNoteItem = ToggleNoteItem(projects)
    val removeNoteItem = RemoveNoteItem(projects)
    val linkNoteItem = LinkNoteItem(projects)

    // Sessions
    val sessions = SessionRegistry(PtyTerminalRuntime(::terminalPalette), events, clock, scope)
    private val transcripts = FileTranscripts()
    private val saveTranscripts = SaveTranscripts(sessions, transcripts)
    val startSession: StartSession = StartSession(sessions, { apiServer.url?.let { mapOf("TASKER_API_URL" to it) } ?: emptyMap() }, transcripts)
    val stopSession = StopSession(sessions, transcripts)
    val sendInput = SendInput(sessions, clock)
    val focusSession = FocusSession(sessions)
    val scrollSession = ScrollSession(sessions)
    val sendMouse = SendMouse(sessions)

    // Workspaces (worktree + branch per workspace in git projects)
    private val shellSyntax = if (ShellResolver.isWindows) ShellSyntax.PowerShell else ShellSyntax.Posix
    private val worktreeSetup = WorktreeSetup(git, scope) { repo ->
        projects.projects.value.projects.firstOrNull { it.repoPath == repo }?.copyIntoWorktrees ?: emptyList()
    }
    val createWorkspace = CreateWorkspace(
        projects, presets, git, worktreeSetup, shellSyntax,
        mcpConfigOf = mcpConfigFiles::pathOf,
    )
    val closeWorkspace = CloseWorkspace(projects, git, stopSession)
    val deleteBoard = DeleteBoard(projects, closeWorkspace)
    val retryWorkspaceSetup = RetryWorkspaceSetup(projects, worktreeSetup)
    val listBranches = ListBranches(projects, git)
    val listLeftovers = ListLeftovers(projects, git)
    val removeLeftover = RemoveLeftover(listLeftovers, git)
    private val checkWorkspaces = CheckWorkspacesOnLaunch(projects, worktreeSetup)

    // Master terminal (one orchestrating agent per project, docked at the side)
    val startMaster = StartMasterTerminal(projects, presets, sessions, startSession, shellSyntax, FileMasterBriefs(), mcpConfigFiles::masterPathOf)

    // Windows (canvas windows, and terminals popped out of the canvas into their own windows)
    val terminalWindows = TerminalWindows()
    val openTerminalWindow = OpenTerminalWindow(projects, terminalWindows)
    val closeTerminalWindow = CloseTerminalWindow(terminalWindows)
    val canvasWindows = CanvasWindows(projects, switchProject)
    val openCanvasWindow = OpenCanvasWindow(projects, canvasWindows)
    val closeCanvasWindow = CloseCanvasWindow(canvasWindows)
    val rememberWindows = RememberWindows(projects, canvasWindows, terminalWindows, JsonWindowLayoutRepository())

    // Monitoring
    val monitor = MonitorSessions(sessions, events, clock)

    // Notifications
    @Volatile var windowActive: Boolean = true
    val notifyUser = NotifyUser(
        events = events,
        notifier = DesktopNotifier(),
        clock = clock,
        titleOf = { id ->
            val several = projects.projects.value.projects.size > 1
            projects.findWorkspace(id)?.let { (project, workspace) -> if (several) "${workspace.title} (${project.name})" else workspace.title }
                ?: MasterTerminal.projectOf(id)?.let { projects.projects.value.find(it) }?.let { if (several) "Master (${it.name})" else "Master" }
        },
        isWatching = { id -> windowActive && (sessions.focused == id || id in sessions.docked) },
    )

    // Automation API (MCP) so Claude can drive the canvas
    val apiSettings = ApiSettings()
    val automation: TaskerAutomation = TaskerAutomation(
        projects, presets, createPreset, updatePreset, deletePreset, updateProjectSettings, addMcpServer, updateMcpServer, removeMcpServer,
        addProject, switchProject, listBranches, createBoard, renameBoard, deleteBoard, arrangeBoard, styleItems,
        createNote, moveNote, resizeNote, editNoteText, deleteNote, addNoteItem, toggleNoteItem, removeNoteItem, linkNoteItem,
        createWorkspace, closeWorkspace, retryWorkspaceSetup, moveWorkspace, renameWorkspace, sessions, startSession, sendInput,
        monitor.statuses, setBoardRule, setCanvasBackground, setCanvasPicture, listLeftovers, removeLeftover, startMaster,
        terminalWindows, openTerminalWindow, closeTerminalWindow, canvasWindows, openCanvasWindow, settings, updateSettings, clock,
    )
    val apiServer: McpHttpServer = McpHttpServer(McpTools(automation), apiSettings)

    init {
        apiServer.start()
        mcpConfigSync.writeAll()
        mcpConfigSync.attach(scope)
        SessionsReactToCanvas(events, startSession, stopSession).attach(scope)
        MasterReactsToProjects(events, stopSession).attach(scope)
        monitor.attach(scope)
        AutoBoards(events, projects).attach(scope)
        canvasWindows.attach(scope)
        rememberWindows.restore()
        notifyUser.attach(scope, monitor.statuses)
        checkWorkspaces(startTerminals = ::restoreSessions)
        saveTranscripts.attach(scope)
        // A new colour scheme shows at once, not only when a terminal prints something.
        scope.launch { settings.settings.collect { sessions.redrawAll() } }
    }

    /**
     * On launch, every saved workspace (in every project) whose code is in place gets its session (and command) started
     * again, and so does every master terminal that was running when Tasker quit (it left its output behind).
     */
    private fun restoreSessions() {
        projects.all().flatMap { it.second.canvas.value.allWorkspaces }.filter { it.canRun }.forEach { startSession(it.id, it.config.command, it.config.workingDirectory, it.config.environment, !it.config.resumesConversation) }
        projects.projects.value.projects.filter { transcripts.load(MasterTerminal.idOf(it.id)) != null }.forEach { startMaster(it.id) }
    }

    fun shutdown() {
        runCatching { rememberWindows.save() }.onFailure { System.err.println("Tasker: could not save the windows: ${it.message}") }
        apiServer.stop()
        projects.flush()
        saveTranscripts()
        stopSession.all()
        scope.cancel()
    }
}
