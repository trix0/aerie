package app.aerie.ui

import app.aerie.agents.domain.claudeStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import app.aerie.app.AerieServices
import app.aerie.workspaces.application.CloseWorkspace
import app.aerie.workspaces.application.ForceCloseWorkspace
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.DeleteBoard
import app.aerie.master.domain.MasterTerminal
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.SetExternalWorkspaces
import app.aerie.projects.application.UpdateProjectSettings
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.Direction
import app.aerie.canvas.domain.workspaceToward
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.WorldRect
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.ui.agents.PresetsDialog
import app.aerie.ui.canvas.CanvasScreen
import app.aerie.ui.canvas.CloseWorkspaceDialog
import app.aerie.ui.canvas.DeleteBoardDialog
import app.aerie.ui.canvas.ContextMenu
import app.aerie.ui.canvas.MenuEntry
import app.aerie.ui.canvas.NewWorkspaceDialog
import app.aerie.ui.canvas.ShowBoard
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.isMac
import app.aerie.ui.common.primaryModifierLabel
import app.aerie.ui.common.pickFolder
import app.aerie.ui.master.MASTER_DEFAULT_WIDTH
import app.aerie.ui.master.MASTER_MIN_WIDTH
import app.aerie.ui.master.MasterPanel
import app.aerie.ui.sidebar.McpServersDialog
import app.aerie.ui.sidebar.ProjectSettingsDialog
import app.aerie.ui.sidebar.Sidebar
import app.aerie.ui.terminal.FocusedTerminal
import app.aerie.ui.help.ShortcutsDialog
import app.aerie.ui.settings.SettingsDialog
import app.aerie.ui.settings.SyncPusher
import app.aerie.ui.settings.SyncSection
import app.aerie.ui.settings.SyncToast
import app.aerie.ui.windows.LocalAerieWindows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Root of the UI: the sidebar and the canvas, plus menus, the maximised terminal and the new-terminal dialog on top. */
@Composable
fun AerieApp(services: AerieServices, windowId: Int, syncPusher: SyncPusher, onQuit: () -> Unit) {
    val projects by services.projects.projects.collectAsState()
    val canvasWindows by services.canvasWindows.open.collectAsState()
    // This window's project; the active one is the project of the window the user last worked in.
    val shown = canvasWindows.find { it.id == windowId }?.project?.let { projects.find(it) } ?: projects.active
    val shownId = shown.id
    val canvasStore = remember(shownId) { services.projects.canvasOf(shownId) ?: services.projects.active }
    val canvas by key(shownId) { canvasStore.canvas.collectAsState() }
    val statuses by services.monitor.statuses.collectAsState()
    val handles by services.sessions.handles.collectAsState()
    val presets by services.presets.library.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    var focused by remember { mutableStateOf<TerminalId?>(null) }
    // The keyboard selector on the canvas: after leaving a terminal (Cmd/Ctrl+Enter) the arrows move it, Enter opens.
    var selected by remember { mutableStateOf<TerminalId?>(null) }
    var addingTo by remember { mutableStateOf<AddingWorkspace?>(null) }
    var managingPresets by remember { mutableStateOf(false) }
    var showingSettings by remember { mutableStateOf(false) }
    var showingShortcuts by remember { mutableStateOf(false) }
    // Workspaces whose summary shows instead of their terminal when opened.
    val summaryOpen = remember { androidx.compose.runtime.mutableStateMapOf<TerminalId, Boolean>() }
    // The entry a summary opens at (a search hit), until it got there.
    val summaryFocus = remember { androidx.compose.runtime.mutableStateMapOf<TerminalId, String>() }
    var searchingConversations by remember { mutableStateOf(false) }
    var exportingSetup by remember { mutableStateOf(false) }
    var importingSetup by remember { mutableStateOf<app.aerie.sharing.application.OpenedSetup?>(null) }
    val appSettings by services.settings.settings.collectAsState()
    var closing by remember { mutableStateOf<TerminalId?>(null) }
    val closingNow by services.closeWorkspace.deleting.collectAsState()
    var deletingBoard by remember { mutableStateOf<BoardId?>(null) }
    var settingsFor by remember { mutableStateOf<ProjectId?>(null) }
    var mcpServersFor by remember { mutableStateOf<ProjectId?>(null) }
    var sidebarCollapsed by remember { mutableStateOf(false) }
    var showBoard by remember { mutableStateOf<ShowBoard?>(null) }
    var projectMenu by remember { mutableStateOf<Offset?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val importSetup: () -> Unit = {
        showingSettings = false
        app.aerie.ui.common.pickFileOfType("Open a setup file", app.aerie.sharing.application.SETUP_EXTENSION, "Aerie setup files")?.let { path ->
            try {
                importingSetup = services.importSetup.open(File(path))
            } catch (e: app.aerie.sharing.application.SetupException) {
                notice = e.message
            }
        }
    }
    // The master terminal: shown per project, one width for all; it has the keyboard after a click into it.
    var masterShown by remember { mutableStateOf(emptySet<ProjectId>()) }
    var masterKeys by remember { mutableStateOf(false) }
    var masterWidth by remember { mutableStateOf(MASTER_DEFAULT_WIDTH) }
    val masterId = MasterTerminal.idOf(shownId)
    val windows = LocalAerieWindows.current
    val ownWindows by windows.open.collectAsState()
    // In its own window the master leaves the panel; closing that window brings it back there.
    val masterInWindow = ownWindows.any { it.terminal == masterId }
    val showMaster = shownId in masterShown && !masterInWindow
    val scope = rememberCoroutineScope()

    val addProject: () -> Unit = {
        pickFolder("Add project: choose a folder in a git repository")?.let { folder ->
            notice = "Adding project…"
            scope.launch {
                val result = withContext(Dispatchers.IO) { services.addProject(folder) }
                notice = if (result == AddProject.Result.NotARepository) "“${File(folder).name}” is not inside a git repository." else null
            }
        }
    }

    // Projects not on screen keep running; the menu tells how many of their terminals wait for the user.
    fun waitingIn(id: ProjectId): Int =
        services.projects.canvasOf(id)?.canvas?.value?.allWorkspaces?.count { statuses[it.id]?.status == SessionStatus.NeedsInput } ?: 0

    val toggleMaster: () -> Unit = {
        val project = shownId
        if (masterInWindow) {
            windows.bringToFront(masterId)
        } else if (project in masterShown) {
            masterShown -= project
            masterKeys = false
        } else {
            scope.launch(Dispatchers.IO) { services.startMaster(project) }
            masterShown += project
            masterKeys = true
        }
    }

    val open: (TerminalId) -> Unit = {
        if (windows.isPoppedOut(it)) {
            windows.bringToFront(it)
        } else {
            focused = it
            selected = null
            masterKeys = false
        }
    }
    val close: () -> Unit = {
        // The terminal just left stays selected, so the arrow keys can go on from it.
        selected = focused?.takeIf { id -> canvas.findWorkspace(id) != null }
        focused = null
        services.focusSession.unfocus()
    }
    // The canvas holds the keyboard itself once a terminal is left or the selector starts: otherwise nothing has
    // focus after the focused terminal goes away and the arrow keys (and Enter, Esc) reach no handler.
    val canvasKeys = remember { FocusRequester() }
    LaunchedEffect(focused == null, selected != null) {
        if (focused == null) runCatching { canvasKeys.requestFocus() }
    }
    // Terminals waiting for the user: here (in canvas order) and in the other projects, which keep running unseen.
    val waitingHere = canvas.allWorkspaces.filter { statuses[it.id]?.status == SessionStatus.NeedsInput }.map { it.id }.toSet()
    val waitingElsewhere = projects.projects.filter { it.id != shownId }.flatMap { p ->
        services.projects.canvasOf(p.id)?.canvas?.value?.allWorkspaces.orEmpty()
            .filter { statuses[it.id]?.status == SessionStatus.NeedsInput }
            .map { WaitingTerminal(p.id, it.id) }
    }
    // Cmd/Ctrl+J: the next terminal that waits, here first, then in other projects (switching to that project).
    // Said when Cmd/Ctrl+J finds nothing, so the key visibly did something; it goes away by itself.
    LaunchedEffect(notice) {
        if (notice == NOTHING_WAITING) {
            delay(3000)
            if (notice == NOTHING_WAITING) notice = null
        }
    }
    val openNextWaiting: () -> Unit = {
        val next = nextWaiting(focused, shownId, canvas.allWorkspaces.map { it.id }, waitingHere, waitingElsewhere)
        if (next == null) notice = NOTHING_WAITING
        next?.let { next ->
            if (focused != null && !windows.isPoppedOut(next.terminal)) services.focusSession.unfocus()
            if (next.project != shownId) {
                notice = null
                showBoard = null
                services.canvasWindows.focus(windowId)
                services.switchProject(next.project)
            }
            open(next.terminal)
        }
    }
    // Cmd/Ctrl+J on the canvas, caught for the whole window: the Compose handler below only hears keys while something
    // inside it has the keyboard focus, which is often not the case after a click (it failed that way on macOS).
    // Not while a terminal or the master panel has the keyboard: there the key belongs to the program.
    val awtWindow = app.aerie.ui.windows.LocalAwtWindow.current
    val currentNextWaiting by androidx.compose.runtime.rememberUpdatedState(openNextWaiting)
    val onCanvas by androidx.compose.runtime.rememberUpdatedState(focused == null && !masterKeys)
    androidx.compose.runtime.DisposableEffect(awtWindow) {
        val dispatcher = java.awt.KeyEventDispatcher { e ->
            val isNextWaiting = e.id == java.awt.event.KeyEvent.KEY_PRESSED && e.keyCode == java.awt.event.KeyEvent.VK_J &&
                (if (isMac) e.isMetaDown else e.isControlDown)
            val here = awtWindow == null || e.component === awtWindow || javax.swing.SwingUtilities.getWindowAncestor(e.component) === awtWindow
            if (isNextWaiting && here && onCanvas) {
                currentNextWaiting()
                true
            } else {
                false
            }
        }
        val manager = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
        manager.addKeyEventDispatcher(dispatcher)
        onDispose { manager.removeKeyEventDispatcher(dispatcher) }
    }
    val popOut: (TerminalId) -> Unit = {
        if (focused == it) close()
        windows.popOut(it)
    }

    val workspaceProgress by services.reportProgress.progress.collectAsState()
    val actionsRunning by services.runTerminalAction.running.collectAsState()
    val terminalActions = app.aerie.ui.terminal.TerminalActions(shown.terminalActions, actionsRunning, services.actionFiles::file) { id, action ->
        scope.launch {
            val result = withContext(Dispatchers.IO) { services.runTerminalAction(id, action.name) }
            if (result is app.aerie.workspaces.application.RunTerminalAction.Result.Failed) notice = result.reason
        }
    }
    // The project's link rules (e.g. Jira keys) for every terminal of this window.
    androidx.compose.runtime.CompositionLocalProvider(app.aerie.ui.terminal.LocalLinkRules provides shown.linkRules, app.aerie.ui.terminal.LocalTerminalActions provides terminalActions, app.aerie.ui.canvas.LocalWorkspaceProgress provides workspaceProgress) {
    app.aerie.ui.common.AerieTheme {
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                val primary = if (isMac) e.isMetaPressed else e.isCtrlPressed
                val arrow = when (e.key) {
                    Key.DirectionLeft -> Direction.Left
                    Key.DirectionRight -> Direction.Right
                    Key.DirectionUp -> Direction.Up
                    Key.DirectionDown -> Direction.Down
                    else -> null
                }
                val current = selected?.takeIf { canvas.findWorkspace(it) != null }
                when {
                    focused != null || e.type != KeyEventType.KeyDown -> false
                    // Selector: arrows move it between workspaces (across boards), Enter opens, Esc ends it.
                    current != null && arrow != null && !primary -> {
                        canvas.workspaceToward(current, arrow)?.let { selected = it }
                        true
                    }
                    current != null && e.key == Key.Enter && !primary -> { open(current); true }
                    current != null && e.key == Key.Escape -> { selected = null; true }
                    // On the canvas, Cmd/Ctrl+Enter starts the selector too (on the first workspace).
                    primary && e.key == Key.Enter -> {
                        selected = current ?: canvas.allWorkspaces.firstOrNull()?.id
                        true
                    }
                    primary && e.isShiftPressed && e.key == Key.M -> { toggleMaster(); true }
                    primary && e.isShiftPressed && e.key == Key.N -> { services.openCanvasWindow(shownId); true }
                    primary && e.isShiftPressed && e.key == Key.F -> { searchingConversations = true; true }
                    primary && e.key == Key.Comma -> { showingSettings = true; true }
                    primary && e.key == Key.S -> { syncPusher.push(); true }
                    e.key == Key.F1 || primary && e.key == Key.Slash -> { showingShortcuts = true; true }
                    // Cmd+Q only on macOS, where it is the rule; elsewhere quitting stops every agent, too easy by accident.
                    isMac && primary && e.key == Key.Q -> { onQuit(); true }
                    else -> false
                }
            }.focusRequester(canvasKeys).focusable().pointerInput(Unit) {
                // Any press gives the keyboard back; a press into the master terminal takes it again (Main pass, later).
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) {
                            masterKeys = false
                            selected = null // the mouse takes over from the keyboard selector
                        }
                    }
                }
            },
        ) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(
                    project = shown,
                    canvas = canvas,
                    statuses = statuses,
                    collapsed = sidebarCollapsed,
                    notice = notice,
                    onToggle = { sidebarCollapsed = !sidebarCollapsed },
                    onOpenProjectMenu = { projectMenu = it },
                    onOpenSettings = { settingsFor = shownId },
                    onShowBoard = { showBoard = ShowBoard(it) },
                    onNewBoard = { showBoard = ShowBoard(services.createBoard.atFreeSpot(project = shownId), rename = true) },
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(AerieColors.boardBorder))
                // Keyed by project so the screen (viewport, menus, drags) starts fresh on a switch.
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    key(shownId) {
                        CanvasScreen(
                            services = services,
                            canvas = canvas,
                            project = shownId,
                            statuses = statuses,
                            handles = handles,
                            now = now,
                            defaultAgent = presets.resolve(shown.defaultPresetId).name,
                            onOpenTerminal = open,
                            selectedWorkspace = selected,
                            onPopOutTerminal = popOut,
                            onAddWorkspace = { board, preset -> addingTo = AddingWorkspace(board, preset) },
                            onManagePresets = { managingPresets = true },
                            onCloseWorkspace = { closing = it },
                            onDeleteBoard = { id ->
                                if (canvas.board(id)?.workspaces?.isEmpty() == true) services.deleteBoard(id, shownId) else deletingBoard = id
                            },
                            onStartTask = { taskBoardId, number, name ->
                                // Like a note's task: New workspace with the task filled in, linked once it is made.
                                val taskBoard = canvas.board(taskBoardId)
                                val target = taskBoard?.tasks?.workspaceBoard?.let(canvas::board) ?: taskBoard?.let { nearestBoard(canvas, it.bounds) }
                                val task = services.taskStores.get(shownId, taskBoardId).task(number)
                                if (target == null || task == null) {
                                    notice = "Create a board first: workspaces live in boards."
                                } else {
                                    val text = runCatching { services.openTask.taskText(taskBoardId, number, shownId) }.getOrDefault(task.title)
                                    addingTo = AddingWorkspace(
                                        target.id, null, text,
                                        title = "${task.id(taskBoard?.tasks?.prefix ?: "?")} · ${task.title}",
                                        taskRef = TaskRef(taskBoardId, number), name = name,
                                    )
                                }
                            },
                            onStartNoteItem = { noteId, item ->
                                val note = canvas.note(noteId)
                                val board = note?.let { nearestBoard(canvas, it.bounds) }
                                if (board == null) {
                                    notice = "Create a board first: workspaces live in boards."
                                } else {
                                    addingTo = AddingWorkspace(board.id, null, item.task, NoteItemRef(noteId, item.id), title = item.text)
                                }
                            },
                            showBoard = showBoard,
                            onBoardShown = { showBoard = null },
                            masterShown = showMaster,
                            masterStatus = statuses[masterId]?.status,
                            onToggleMaster = toggleMaster,
                            hasRepository = shown.repoPath != null,
                            onAddProject = addProject,
                            onShowShortcuts = { showingShortcuts = true },
                            waitingElsewhere = waitingElsewhere.groupingBy { it.project }.eachCount()
                                .mapNotNull { (id, n) -> projects.find(id)?.let { it.name to n } },
                            onOpenNextWaiting = openNextWaiting,
                        )
                    }
                }
                if (showMaster) {
                    key(shownId) {
                        MasterPanel(
                            projectName = shown.name,
                            presetName = MasterTerminal.presetFor(shown, presets).name,
                            handle = handles[masterId],
                            status = statuses[masterId],
                            width = masterWidth,
                            hasKeyboard = masterKeys && focused == null,
                            onTakeKeyboard = { masterKeys = true },
                            onSend = { services.sendInput(masterId, it) },
                            onPaste = { services.sendInput.paste(masterId, it) },
                            onResize = { services.focusSession.dock(masterId, it) },
                            onScroll = { services.scrollSession.by(masterId, it) },
                            onLive = { services.scrollSession.toLive(masterId) },
                            onMouse = { services.sendMouse(masterId, it) },
                            onWidthChange = { masterWidth = it.coerceIn(MASTER_MIN_WIDTH, MASTER_MAX_WIDTH) },
                            onRestart = {
                                val project = shownId
                                scope.launch(Dispatchers.IO) { services.startMaster(project, restart = true) }
                            },
                            onHide = toggleMaster,
                            onPopOut = {
                                masterKeys = false
                                windows.popOut(masterId)
                            },
                            onUndock = { services.focusSession.undock(masterId) },
                        )
                    }
                }
            }

            projectMenu?.let { at ->
                val entries = projects.projects.map { p ->
                    val waiting = waitingIn(p.id)
                    val label = (if (p.id == shownId) "✓  " else "     ") + p.name + (if (waiting > 0) "  ·  $waiting need input" else "")
                    MenuEntry.Item(label) {
                        notice = null
                        showBoard = null
                        services.canvasWindows.focus(windowId)
                        services.switchProject(p.id)
                    }
                } + MenuEntry.Divider + MenuEntry.Item("Open “${shown.name}” in a new window   ${primaryModifierLabel}Shift+N") { services.openCanvasWindow(shownId) } +
                    MenuEntry.Divider + MenuEntry.Item("Add project…", onClick = addProject) +
                    MenuEntry.Item("Settings for “${shown.name}”…") { settingsFor = shownId } +
                    MenuEntry.Item("MCP servers for “${shown.name}”…") { mcpServersFor = shownId } +
                    MenuEntry.Item("Agent presets…") { managingPresets = true } +
                    MenuEntry.Item("Search conversations…   ${primaryModifierLabel}Shift+F") { searchingConversations = true } +
                    MenuEntry.Item("Settings…   ${primaryModifierLabel},") { showingSettings = true } +
                    MenuEntry.Item("Export setup…") { exportingSetup = true } +
                    MenuEntry.Item("Import setup…", onClick = importSetup) +
                    MenuEntry.Item("Keyboard shortcuts   F1") { showingShortcuts = true } +
                    MenuEntry.Divider + MenuEntry.Item(if (isMac) "Quit Aerie   ⌘Q" else "Quit Aerie", onClick = onQuit)
                ContextMenu(at, entries) { projectMenu = null }
            }

            addingTo?.let { adding -> canvas.board(adding.board)?.let { it to adding } }?.let { (board, adding) ->
                NewWorkspaceDialog(
                    board = board,
                    project = shown,
                    presets = presets,
                    preset = presets.resolve(adding.preset ?: shown.defaultPresetId),
                    loadBranches = { services.listBranches(shownId) },
                    loadExternal = { services.findExternalWorkspaces(shownId) },
                    task = adding.task,
                    initialTitle = adding.title,
                    boards = if (adding.item != null || adding.taskRef != null) canvas.boards.filter { !it.isTaskBoard } else listOf(board),
                    initialName = adding.name,
                    onCreate = { input ->
                        addingTo = null
                        val project = shownId
                        scope.launch {
                            notice = when (val result = withContext(Dispatchers.IO) { services.createWorkspace(input.copy(project = project)) }) {
                                is CreateWorkspace.Result.Created -> {
                                    // Started from a checklist item: the item now shows the workspace's status.
                                    adding.item?.let { services.linkNoteItem.link(it.note, it.item, result.id, project) }
                                    adding.taskRef?.let { t -> runCatching { services.linkTaskWorkspace(t.board, t.number, result.id, project) } }
                                    null
                                }
                                CreateWorkspace.Result.ProjectNotFound -> "That project no longer exists."
                                CreateWorkspace.Result.BoardNotFound -> "That board no longer exists."
                                CreateWorkspace.Result.NoBaseBranch -> "The repository has no branch to start from yet. Make a first commit."
                                is CreateWorkspace.Result.Failed -> "Could not create the workspace: ${result.reason}"
                            }
                        }
                    },
                    onCancel = { addingTo = null },
                )
            }

            if (showingSettings) {
                SettingsDialog(
                    appSettings,
                    onChange = { services.updateSettings(it) },
                    onClose = { showingSettings = false },
                    sync = { SyncSection(services, onPush = syncPusher::push, onQuit = onQuit) },
                    claudeCommand = services.apiServer.url?.let { services.apiSettings.claudeCodeCommand(it) },
                    onExportSetup = { showingSettings = false; exportingSetup = true },
                    onImportSetup = importSetup,
                )
            }

            if (exportingSetup) app.aerie.ui.sharing.ExportSetupDialog(services.exportSetup) { exportingSetup = false }
            importingSetup?.let { opened ->
                app.aerie.ui.sharing.ImportSetupDialog(opened, services.importSetup, projects.projects) { importingSetup = null }
            }

            if (showingShortcuts) ShortcutsDialog { showingShortcuts = false }

            if (searchingConversations) {
                app.aerie.ui.summaries.ConversationSearchDialog(
                    projectName = projects.find(shownId)?.name ?: "This project",
                    search = { query, allProjects ->
                        val targets = services.projects.all().filter { allProjects || it.first.id == shownId }.flatMap { (project, store) ->
                            store.canvas.value.allWorkspaces.map { app.aerie.summaries.application.SearchConversations.Target(it.id, it.title, project.name) }
                        }
                        services.searchConversations(targets, query)
                    },
                    onOpen = { hit ->
                        searchingConversations = false
                        val id = hit.target.terminal
                        services.projects.findWorkspace(id)?.first?.id?.let { project ->
                            if (focused != null && !windows.isPoppedOut(id)) services.focusSession.unfocus()
                            if (project != shownId) {
                                notice = null
                                showBoard = null
                                services.canvasWindows.focus(windowId)
                                services.switchProject(project)
                            }
                            summaryOpen[id] = true
                            summaryFocus[id] = hit.entry.id
                            open(id)
                        }
                    },
                    onClose = { searchingConversations = false },
                )
            }

            val syncMessage by syncPusher.message.collectAsState()
            syncMessage?.let { SyncToast(it) }

            if (managingPresets) {
                PresetsDialog(
                    library = presets,
                    onSave = { draft ->
                        val id = draft.id
                        if (id == null) services.createPreset(draft.name, draft.command, draft.environment, draft.taskInput, draft.mcpInput).id
                        else id.also { services.updatePreset(it, draft.name, draft.command, draft.environment, draft.taskInput, draft.mcpInput) }
                    },
                    onDelete = { services.deletePreset(it) },
                    onClose = { managingPresets = false },
                )
            }

            settingsFor?.let { projects.find(it) }?.let { project ->
                ProjectSettingsDialog(
                    project = project,
                    presets = presets,
                    canRemove = projects.canRemove(project.id),
                    loadBranches = { services.listBranches(project.id) },
                    onSave = { name, baseBranch, defaultPreset, masterPreset, copies, external, linkRules, actions, forceDelete ->
                        (services.setTerminalActions(project.id, actions) as? app.aerie.projects.application.SetTerminalActions.Result.Refused)
                            ?.let { return@ProjectSettingsDialog it.reason }
                        (services.setLinkRules(project.id, linkRules) as? app.aerie.projects.application.SetLinkRules.Result.Refused)
                            ?.let { return@ProjectSettingsDialog it.reason }
                        val refused = services.setExternalWorkspaces(project.id, external) as? SetExternalWorkspaces.Result.Refused
                        if (refused != null) return@ProjectSettingsDialog refused.reason
                        val result = services.updateProjectSettings(
                            project.id, name, baseBranch, defaultPreset.id, masterPreset = masterPreset.id,
                            copyIntoWorktrees = copies.takeIf { project.repoPath != null }, forceDeleteCommand = forceDelete,
                        )
                        if (result is UpdateProjectSettings.Result.Refused) {
                            result.reason
                        } else {
                            settingsFor = null
                            null
                        }
                    },
                    onRemove = {
                        settingsFor = null
                        masterShown -= project.id
                        close()
                        showBoard = null
                        services.removeProject(project.id)
                    },
                    onOpenMcpServers = { settingsFor = null; mcpServersFor = project.id },
                    onCancel = { settingsFor = null },
                    importIcon = services.importActionFile::icon,
                    importScript = services.importActionFile::script,
                    iconFile = services.actionFiles::file,
                )
            }

            mcpServersFor?.let { projects.find(it) }?.let { project ->
                McpServersDialog(
                    project = project,
                    onSave = { server, replacing ->
                        if (replacing == null) services.addMcpServer(project.id, server) else services.updateMcpServer(project.id, replacing, server)
                    },
                    onRemove = { services.removeMcpServer(project.id, it) },
                    onShareAerie = { services.updateProjectSettings(project.id, shareAerie = it) },
                    onClose = { mcpServersFor = null },
                )
            }

            closing?.let { canvas.findWorkspace(it) }?.let { (_, workspace) ->
                CloseWorkspaceDialog(
                    workspace = workspace,
                    loadWorkAtRisk = { services.closeWorkspace.workAtRisk(workspace.id) },
                    removeCommand = services.closeWorkspace.removeCommand(workspace.id),
                    onDelete = { removeWithScript ->
                        closing = null
                        if (focused == workspace.id) close()
                        scope.launch {
                            notice = when (val result = withContext(Dispatchers.IO) { services.closeWorkspace(workspace.id, removeWithScript) }) {
                                is CloseWorkspace.Result.Closed -> result.warning
                                CloseWorkspace.Result.NotFound -> null
                                is CloseWorkspace.Result.Failed -> null // shown over its terminal, which runs again
                            }
                        }
                    },
                    onForceDelete = {
                        closing = null
                        if (focused == workspace.id) close()
                        scope.launch {
                            services.closeWorkspace.dismissFailure(workspace.id)
                            notice = when (val result = withContext(Dispatchers.IO) { services.forceCloseWorkspace(workspace.id) }) {
                                is ForceCloseWorkspace.Result.Closed -> result.warning
                                ForceCloseWorkspace.Result.NotFound -> null
                            }
                        }
                    },
                    onCancel = { closing = null },
                    stillDeleting = workspace.id in closingNow,
                    forceDeleteCommand = services.forceCloseWorkspace.command(workspace.id),
                )
            }

            deletingBoard?.let { canvas.board(it) }?.let { board ->
                DeleteBoardDialog(
                    board = board,
                    loadWorkAtRisk = { services.deleteBoard.workAtRisk(board.id, shownId) },
                    onDelete = {
                        deletingBoard = null
                        if (board.workspaces.any { it.id == focused }) close()
                        val project = shownId
                        scope.launch {
                            notice = when (val result = withContext(Dispatchers.IO) { services.deleteBoard(board.id, project) }) {
                                is DeleteBoard.Result.Deleted -> result.warnings.joinToString("\n").ifEmpty { null }
                                DeleteBoard.Result.NotFound -> null
                                is DeleteBoard.Result.Failed ->
                                    "Could not close “${result.workspace}”: ${result.reason}. The board was kept with its remaining workspaces."
                            }
                        }
                    },
                    onCancel = { deletingBoard = null },
                )
            }

            focused?.let { canvas.findWorkspace(it) }?.let { (_, workspace) ->
                FocusedTerminal(
                    workspace = workspace,
                    handle = handles[workspace.id],
                    status = statuses[workspace.id],
                    onSend = { services.sendInput(workspace.id, it) },
                    onPaste = { services.sendInput.paste(workspace.id, it) },
                    onResize = { services.focusSession.focus(workspace.id, it) },
                    onScroll = { services.scrollSession.by(workspace.id, it) },
                    onLive = { services.scrollSession.toLive(workspace.id) },
                    onMouse = { services.sendMouse(workspace.id, it) },
                    onPopOut = { popOut(workspace.id) },
                    onClose = close,
                    waitingOthers = canvas.allWorkspaces.filter { it.id in waitingHere && it.id != workspace.id }.map { it.title } +
                        waitingElsewhere.mapNotNull { w ->
                            val title = services.projects.canvasOf(w.project)?.canvas?.value?.findWorkspace(w.terminal)?.second?.title
                            projects.find(w.project)?.let { p -> "${p.name} › ${title ?: "terminal"}" }
                        },
                    onNextWaiting = openNextWaiting,
                    summaryOpen = summaryOpen[workspace.id] == true,
                    onToggleSummary = { summaryOpen[workspace.id] = summaryOpen[workspace.id] != true },
                    summary = { modifier ->
                        WorkspaceSummary(services, workspace, appSettings.claudeSummaries, modifier, summaryFocus[workspace.id]) { summaryFocus.remove(workspace.id) }
                    },
                )
            }
        }
    }
    }
}

