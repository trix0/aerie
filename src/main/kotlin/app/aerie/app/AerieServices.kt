package app.aerie.app

import app.aerie.agents.application.CreatePreset
import app.aerie.agents.application.DeletePreset
import app.aerie.agents.application.PresetStore
import app.aerie.agents.application.UpdatePreset
import app.aerie.agents.domain.Conversations
import app.aerie.agents.domain.ShellSyntax
import app.aerie.agents.infrastructure.JsonPresetRepository
import app.aerie.automation.api.McpHttpServer
import app.aerie.automation.api.McpTools
import app.aerie.automation.application.AerieAutomation
import app.aerie.automation.application.SyncAutomation
import app.aerie.sync.application.ChangeSyncPassword
import app.aerie.sync.application.ConnectSync
import app.aerie.sync.application.ConversationSync
import app.aerie.sync.application.PlaceConversations
import app.aerie.sync.application.ListSyncBranches
import app.aerie.sync.application.OpenSyncRepository
import app.aerie.sync.application.PushState
import app.aerie.sync.application.RestoreState
import app.aerie.sync.application.SyncStore
import app.aerie.sync.application.UpdateSyncSettings
import app.aerie.sync.infrastructure.AesGcmSyncCipher
import app.aerie.sync.infrastructure.AppDataStateFiles
import app.aerie.sync.infrastructure.ClaudeConversationFiles
import app.aerie.sync.infrastructure.GitSyncRemote
import app.aerie.sync.infrastructure.JsonSyncSettingsRepository
import app.aerie.sync.infrastructure.ZipSnapshotCodec
import app.aerie.automation.infrastructure.ApiSettings
import app.aerie.canvas.application.AddNoteItem
import app.aerie.canvas.application.MoveNoteItem
import app.aerie.canvas.application.ArrangeBoard
import app.aerie.canvas.application.AutoBoards
import app.aerie.canvas.application.SetBoardRule
import app.aerie.canvas.application.SetCanvasBackground
import app.aerie.canvas.application.SetCanvasPicture
import app.aerie.canvas.infrastructure.FileBackgroundPictures
import app.aerie.canvas.application.ChangeViewport
import app.aerie.canvas.application.CreateBoard
import app.aerie.canvas.application.CreateNote
import app.aerie.canvas.application.DeleteNote
import app.aerie.canvas.application.ConvertNoteLine
import app.aerie.canvas.application.EditNoteText
import app.aerie.canvas.application.EditNoteItemDetails
import app.aerie.canvas.application.RenameNote
import app.aerie.canvas.application.LinkNoteItem
import app.aerie.canvas.application.MoveBoard
import app.aerie.canvas.application.MoveNote
import app.aerie.canvas.application.MoveWorkspace
import app.aerie.canvas.application.RemoveNoteItem
import app.aerie.canvas.application.RenameBoard
import app.aerie.canvas.application.RenameWorkspace
import app.aerie.canvas.application.ResizeBoard
import app.aerie.canvas.application.ResizeNote
import app.aerie.canvas.application.StyleBoardItems
import app.aerie.canvas.application.ToggleNoteItem
import app.aerie.git.infrastructure.FileDeletionLog
import app.aerie.git.infrastructure.GitCliWorktrees
import app.aerie.master.application.MasterReactsToProjects
import app.aerie.master.application.StartMasterTerminal
import app.aerie.master.domain.MasterTerminal
import app.aerie.master.infrastructure.FileMasterBriefs
import app.aerie.projects.application.AddMcpServer
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.RememberProjectRemotes
import app.aerie.projects.application.McpConfigSync
import app.aerie.projects.application.RemoveMcpServer
import app.aerie.projects.application.AerieServer
import app.aerie.projects.application.UpdateMcpServer
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.application.RemoveProject
import app.aerie.projects.application.SetExternalWorkspaces
import app.aerie.projects.application.SwitchProject
import app.aerie.projects.application.UpdateProjectSettings
import app.aerie.projects.infrastructure.JsonMcpConfigFiles
import app.aerie.projects.infrastructure.JsonProjectRepository
import app.aerie.monitoring.application.MonitorSessions
import app.aerie.notifications.application.NotifyUser
import app.aerie.notifications.infrastructure.DesktopNotifier
import app.aerie.sessions.application.FocusSession
import app.aerie.sessions.application.PacedStarts
import app.aerie.sessions.application.SaveTranscripts
import app.aerie.sessions.application.ScrollSession
import app.aerie.sessions.application.SendInput
import app.aerie.sessions.application.SendMouse
import app.aerie.sessions.application.SessionRegistry
import app.aerie.sessions.application.SessionsReactToCanvas
import app.aerie.sessions.application.StartSession
import app.aerie.sessions.application.StopSession
import app.aerie.sessions.infrastructure.FileTranscripts
import app.aerie.sessions.infrastructure.PtyTerminalRuntime
import app.aerie.sessions.infrastructure.ShellResolver
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import app.aerie.workspaces.application.CheckWorkspacesOnLaunch
import app.aerie.workspaces.application.SetUpThisComputer
import app.aerie.workspaces.application.TerminalCommands
import app.aerie.workspaces.application.CloseWorkspace
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ImportExternalWorkspaces
import app.aerie.workspaces.application.DeleteBoard
import app.aerie.workspaces.application.ListBranches
import app.aerie.workspaces.application.ListLeftovers
import app.aerie.workspaces.application.RemoveLeftover
import app.aerie.workspaces.application.RetryWorkspaceSetup
import app.aerie.workspaces.application.WorktreeSetup
import app.aerie.workspaces.infrastructure.ShellWorkspaceScript
import app.aerie.sessions.domain.InheritedEnvironment
import app.aerie.windows.application.CanvasWindows
import app.aerie.windows.application.CloseCanvasWindow
import app.aerie.windows.application.CloseTerminalWindow
import app.aerie.windows.application.OpenCanvasWindow
import app.aerie.windows.application.OpenTerminalWindow
import app.aerie.windows.application.RememberWindows
import app.aerie.windows.infrastructure.JsonWindowLayoutRepository
import app.aerie.windows.application.TerminalWindows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import app.aerie.sessions.domain.TerminalPalette
import app.aerie.settings.application.SettingsStore
import app.aerie.settings.application.UpdateSettings
import app.aerie.settings.infrastructure.JsonSettingsRepository
import app.aerie.settings.infrastructure.systemIsDark

/**
 * Composition root: the only place where adapters are wired to ports and features are connected.
 */
/** [justRestored]: a restore from the sync repository was applied at this start (this computer is set up for it). */
class AerieServices(private val justRestored: Boolean = false) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = EventBus()
    private val clock = Clock.System

    // Settings (how Aerie looks: theme, terminal colours and font, interface size)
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
    private val deletions = FileDeletionLog(clock = clock)

    // Projects (each has its own canvas; canvas use cases act on the active one)
    val projects = ProjectStore(JsonProjectRepository(), events, scope)
    val addProject = AddProject(projects, git)
    private val rememberProjectRemotes = RememberProjectRemotes(projects, git)
    val switchProject = SwitchProject(projects)
    val updateProjectSettings = UpdateProjectSettings(projects)
    val removeProject = RemoveProject(projects)
    val setLinkRules = app.aerie.projects.application.SetLinkRules(projects)
    val actionFiles = app.aerie.projects.infrastructure.FileActionFiles()
    val setTerminalActions = app.aerie.projects.application.SetTerminalActions(projects, actionFiles)
    val importActionFile = app.aerie.projects.application.ImportActionFile(actionFiles)

    // Project MCP servers, written to one config file per project for the agents started there
    private val mcpConfigFiles = JsonMcpConfigFiles()
    private val mcpConfigSync = McpConfigSync(projects, mcpConfigFiles) { apiServer.url?.let { AerieServer(it, apiSettings.token) } }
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
    val renameNote = RenameNote(projects)
    val editNoteItemDetails = EditNoteItemDetails(projects)
    val moveNoteItem = MoveNoteItem(projects)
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
    /** Which conversation each terminal's Claude was last seen writing (it moves to another on /clear or /resume). */
    private val conversationLinks = app.aerie.summaries.infrastructure.JsonConversationLinks()
    private val claudeConversationFiles = app.aerie.summaries.infrastructure.ClaudeTranscriptFiles()
    val startSession: StartSession = StartSession(
        sessions, { apiServer.url?.let { mapOf("AERIE_API_URL" to it) } ?: emptyMap() }, transcripts, ::continueLastConversation,
    )

    /** The conversation Aerie gave terminal [id] (its Claude preset starts and resumes this one). */
    private fun givenConversation(id: TerminalId): String =
        MasterTerminal.projectOf(id)?.let { MasterTerminal.conversationOf(it) } ?: Conversations.idFor(id.value)

    /**
     * [command] resuming the conversation [id]'s Claude last wrote instead of the one Aerie gave it, when the user moved
     * on (`/clear`, `/resume`) and that conversation is on this computer. Otherwise a restart would bring back the old one.
     */
    private fun continueLastConversation(id: TerminalId, command: String): String {
        val given = givenConversation(id)
        if (!command.contains(given)) return command
        runCatching { conversationOfTerminal(id) } // a restart: the Claude about to stop may have moved on just now
        val last = conversationLinks.of(id)?.takeIf { it != given && claudeConversationFiles.exists(it) } ?: return command
        return command.replace(given, last)
    }

    /** Notes which conversation every running terminal's Claude writes now, so the next start continues that one. */
    private fun noteConversations() {
        sessions.all().forEach { handle -> runCatching { conversationOfTerminal(handle.id) } }
    }
    val stopSession = StopSession(sessions, transcripts)
    val sendInput = SendInput(sessions, clock)
    val focusSession = FocusSession(sessions)
    val scrollSession = ScrollSession(sessions)
    val sendMouse = SendMouse(sessions)

    // Workspaces (worktree + branch per workspace in git projects)
    private val shellSyntax = if (ShellResolver.isWindows) ShellSyntax.PowerShell else ShellSyntax.Posix
    /** Git Bash on Windows, for project scripts and launch commands written in bash (e.g. on a Mac). */
    private val gitBash = ShellResolver.gitBash(GitCliWorktrees.findGit())
    private val workspaceScript = ShellWorkspaceScript(ShellResolver.shellCommand(), InheritedEnvironment::clean, bash = gitBash)
    private val terminalCommands = TerminalCommands(presets, shellSyntax, gitBash, mcpConfigFiles::pathOf)
    private fun projectOfRepo(repo: String) = projects.projects.value.projects.firstOrNull { it.repoPath == repo }
    private val worktreeSetup = WorktreeSetup(
        git, scope,
        copiesFor = { repo -> projectOfRepo(repo)?.copyIntoWorktrees ?: emptyList() },
        scriptOf = { repo -> projectOfRepo(repo)?.externalWorkspaces },
        script = workspaceScript,
        syntax = shellSyntax,
    )
    val createWorkspace = CreateWorkspace(
        projects, presets, git, worktreeSetup, shellSyntax,
        mcpConfigOf = mcpConfigFiles::pathOf,
        commands = terminalCommands,
    )
    val closeWorkspace = CloseWorkspace(projects, git, stopSession, deletions, workspaceScript, shellSyntax, startSession)
    val forceCloseWorkspace = app.aerie.workspaces.application.ForceCloseWorkspace(projects, git, stopSession, deletions, workspaceScript)
    val deleteBoard = DeleteBoard(projects, closeWorkspace)
    val retryWorkspaceSetup = RetryWorkspaceSetup(projects, worktreeSetup)
    /** Makes the shared state work on this computer at each start: commands for its shell, missing repositories cloned. */
    val setUpThisComputer = SetUpThisComputer(
        projects, git, terminalCommands, retryWorkspaceSetup, shellSyntax, gitBash,
        knownRemotes = { listOfNotNull(syncStore.settings.value.repoUrl) + projects.projects.value.projects.mapNotNull { it.remoteUrl } },
    )
    val listBranches = ListBranches(projects, git)
    val listLeftovers = ListLeftovers(projects, git)
    val removeLeftover = RemoveLeftover(listLeftovers, git, deletions)
    val setExternalWorkspaces = SetExternalWorkspaces(projects)
    val runTerminalAction = app.aerie.workspaces.application.RunTerminalAction(projects, sendInput, workspaceScript, shellSyntax, ShellResolver::resolveDirectory, actionFiles,
        showsClaude = { id -> app.aerie.agents.domain.ClaudeScreen.isShowing(sessions[id]?.screen?.value?.lines?.map { it.text }.orEmpty()) },
    )
    val findExternalWorkspaces = FindExternalWorkspaces(projects, git)
    val importExternalWorkspaces = ImportExternalWorkspaces(findExternalWorkspaces, createWorkspace)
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
    val reportProgress = app.aerie.monitoring.application.ReportProgress(events)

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
    /** Whether the computer keeps running with its lid closed (a system setting; Aerie only reads and changes it). */
    val stayAwake = app.aerie.power.application.StayAwakeWithLidClosed(app.aerie.power.infrastructure.SystemLidSleep.forThisComputer())
    val apiSettings = ApiSettings()

    // --- tasks: task boards' tasks (kept beside the canvas, one file per board) and opening them in workspaces
    private val taskFiles = app.aerie.tasks.infrastructure.JsonTaskListRepository()
    val taskStores = app.aerie.tasks.application.TaskStores(taskFiles, scope)
    val taskBoards = app.aerie.tasks.application.TaskBoards(projects, taskStores, clock)
    val createTaskBoard = app.aerie.tasks.application.CreateTaskBoard(projects)
    val changeTaskBoard = app.aerie.tasks.application.ChangeTaskBoard(taskBoards)
    val setPrimaryTaskBoard = app.aerie.tasks.application.SetPrimaryTaskBoard(taskBoards)
    val addTask = app.aerie.tasks.application.AddTask(taskBoards)
    val editTask = app.aerie.tasks.application.EditTask(taskBoards)
    val closeTask = app.aerie.tasks.application.CloseTask(taskBoards)
    val reopenTask = app.aerie.tasks.application.ReopenTask(taskBoards)
    val deleteTask = app.aerie.tasks.application.DeleteTask(taskBoards)
    val editTaskText = app.aerie.tasks.application.EditTaskText(taskBoards)
    val moveTaskBlock = app.aerie.tasks.application.MoveTaskBlock(taskBoards)
    val importTasks = app.aerie.tasks.application.ImportTasks(taskBoards)
    val setTaskBrief = app.aerie.tasks.application.SetTaskBrief(taskBoards, taskFiles)
    val linkTaskWorkspace = app.aerie.tasks.application.LinkTaskWorkspace(taskBoards)
    val taskWorkspaces = app.aerie.tasks.application.TaskWorkspaces(
        projects,
        statusOf = { id -> monitor.statuses.value[id]?.status },
        hasSession = { id -> sessions[id] != null },
    )
    val openTask = app.aerie.tasks.application.OpenTask(
        taskBoards, taskWorkspaces, setTaskBrief, createWorkspace, importExternalWorkspaces, git,
    ) { w -> startSession(w.id, w.config.command, w.config.workingDirectory, w.config.environment, !w.config.resumesConversation) }

    val automation: AerieAutomation = AerieAutomation(
        projects, presets, createPreset, updatePreset, deletePreset, updateProjectSettings, addMcpServer, updateMcpServer, removeMcpServer,
        addProject, switchProject, listBranches, createBoard, renameBoard, deleteBoard, arrangeBoard, styleItems,
        createNote, moveNote, resizeNote, editNoteText, renameNote, editNoteItemDetails, moveNoteItem, deleteNote, addNoteItem, toggleNoteItem, removeNoteItem, linkNoteItem,
        createWorkspace, closeWorkspace, retryWorkspaceSetup, moveWorkspace, renameWorkspace, sessions, startSession, sendInput,
        monitor.statuses, setBoardRule, setCanvasBackground, setCanvasPicture, listLeftovers, removeLeftover,
        setExternalWorkspaces, findExternalWorkspaces, importExternalWorkspaces, startMaster,
        terminalWindows, openTerminalWindow, closeTerminalWindow, canvasWindows, openCanvasWindow, settings, updateSettings, clock,
        setLinkRules, setTerminalActions, runTerminalAction, reportProgress,
        importActionFile = importActionFile,
        forceCloseWorkspace = forceCloseWorkspace,
        stayAwake = stayAwake,
    )
    // Summaries: the agents' conversations as transcripts and outlines (the Claude conversation of a workspace or master).
    // The conversation a terminal holds: the one its running Claude writes (also typed into a shell, or after /clear),
    // else the last one seen, else the one Aerie gave it.
    private val conversationOfTerminal: (TerminalId) -> String? = app.aerie.summaries.application.ConversationResolver(
        sessions::processOf,
        app.aerie.summaries.infrastructure.ClaudeSessionFiles(),
        conversationLinks,
        ::givenConversation,
    )
    val conversations = app.aerie.summaries.application.ConversationTranscripts(app.aerie.summaries.infrastructure.ClaudeTranscriptFiles(), conversationOfTerminal)
    /** Summaries written by the user's own Claude Code (`claude -p`), kept in `summaries/` in the app-data folder. */
    /** Search over many terminals' conversations (Search conversations, MCP search_conversations). */
    val searchConversations = app.aerie.summaries.application.SearchConversations(conversations)
    val summaries = app.aerie.summaries.application.WorkspaceSummaries(
        conversations,
        app.aerie.summaries.infrastructure.ClaudeCliSummarizer(java.io.File(app.aerie.shared.files.AppData.dir, "summaries/work")),
        app.aerie.summaries.infrastructure.JsonSummaryRepository(),
        conversationOfTerminal, scope, clock,
        enabled = { settings.settings.value.claudeSummaries },
        model = { settings.settings.value.summaryModel },
    )
    // Sync (an encrypted snapshot of the chosen parts, pushed to the user's own git repository)
    private val stateFiles = AppDataStateFiles()
    private val syncRemote = GitSyncRemote()
    private val syncCipher = AesGcmSyncCipher()
    private val snapshotCodec = ZipSnapshotCodec()
    val syncStore = SyncStore(JsonSyncSettingsRepository())
    val updateSync = UpdateSyncSettings(syncStore)
    val connectSync = ConnectSync(syncStore, syncRemote, syncCipher)
    /** The Claude conversations of every project's workspaces and master terminal (Settings › Sync › Claude conversations). */
    val conversationSync = ConversationSync(ClaudeConversationFiles(), snapshotCodec, syncCipher) {
        projects.all().flatMap { (project, store) ->
            store.canvas.value.allWorkspaces.flatMap { listOfNotNull(Conversations.idFor(it.id.value), conversationLinks.of(it.id)) } +
                MasterTerminal.conversationOf(project.id) + listOfNotNull(conversationLinks.of(MasterTerminal.idOf(project.id)))
        }.toSet()
    }
    val pushState = PushState(syncStore, stateFiles, snapshotCodec, syncCipher, syncRemote, clock, conversationSync) {
        rememberProjectRemotes() // the snapshot tells other computers where to clone each project from
        projects.flush()
        taskStores.flush()
        saveTranscripts()
    }
    val restoreState = RestoreState(syncStore, stateFiles, snapshotCodec, syncCipher, syncRemote, conversationSync)
    val changeSyncPassword = ChangeSyncPassword(syncStore, syncCipher, pushState)
    val listSyncBranches = ListSyncBranches(syncRemote)
    val openSyncRepository = OpenSyncRepository(syncRemote)
    private val syncAutomation = SyncAutomation(
        syncStore, updateSync, pushState, listSyncBranches, openSyncRepository, clock,
        thisComputer = setUpThisComputer, checkThisComputer = ::checkThisComputer, projectOf = { automation.resolveProject(it) },
        conversationsFound = conversationSync::found,
    )

    private val summaryAutomation = app.aerie.automation.application.SummaryAutomation(
        projects, conversations, summaries, clock,
        terminalNamed = { ref, project -> automation.terminalNamed(ref, project) },
        projectOf = { automation.resolveProject(it) },
    )

    // Sharing: a setup file for a colleague (settings, presets, projects' setup).
    private val home = System.getProperty("user.home") to java.io.File.separatorChar
    private val setupFiles = app.aerie.sharing.infrastructure.ZipSetupFiles()
    val exportSetup = app.aerie.sharing.application.ExportSetup(projects, presets, settings, actionFiles, backgroundPictures, setupFiles, clock, home)
    val importSetup = app.aerie.sharing.application.ImportSetup(
        projects, presets, updateSettings, addProject, actionFiles, backgroundPictures, setupFiles, home,
    ) { scope.launch(Dispatchers.IO) { checkThisComputer() } }
    private val sharingAutomation = app.aerie.automation.application.SharingAutomation(
        exportSetup, importSetup, presetOf = { automation.resolvePreset(it).id }, projectOf = { automation.resolveProject(it).id },
    )

    private val taskAutomation = app.aerie.automation.application.TaskAutomation(
        taskBoards, taskWorkspaces, createTaskBoard, changeTaskBoard, setPrimaryTaskBoard, addTask, editTask, closeTask, reopenTask, deleteTask,
        editTaskText, moveTaskBlock, importTasks, setTaskBrief, openTask, linkTaskWorkspace, clock,
        projectOf = { automation.resolveProject(it) },
        boardOf = { ref, project -> automation.resolveBoard(ref, project) },
        workspaceOf = { ref, project -> automation.resolveWorkspace(ref, project).third.id },
    )

    val apiServer: McpHttpServer = McpHttpServer(McpTools(automation, syncAutomation, summaryAutomation, sharingAutomation, taskAutomation), apiSettings)

    /** Checks this computer again (Settings › Sync, MCP): commands, missing repositories, Git Bash. Blocks: git runs. */
    fun checkThisComputer() {
        rememberProjectRemotes()
        setUpThisComputer.adaptCommands()
        setUpThisComputer.run(afterRestore = false)
    }

    /** Whether a restore waits for the next start. */
    val restorePending: Boolean get() = stateFiles.hasStaged()

    companion object {
        /** Moves a restore staged by [RestoreState] into place; call before anything is loaded. */
        fun applyPendingRestore(): Boolean = AppDataStateFiles().applyStaged()

        /** Puts restored Claude conversations where Claude Code looks for them; call before any terminal starts. */
        fun placeRestoredConversations(): Int = PlaceConversations(ClaudeConversationFiles())()
    }

    init {
        apiServer.start()
        mcpConfigSync.writeAll()
        mcpConfigSync.attach(scope)
        SessionsReactToCanvas(events, startSession, stopSession).attach(scope)
        app.aerie.tasks.application.TasksReactToCanvas(events, taskStores, scope).start()
        MasterReactsToProjects(events, stopSession).attach(scope)
        app.aerie.summaries.application.SummariesReactToStatus(events, summaries).attach(scope)
        monitor.attach(scope)
        reportProgress.attach(scope)
        AutoBoards(events, projects).attach(scope)
        canvasWindows.attach(scope)
        rememberWindows.restore()
        notifyUser.attach(scope, monitor.statuses)
        setUpThisComputer.adaptCommands() // before any terminal starts
        checkWorkspaces(startTerminals = ::restoreSessions)
        saveTranscripts.attach(scope)
        // Which conversation each Claude writes, noted often: a quit or crash must not lose a /clear or /resume.
        scope.launch(Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(15_000)
                noteConversations()
            }
        }
        scope.launch(Dispatchers.IO) {
            rememberProjectRemotes()
            setUpThisComputer.run(afterRestore = justRestored)
        }
        // A new colour scheme shows at once, not only when a terminal prints something.
        scope.launch { settings.settings.collect { sessions.redrawAll() } }
        scope.launch(Dispatchers.IO) { stayAwake.refresh() }
    }

    /**
     * On launch, every saved workspace (in every project) whose code is in place gets its session (and command) started
     * again, and so does every master terminal that was running when Aerie quit (it left its output behind).
     */
    private fun restoreSessions() {
        // One after another (the project on screen first), so the app stays smooth while they boot.
        val active = projects.projects.value.activeId
        val workspaces = projects.all().sortedBy { (project, _) -> if (project.id == active) 0 else 1 }
            .flatMap { it.second.canvas.value.allWorkspaces }.filter { it.canRun }
            .map { saved ->
                PacedStarts.Start(saved.id) {
                    val workspace = projects.findWorkspace(saved.id)?.second?.takeIf { it.canRun } ?: return@Start false
                    workspace.config.let { startSession(workspace.id, it.command, it.workingDirectory, it.environment, !it.resumesConversation) }
                    true
                }
            }
        val masters = projects.projects.value.projects.filter { transcripts.load(MasterTerminal.idOf(it.id)) != null }
            .map { project -> PacedStarts.Start(MasterTerminal.idOf(project.id)) { startMaster(project.id) != null } }
        scope.launch(Dispatchers.IO) { PacedStarts(sessions, clock)(workspaces + masters) }
    }

    fun shutdown() {
        runCatching { rememberWindows.save() }.onFailure { System.err.println("Aerie: could not save the windows: ${it.message}") }
        apiServer.stop()
        projects.flush()
        taskStores.flush()
        saveTranscripts()
        runCatching { noteConversations() } // before the processes (and Claude's session records) go away
        stopSession.all()
        scope.cancel()
    }
}