/**
 * The New workspace dialog is open for [board], with [preset] picked (null: the project's default) and [task] and
 * [title] filled in. When it was opened from a checklist [item], that item gets linked to the new workspace.
 */
private data class AddingWorkspace(
    val board: BoardId,
    val preset: PresetId?,
    val task: String = "",
    val item: NoteItemRef? = null,
    /** Opened from a task board's task: that task gets linked to the new workspace. */
    val taskRef: TaskRef? = null,
    /** The name proposed for its branch and folder; null: made from the title. */
    val name: String? = null,
    val title: String = "",
)

private val MASTER_MAX_WIDTH = 1400.dp

private val NOTHING_WAITING = "No terminal is waiting for your input right now (${primaryModifierLabel}J opens the next one that is)."

private data class NoteItemRef(val note: NoteId, val item: NoteItemId)

private data class TaskRef(val board: BoardId, val number: Int)

/** The board whose centre is closest to [rect]'s centre; null when there are no boards. */
private fun nearestBoard(canvas: Canvas, rect: WorldRect): Board? {
    fun dist(b: Board): Float {
        val dx = (b.bounds.x + b.bounds.width / 2) - (rect.x + rect.width / 2)
        val dy = (b.bounds.y + b.bounds.height / 2) - (rect.y + rect.height / 2)
        return dx * dx + dy * dy
    }
    return canvas.boards.filter { !it.isTaskBoard }.minByOrNull(::dist)
}

/** The summary view of terminal [id]: its conversation, outline and Claude summary, kept up to date while shown. */
@Composable
private fun WorkspaceSummary(
    services: AerieServices,
    workspace: app.aerie.canvas.domain.Workspace,
    enabled: Boolean,
    modifier: Modifier,
    focusEntry: String? = null,
    onFocused: () -> Unit = {},
) {
    val id = workspace.id
    val all by services.summaries.all.collectAsState()
    val key = remember(id) { services.summaries.idOf(id) }
    androidx.compose.runtime.DisposableEffect(id) {
        services.summaries.shown(id, true)
        onDispose { services.summaries.shown(id, false) }
    }
    val state = all[key] ?: remember(id) { services.summaries.stateOf(id) }
    app.aerie.ui.summaries.SummarySplit(
        id, { services.conversations.refresh(id) }, modifier, focusEntry = focusEntry, onFocused = onFocused,
        noConversation = noConversationNote(services, workspace),
        claude = app.aerie.ui.summaries.ClaudeSummary(
            state, enabled,
            onUpdate = { services.summaries.update(id) },
            onKeep = { services.summaries.setKeep(id, it) },
            onAsk = { services.summaries.summarizeAbout(id, it) },
        ),
    )
}

/** Why [workspace] has no conversation to show: Claude has not run here yet, or it runs something else. */
private fun noConversationNote(services: AerieServices, workspace: app.aerie.canvas.domain.Workspace): Pair<String, String> {
    val preset = workspace.config.recipe?.preset?.let { services.presets.library.value.find(it) }
    val claude = workspace.config.resumesConversation || preset?.claudeStyle == true
    return if (claude) {
        "No conversation on this computer" to
            "Claude has not run in this workspace on this computer yet" +
            (if (!workspace.canRun) ", and its code is not here (Settings › Sync › This computer)" else "") +
            ". A conversation from another computer arrives with Settings › Sync › Claude conversations, once that computer has pushed it."
    } else {
        "Nothing to summarize yet" to
            "This workspace runs ${preset?.name ?: "a plain shell"}. Start Claude Code in it (type claude) and its conversation " +
            "shows here; plain shells and other agents get a limited summary later."
    }
}
