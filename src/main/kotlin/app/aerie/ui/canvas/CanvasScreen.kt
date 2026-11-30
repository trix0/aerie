package app.aerie.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.aerie.app.AerieServices
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.BoardLayout
import app.aerie.canvas.domain.BoardRule
import app.aerie.canvas.domain.CanvasBackground
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.lerp
import app.aerie.canvas.domain.Collect
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.SnapGuide
import app.aerie.canvas.domain.Viewport
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.sessions.application.SessionHandle
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.pickPicture
import app.aerie.ui.terminal.copyToClipboard
import app.aerie.ui.common.primaryModifierLabel
import app.aerie.ui.common.swallowPointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

/** A request (from the sidebar) to bring a board on screen, and optionally start renaming it. */
data class ShowBoard(val id: BoardId, val rename: Boolean = false)

/**
 * The infinite canvas. Right-click for menus, drag empty space or scroll to pan, Cmd/Ctrl + scroll to zoom.
 * Zoom buttons top left (next to the sidebar), minimap on the right.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CanvasScreen(
    services: AerieServices,
    canvas: Canvas,
    /** The project this window shows; every change goes to its canvas. */
    project: ProjectId,
    statuses: Map<TerminalId, StatusInfo>,
    handles: Map<TerminalId, SessionHandle>,
    now: Long,
    /** Name of the project's default preset, shown on each board's "+ …" button. */
    defaultAgent: String,
    onOpenTerminal: (TerminalId) -> Unit,
    /** The keyboard selector's workspace (arrow keys after leaving a terminal); null: none. Kept on screen. */
    selectedWorkspace: TerminalId?,
    onPopOutTerminal: (TerminalId) -> Unit,
    onAddWorkspace: (BoardId, PresetId?) -> Unit,
    onManagePresets: () -> Unit,
    onCloseWorkspace: (TerminalId) -> Unit,
    onDeleteBoard: (BoardId) -> Unit,
    /** Open on a task with no workspace: New workspace with the task (task board, number, proposed name), linked after. */
    onStartTask: (BoardId, Int, String?) -> Unit,
    /** "Start" on an unlinked checklist item: New workspace with the item as its task. */
    onStartNoteItem: (NoteId, ChecklistItem) -> Unit,
    showBoard: ShowBoard?,
    onBoardShown: () -> Unit,
    /** Whether the master terminal is shown, and its status (null: not started). */
    masterShown: Boolean,
    masterStatus: SessionStatus?,
    onToggleMaster: () -> Unit,
    /** For the "Get started" card: whether the project has a repository, and its buttons. */
    hasRepository: Boolean,
    onAddProject: () -> Unit,
    onShowShortcuts: () -> Unit,
    /** Other projects with terminals waiting for the user: their name and how many. */
    waitingElsewhere: List<Pair<String, Int>> = emptyList(),
    /** Opens the next terminal waiting for the user (here first, then in other projects). */
    onOpenNextWaiting: () -> Unit = {},
) {
    val density = LocalDensity.current.density
    var viewport by remember { mutableStateOf(canvas.viewport) }
    var canvasSize by remember { mutableStateOf(IntSize(1200, 800)) }
    var newBoardId by remember { mutableStateOf<BoardId?>(null) }
    var draggingWorkspace by remember { mutableStateOf<TerminalId?>(null) }
    var dragCenter by remember { mutableStateOf<WorldPoint?>(null) }
    var menu by remember { mutableStateOf<CanvasMenu?>(null) }
    // The task whose details are open (a checklist item of a note).
    var taskDetails by remember { mutableStateOf<Pair<NoteId, NoteItemId>?>(null) }
    var lastPress by remember { mutableStateOf(Offset.Zero) }
    var guides by remember { mutableStateOf(emptyList<SnapGuide>()) }
    // The task board dialog that is open (new task board, settings, closing, details, opening a task).
    var taskUi by remember { mutableStateOf<TaskUi?>(null) }
    val taskScope = androidx.compose.runtime.rememberCoroutineScope()

    // Canvas size in canvas units at zoom 1 (dp).
    val screenW = canvasSize.width / density
    val screenH = canvasSize.height / density
    val snapThreshold = SNAP_PX / viewport.zoom

    fun fit(area: WorldRect, maxZoom: Float) {
        val zoom = minOf((screenW - 2 * FIT_MARGIN) / area.width, (screenH - 2 * FIT_MARGIN) / area.height)
            .coerceIn(Viewport.MIN_ZOOM, maxZoom)
        viewport = Viewport(
            panX = (screenW - area.width * zoom) / 2f - area.x * zoom,
            panY = (screenH - area.height * zoom) / 2f - area.y * zoom,
            zoom = zoom,
        )
    }

    fun fitAll() {
        val rects = canvas.boards.map { it.bounds } + canvas.notes.map { it.bounds }
        if (rects.isEmpty()) viewport = Viewport() else fit(unionOf(rects), 1.25f)
    }

    fun showWorkspace(id: TerminalId) {
        // The canvas as it is now: a workspace just made is not in this screen's [canvas] yet.
        val now = services.projects.canvasOf(project)?.canvas?.value ?: canvas
        val (board, workspace) = now.findWorkspace(id) ?: return
        fit(board.worldRectOf(workspace), 1f)
    }

    /** Opens task [number] of task board [board] (git runs, so off the UI thread) and shows what it needs next. */
    fun openTaskAsync(board: BoardId, number: Int, request: OpenRequest) {
        taskUi = (taskUi as? TaskUi.Open)?.copy(busy = true, request = request) ?: TaskUi.Open(board, number, null, busy = true, request = request)
        taskScope.launch {
            val step = try {
                val result = withContext(Dispatchers.IO) {
                    services.openTask(board, number, request.slug, request.workspaceBoard, request.adopt, request.ignoreCandidates, project, createIfMissing = false)
                }
                openStepOf(result, request, onOpenTerminal, { showWorkspace(it) }) { name -> onStartTask(board, number, name) }
            } catch (e: app.aerie.tasks.domain.TaskException) {
                OpenStep.Message(e.message ?: "It could not be opened.", app.aerie.ui.common.NoticeKind.Error)
            }
            taskUi = step?.let { TaskUi.Open(board, number, it, busy = false, request = request) }
        }
    }

    // Keyed on the boards too: a board just created from the sidebar reaches this screen a moment after the request.
    LaunchedEffect(showBoard, canvas.boards) {
        val request = showBoard ?: return@LaunchedEffect
        val board = canvas.board(request.id) ?: return@LaunchedEffect
        fit(board.bounds, 1f)
        if (request.rename) newBoardId = board.id
        onBoardShown()
    }

    fun centerOn(p: WorldPoint) {
        viewport = viewport.copy(panX = screenW / 2f - p.x * viewport.zoom, panY = screenH / 2f - p.y * viewport.zoom)
    }

    // The background picture, read off the UI thread; it stays put while the canvas pans and zooms.
    val pictureName = canvas.background.picture
    val picture by produceState<ImageBitmap?>(null, pictureName) {
        value = pictureName?.let { name -> withContext(Dispatchers.IO) { loadPicture(services, name) } }
    }

    // The selector moved to a workspace off screen (or partly): bring it to the middle, at the same zoom.
    LaunchedEffect(selectedWorkspace) {
        val id = selectedWorkspace ?: return@LaunchedEffect
        val (board, workspace) = canvas.findWorkspace(id) ?: return@LaunchedEffect
        val r = board.worldRectOf(workspace)
        val left = r.x * viewport.zoom + viewport.panX
        val top = r.y * viewport.zoom + viewport.panY
        val inView = left >= 0 && top >= 0 && left + r.width * viewport.zoom <= screenW && top + r.height * viewport.zoom <= screenH
        if (!inView) centerOn(WorldPoint(r.x + r.width / 2, r.y + r.height / 2))
    }

    LaunchedEffect(viewport) {
        delay(400)
        services.changeViewport(viewport, project = project)
    }

    Box(
        Modifier
            .fillMaxSize()
            // The view never moves when the window changes size (a monitor plugged in or out, another screen): a canvas
            // point stays at the same spot from the top-left corner, so boards and cards stay where they were. Keeping
            // the middle in place instead (tried 2026-11-01) made everything jump while macOS moved the windows.
            .onSizeChanged { px -> canvasSize = px }
            .background(baseColor(canvas.background))
            .clipToBounds()
            .drawBehind {
                picture?.let { drawPicture(it, baseColor(canvas.background)) }
                drawPattern(canvas.background.pattern, viewport, density)
            }
            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> lastPress = e.changes.first().position }
            .onPointerEvent(PointerEventType.Press) { e ->
                if (e.buttons.isSecondaryPressed && e.changes.none { it.isConsumed }) {
                    val p = e.changes.first().position
                    menu = CanvasMenu(p, viewport.toWorld(p.x / density, p.y / density), board = null, terminal = null)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    viewport = viewport.pannedBy(amount.x / density, amount.y / density)
                }
            }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.first()
                val delta = change.scrollDelta
                val mods = event.keyboardModifiers
                // A note's text (or anything else that scrolls) took the wheel: the canvas does not pan (zoom still works).
                if (change.isConsumed && !(mods.isCtrlPressed || mods.isMetaPressed)) return@onPointerEvent
                viewport = if (mods.isCtrlPressed || mods.isMetaPressed) {
                    val factor = if (delta.y < 0) 1.1f else 1f / 1.1f
                    viewport.zoomedAt(change.position.x / density, change.position.y / density, factor)
                } else {
                    viewport.pannedBy(-delta.x * SCROLL_SPEED, -delta.y * SCROLL_SPEED)
                }
            },
    ) {
        val deleting by services.closeWorkspace.deleting.collectAsState()
        val closeFailures by services.closeWorkspace.failures.collectAsState()
        // Where the dragged workspace would land: the board under its centre, other than its own.
        val dragSource = draggingWorkspace?.let { canvas.findWorkspace(it)?.first }
        val dropTarget = dragSource?.let { source -> dragCenter?.let { canvas.boardAt(it, except = source.id) } }?.takeUnless { it.isTaskBoard }
        val projectNow = services.projects.projects.value.find(project)
        canvas.boards.forEach { board ->
            if (board.isTaskBoard) {
                key(board.id.value) {
                    val tasks by services.taskStores.flow(project, board.id).collectAsState()
                    WorldItem(board.bounds, viewport, Modifier.zIndex(board.layer.toFloat())) {
                        TaskBoardView(
                            board = board,
                            tasks = tasks,
                            problem = services.taskStores.problemOf(project, board.id),
                            // Only open tasks: their workspace is what matters (and each lookup reads the canvas live).
                            workspaceOf = { t -> if (t.state.closed || projectNow == null) null else services.taskWorkspaces.of(projectNow, t) },
                            now = now,
                            startEditing = board.id == newBoardId,
                            actions = taskBoardActions(
                                services, project, board, statuses, snapThreshold,
                                onGuides = { guides = it },
                                onRenamed = { newBoardId = null },
                                onDeleteBoard = { onDeleteBoard(board.id) },
                                onMenu = { menu = menuAt(lastPress, viewport, density, board = board.id) },
                                onDialog = { taskUi = it },
                                onOpen = { t -> taskUi = null; openTaskAsync(board.id, t.number, OpenRequest()) },
                                onShowWorkspace = { showWorkspace(it) },
                            ),
                        )
                    }
                }
                return@forEach
            }
            key(board.id.value) {
                val holdsDraggedWorkspace = board.id == dragSource?.id
                WorldItem(board.bounds, viewport, Modifier.zIndex(if (holdsDraggedWorkspace) DRAGGING_Z else board.layer.toFloat())) {
                    BoardView(
                        board = board,
                        statuses = statuses,
                        handles = handles,
                        now = now,
                        startEditing = board.id == newBoardId,
                        defaultAgent = defaultAgent,
                        deleting = deleting,
                        closeFailures = closeFailures,
                        onDismissCloseFailure = services.closeWorkspace::dismissFailure,
                        drop = when {
                            dragSource == null || holdsDraggedWorkspace -> BoardDrop.None
                            board.id == dropTarget?.id -> BoardDrop.Target
                            else -> BoardDrop.Available
                        },
                        holdsDragged = holdsDraggedWorkspace,
                        selected = selectedWorkspace,
                        actions = BoardActions(
                            onDragTo = { origin -> guides = services.moveBoard.dragTo(board.id, origin, snapThreshold, project = project) },
                            onResize = { start, edges, dx, dy -> guides = services.resizeBoard.drag(board.id, start, edges, dx, dy, snapThreshold, project = project) },
                            onGestureEnd = { guides = emptyList() },
                            onFront = { services.moveBoard.bringToFront(board.id, project = project) },
                            onRename = { services.renameBoard(board.id, it, project = project); newBoardId = null },
                            onDelete = { onDeleteBoard(board.id) },
                            onAddWorkspace = { onAddWorkspace(board.id, null) },
                            onAgentMenu = { menu = menuAt(lastPress, viewport, density, board = board.id).copy(agents = true) },
                            onToggleAutoArrange = { services.arrangeBoard.setAutoArrange(board.id, board.layout != BoardLayout.Grid, project = project) },
                            onContextMenu = { menu = menuAt(lastPress, viewport, density, board = board.id) },
                            onOpenTerminal = onOpenTerminal,
                            onWorkspaceDragging = { id, center -> draggingWorkspace = id; dragCenter = center },
                            onDropWorkspace = { id, at -> canvas.findWorkspace(id)?.second?.let { services.moveWorkspace(id, at, it.displaySize, project = project) } },
                            onRenameWorkspace = { id, title -> services.renameWorkspace(id, title, project = project) },
                            onCloseWorkspace = onCloseWorkspace,
                            onRelaunchTerminal = { id -> relaunch(services, canvas, id) },
                            onRetrySetup = { services.retryWorkspaceSetup(it) },
                            onToggleCollapse = { id ->
                                canvas.findWorkspace(id)?.second?.let { services.styleItems.setCollapsed(id, !it.collapsed, project = project) }
                            },
                            onWorkspaceContextMenu = { id -> menu = menuAt(lastPress, viewport, density, terminal = id) },
                        ),
                    )
                }
            }
        }

        // Notes and boards share one stacking order (their layer): whichever was touched last is on top.
        val workspacesById = canvas.allWorkspaces.associateBy { it.id }
        canvas.notes.forEach { note ->
            key(note.id.value) {
                WorldItem(note.bounds, viewport, Modifier.zIndex(note.layer.toFloat())) {
                    NoteView(
                        note = note,
                        workspaces = workspacesById,
                        statuses = statuses,
                        actions = NoteActions(
                            onDragTo = { origin -> guides = services.moveNote.dragTo(note.id, origin, snapThreshold, project = project) },
                            onResize = { start, edges, dx, dy -> guides = services.resizeNote.drag(note.id, start, edges, dx, dy, snapThreshold, project = project) },
                            onGestureEnd = { guides = emptyList() },
                            onFront = { services.moveNote.bringToFront(note.id, project = project) },
                            onRename = { services.renameNote(note.id, it, project = project) },
                            onOpenDetails = { taskDetails = note.id to it.id },
                            onEditBlock = { block, text -> services.editNoteText(note.id, block, text, project = project) },
                            onLineToItem = { block, text, first, last -> services.convertNoteLine.toItems(note.id, block, text, first, last, project = project) },
                            onItemToText = { item, bullet -> services.convertNoteLine.toText(note.id, item, project = project, bullet = bullet) },
                            onItemsToText = { items, bullet -> services.convertNoteLine.toText(note.id, items, project = project, bullet = bullet) },
                            onNewItemAfter = { services.addNoteItem.after(note.id, it, project = project) },
                            onToggleItem = { item, done -> services.toggleNoteItem(note.id, item, done, project = project) },
                            onRemoveItem = { services.removeNoteItem(note.id, it, project = project) },
                            onMoveItem = { item, index -> services.moveNoteItem(note.id, item, index, project = project) },
                            onStartItem = { onStartNoteItem(note.id, it) },
                            onUnlinkItem = { services.linkNoteItem.unlink(note.id, it, project = project) },
                            onShowWorkspace = { showWorkspace(it) },
                            onDelete = { services.deleteNote(note.id, project = project) },
                            onContextMenu = { menu = menuAt(lastPress, viewport, density, note = note.id) },
                        ),
                    )
                }
            }
        }

        // Snap guides while dragging or resizing a canvas.
        if (guides.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize().zIndex(OVERLAY_Z)) {
                for (g in guides) {
                    fun sx(x: Float) = (x * viewport.zoom + viewport.panX) * density
                    fun sy(y: Float) = (y * viewport.zoom + viewport.panY) * density
                    if (g.vertical) {
                        drawLine(AerieColors.accent, Offset(sx(g.at), sy(g.from)), Offset(sx(g.at), sy(g.to)), 1.5f * density)
                    } else {
                        drawLine(AerieColors.accent, Offset(sx(g.from), sy(g.at)), Offset(sx(g.to), sy(g.at)), 1.5f * density)
                    }
                }
            }
        }

        val appSettings by services.settings.settings.collectAsState()
        val emptyCanvas = canvas.boards.isEmpty() && canvas.notes.isEmpty()
        if (appSettings.showGetStarted && canvas.allWorkspaces.isEmpty()) {
            GetStarted(
                GetStartedProgress(hasRepository, hasBoard = canvas.boards.isNotEmpty(), hasWorkspace = false),
                defaultAgent,
                onAddProject = onAddProject,
                onCreateBoard = {
                    // Near the middle of the screen, where the user is looking.
                    newBoardId = services.createBoard(viewport.toWorld(screenW / 2f - 320f, screenH / 2f - 220f), "Running", project = project)
                },
                onStartAgent = { canvas.boards.firstOrNull { !it.isTaskBoard }?.let { onAddWorkspace(it.id, null) } },
                onShowShortcuts = onShowShortcuts,
                onHide = { services.updateSettings { it.copy(showGetStarted = false) } },
                modifier = (if (emptyCanvas) Modifier.align(Alignment.Center) else Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 56.dp)).zIndex(OVERLAY_Z),
            )
        } else if (emptyCanvas) {
            Column(Modifier.align(Alignment.Center).zIndex(OVERLAY_Z), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("Right-click anywhere (or “+ New board” on the left) to create a board", style = TextStyle(color = AerieColors.text, fontSize = 18.sp))
                BasicText(
                    "Boards are your steps — e.g. Running, Questions, Review. Add terminals inside them.",
                    Modifier.padding(top = 6.dp),
                    style = TextStyle(color = AerieColors.textMuted, fontSize = 13.sp),
                )
            }
        }

        // The canvas controls stay above every board and note.
        Column(Modifier.align(Alignment.TopStart).zIndex(OVERLAY_Z).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ZoomControls(
                modifier = Modifier,
                onZoomIn = { viewport = viewport.zoomedAt(screenW / 2f, screenH / 2f, 1.2f) },
                onZoomOut = { viewport = viewport.zoomedAt(screenW / 2f, screenH / 2f, 1f / 1.2f) },
                onFit = { fitAll() },
            )
            val stayAwake by services.stayAwake.state.collectAsState()
            val toggleScope = androidx.compose.runtime.rememberCoroutineScope()
            ToolControls(
                Modifier, masterShown, masterStatus, onToggleMaster,
                stayAwake = stayAwake,
                onToggleStayAwake = {
                    val turnOn = stayAwake.staysAwake != true
                    toggleScope.launch { withContext(Dispatchers.IO) { services.stayAwake(turnOn) } }
                },
            )
            stayAwake.problem?.let { StayAwakeProblem(it) { services.stayAwake.dismissProblem() } }
        }

        if (!emptyCanvas) {
            val waitingBoards = canvas.boards.filter { a -> a.workspaces.any { statuses[it.id]?.status == SessionStatus.NeedsInput } }.map { it.id }.toSet()
            Minimap(
                modifier = Modifier.align(Alignment.BottomEnd).zIndex(OVERLAY_Z).padding(16.dp),
                boards = canvas.boards,
                highlighted = waitingBoards,
                notes = canvas.notes.map { it.bounds },
                visible = WorldRect(-viewport.panX / viewport.zoom, -viewport.panY / viewport.zoom, screenW / viewport.zoom, screenH / viewport.zoom),
                onCenterOn = { centerOn(it) },
            )
        }

        Hud(Modifier.align(Alignment.BottomStart).zIndex(OVERLAY_Z).padding(16.dp))

        val waiting = canvas.allWorkspaces.filter { statuses[it.id]?.status == SessionStatus.NeedsInput }
        val elsewhere = waitingElsewhere.sumOf { it.second }
        if (waiting.isNotEmpty() || elsewhere > 0) {
            Row(
                Modifier.align(Alignment.TopEnd).zIndex(OVERLAY_Z).padding(16.dp).swallowPointer().clip(RoundedCornerShape(8.dp))
                    .background(AerieColors.needsInput.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Other projects keep running unseen: name them, so a terminal waiting there is not missed.
                val text = listOfNotNull(
                    "${waiting.size} waiting for you".takeIf { waiting.isNotEmpty() },
                    waitingElsewhere.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = if (waiting.isEmpty()) "Waiting for you in " else "also in ") { (name, n) -> "$name ($n)" },
                ).joinToString(" · ")
                BasicText(
                    text,
                    Modifier.widthIn(max = 420.dp),
                    style = TextStyle(color = AerieColors.needsInput, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                PillButton("Open next (${primaryModifierLabel}J)", onOpenNextWaiting, AerieColors.needsInput)
            }
        }

        taskDetails?.let { (noteId, itemId) -> canvas.note(noteId)?.item(itemId) }?.let { item ->
            val noteId = taskDetails!!.first
            Box(Modifier.fillMaxSize().zIndex(OVERLAY_Z)) {
                TaskDetailsDialog(
                    item = item,
                    onSave = { details ->
                        services.editNoteItemDetails(noteId, item.id, details, project = project)
                        taskDetails = null
                    },
                    onSaveAndStart = if (item.workspace != null) null else { details ->
                        services.editNoteItemDetails(noteId, item.id, details, project = project)
                        taskDetails = null
                        val d = details.cleaned(item.text)
                        onStartNoteItem(noteId, item.copy(text = d.title, description = d.description, result = d.result, url = d.url))
                    },
                    onCancel = { taskDetails = null },
                )
            }
        }

        taskUi?.let { ui ->
            Box(Modifier.fillMaxSize().zIndex(OVERLAY_Z)) {
                TaskBoardDialogs(
                    services, project, canvas, ui,
                    onUi = { taskUi = it },
                    onOpenRequest = { board, number, request -> openTaskAsync(board, number, request) },
                    onShowWorkspace = { showWorkspace(it) },
                    onNewBoard = { newBoardId = null },
                )
            }
        }

        menu?.let { m ->
            Box(Modifier.fillMaxSize().zIndex(OVERLAY_Z)) {
                ContextMenu(
                    m.screen,
                    menuEntries(m, canvas, services, project, onAddWorkspace, onManagePresets, onCloseWorkspace, onDeleteBoard, onOpenTerminal, onPopOutTerminal, { menu = it }, { taskUi = it }) { newBoardId = it },
                ) { menu = null }
            }
        }
    }
}

private fun menuEntries(
    m: CanvasMenu,
    canvas: Canvas,
    services: AerieServices,
    project: ProjectId,
    onAddWorkspace: (BoardId, PresetId?) -> Unit,
    onManagePresets: () -> Unit,
    onCloseWorkspace: (TerminalId) -> Unit,
    onDeleteBoard: (BoardId) -> Unit,
    onOpenTerminal: (TerminalId) -> Unit,
    onPopOutTerminal: (TerminalId) -> Unit,
    onOpenMenu: (CanvasMenu) -> Unit,
    onTaskUi: (TaskUi) -> Unit,
    onNewBoard: (BoardId) -> Unit,
): List<MenuEntry> {
    m.note?.let { id ->
        if (canvas.note(id) == null) return emptyList()
        return listOf(
            MenuEntry.Item("New note here") { services.createNote(m.world, project = project) },
            MenuEntry.Divider,
            MenuEntry.Item("Delete note", danger = true) { services.deleteNote(id, project = project) },
        )
    }
    m.terminal?.let { id ->
        val workspace = canvas.findWorkspace(id)?.second ?: return emptyList()
        val setup = workspace.setup
        return listOfNotNull(
            MenuEntry.Item("Open") { onOpenTerminal(id) }.takeIf { workspace.canRun },
            MenuEntry.Item("Open in new window") { onPopOutTerminal(id) }.takeIf { workspace.canRun },
            MenuEntry.Item(if (workspace.collapsed) "Expand" else "Collapse") { services.styleItems.setCollapsed(id, !workspace.collapsed, project = project) },
            MenuEntry.Colors("Colour", workspace.tint) { services.styleItems.tintWorkspace(id, it, project = project) },
            MenuEntry.Colors("Terminal background", workspace.terminalTint) { services.styleItems.tintTerminal(id, it, project = project) },
            MenuEntry.Item("Copy branch name") { copyToClipboard(workspace.code!!.branch) }.takeIf { workspace.code != null },
            MenuEntry.Divider,
            when {
                workspace.canRun -> MenuEntry.Item("Restart") { relaunch(services, canvas, id) }
                setup is WorkspaceSetup.Failed -> MenuEntry.Item("Retry") { services.retryWorkspaceSetup(id) }
                setup == WorkspaceSetup.Missing ->
                    MenuEntry.Item(if (workspace.code?.ownedByAerie == false) "Retry" else "Recreate worktree") { services.retryWorkspaceSetup(id) }
                else -> null
            },
            MenuEntry.Item(if (workspace.code != null) "Close workspace…" else "Close terminal…", danger = true) { onCloseWorkspace(id) },
        )
    }
    val board = m.board?.let { canvas.board(it) }
    if (board != null && m.agents) {
        val default = services.presets.library.value.resolve((services.projects.projects.value.find(project) ?: services.projects.projects.value.active).defaultPresetId)
        return services.presets.library.value.presets.map { preset ->
            MenuEntry.Item((if (preset.id == default.id) "✓  " else "     ") + preset.name) { onAddWorkspace(board.id, preset.id) }
        } + MenuEntry.Divider + MenuEntry.Item("Manage presets…", onClick = onManagePresets)
    }
    if (board == null) {
        if (m.background) return backgroundEntries(canvas.background, services, project)
        return listOf(
            MenuEntry.Item("New board here") { onNewBoard(services.createBoard(m.world, project = project)) },
            MenuEntry.Item("New task board here…") { onTaskUi(TaskUi.NewBoard(m.world)) },
            MenuEntry.Item("New note here") { services.createNote(m.world, project = project) },
            MenuEntry.Divider,
            MenuEntry.Item("Background…") { onOpenMenu(m.copy(background = true)) },
        )
    }
    if (board.isTaskBoard) {
        return listOf(
            MenuEntry.Item("Add text") { tryTask { services.editTaskText.add(board.id, "", project = project) } },
            MenuEntry.Item("Task board settings…") { onTaskUi(TaskUi.Settings(board.id)) },
            MenuEntry.Colors("Board colour", board.tint) { services.styleItems.tintBoard(board.id, it, project = project) },
            MenuEntry.Divider,
            MenuEntry.Item("New task board here…") { onTaskUi(TaskUi.NewBoard(m.world)) },
            MenuEntry.Item("Delete task board (its tasks are kept aside)", danger = true) { onDeleteBoard(board.id) },
        )
    }
    if (m.rules) return ruleEntries(board, services, project)
    val auto = board.layout == BoardLayout.Grid
    return listOf(
        MenuEntry.Item("Add workspace") { onAddWorkspace(board.id, null) },
        MenuEntry.Item("Arrange terminals now") { services.arrangeBoard.now(board.id, project = project) },
        MenuEntry.Item(if (auto) "Turn auto-arrange off" else "Turn auto-arrange on") { services.arrangeBoard.setAutoArrange(board.id, !auto, project = project) },
        MenuEntry.Colors("Board colour", board.tint) { services.styleItems.tintBoard(board.id, it, project = project) },
        MenuEntry.Item(board.rule?.let { "Auto-sort: ${it.collect.short}…" } ?: "Auto-sort into this board…") { onOpenMenu(m.copy(rules = true)) },
        MenuEntry.Divider,
        MenuEntry.Item("New board here") { onNewBoard(services.createBoard(m.world, project = project)) },
        MenuEntry.Item(if (board.workspaces.isEmpty()) "Delete board" else "Delete board…", danger = true) { onDeleteBoard(board.id) },
    )
}

/** The canvas background: its pattern (ticked), colour and picture. */
private fun backgroundEntries(background: CanvasBackground, services: AerieServices, project: ProjectId): List<MenuEntry> =
    CanvasBackground.Pattern.entries.map { p ->
        MenuEntry.Item((if (background.pattern == p) "✓  " else "     ") + p.label, keepOpen = true) { services.setCanvasBackground(background.copy(pattern = p), project = project) }
    } + MenuEntry.Divider + MenuEntry.Colors("Background colour", background.tint, keepOpen = true) { services.setCanvasBackground(background.copy(tint = it), project = project) } +
        MenuEntry.Divider +
        listOfNotNull(
            MenuEntry.Item(if (background.picture == null) "Picture…" else "Another picture…") {
                pickPicture("Background picture")?.let { services.setCanvasPicture(it, project) }
            },
            MenuEntry.Item("Remove picture") { services.setCanvasPicture(null, project) }.takeIf { background.picture != null },
        )

/** The picture [name] as an image, or null when its file is gone or unreadable. */
private fun loadPicture(services: AerieServices, name: String): ImageBitmap? = try {
    services.backgroundPictures.file(name)?.let { Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
} catch (_: Exception) {
    null
}

/** [image] covering the whole canvas (cropped, not stretched), darkened with the [base] colour so boards stay readable. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPicture(image: ImageBitmap, base: Color) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val w = (size.width / scale).toInt().coerceIn(1, image.width)
    val h = (size.height / scale).toInt().coerceIn(1, image.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - w) / 2, (image.height - h) / 2),
        srcSize = IntSize(w, h),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
    )
    drawRect(base.copy(alpha = PICTURE_SHADE))
}

private const val PICTURE_SHADE = 0.6f

/** What the board auto-sorts in, ticked like a radio group, and whether it sends workspaces back. Stays open while choosing. */
private fun ruleEntries(board: Board, services: AerieServices, project: ProjectId): List<MenuEntry> {
    val rule = board.rule
    fun mark(on: Boolean) = if (on) "✓  " else "     "
    val choices = listOf(MenuEntry.Item(mark(rule == null) + "Off", keepOpen = true) { services.setBoardRule(board.id, null, project = project) }) +
        Collect.entries.map { c ->
            MenuEntry.Item(mark(rule?.collect == c) + c.label, keepOpen = true) { services.setBoardRule(board.id, BoardRule(c, rule?.sendBack ?: true), project = project) }
        }
    if (rule == null) return choices
    return choices + MenuEntry.Divider +
        MenuEntry.Item(mark(rule.sendBack) + "Send them back afterwards", keepOpen = true) { services.setBoardRule(board.id, rule.copy(sendBack = !rule.sendBack), project = project) }
}

private fun relaunch(services: AerieServices, canvas: Canvas, id: TerminalId) {
    canvas.findWorkspace(id)?.second?.takeIf { it.canRun }?.config?.let { services.startSession(id, it.command, it.workingDirectory, it.environment, !it.resumesConversation) }
}

private fun menuAt(screen: Offset, viewport: Viewport, density: Float, board: BoardId? = null, terminal: TerminalId? = null, note: NoteId? = null) =
    CanvasMenu(screen, viewport.toWorld(screen.x / density, screen.y / density), board, terminal, note)

/** An open right-click menu: where it is on screen, the canvas point under it, and what it is for. */
private data class CanvasMenu(
    val screen: Offset,
    val world: WorldPoint,
    val board: BoardId?,
    val terminal: TerminalId?,
    val note: NoteId? = null,
    /** The board header's agent menu instead of the board's right-click menu. */
    val agents: Boolean = false,
    /** The board's "Auto-sort" choices instead of its right-click menu. */
    val rules: Boolean = false,
    /** The canvas background choices instead of the empty canvas's right-click menu. */
    val background: Boolean = false,
)

/** The hints in the bottom corner. (Connecting a Claude Code outside Aerie is in Settings: Aerie's own agents need nothing.) */
@Composable
private fun Hud(modifier: Modifier) {
    Row(
        modifier.swallowPointer().clip(RoundedCornerShape(8.dp)).background(AerieColors.boardHeader).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            "Right-click for menus · drag to pan · ${primaryModifierLabel}scroll to zoom · F1 shortcuts",
            style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp),
        )
    }
}

/** The canvas colour, mixed with a little of the background's tint. */
private fun baseColor(background: CanvasBackground): Color =
    background.tint?.let { lerp(AerieColors.canvas, AerieColors.tint(it), 0.12f) } ?: AerieColors.canvas

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPattern(pattern: CanvasBackground.Pattern, viewport: Viewport, density: Float) {
    val step = GRID_STEP * viewport.zoom * density
    if (pattern == CanvasBackground.Pattern.Plain || step < 12f) return
    if (pattern == CanvasBackground.Pattern.Grid) {
        var gx = ((viewport.panX * density) % step + step) % step
        while (gx < size.width) { drawLine(AerieColors.gridDot, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = density); gx += step }
        var gy = ((viewport.panY * density) % step + step) % step
        while (gy < size.height) { drawLine(AerieColors.gridDot, Offset(0f, gy), Offset(size.width, gy), strokeWidth = density); gy += step }
        return
    }
    val points = ArrayList<Offset>()
    var x = ((viewport.panX * density) % step + step) % step
    while (x < size.width) {
        var y = ((viewport.panY * density) % step + step) % step
        while (y < size.height) {
            points += Offset(x, y)
            y += step
        }
        x += step
    }
    drawPoints(points, PointMode.Points, AerieColors.gridDot, strokeWidth = 2.4f * density, cap = StrokeCap.Round)
}

private const val GRID_STEP = 24f
private const val SCROLL_SPEED = 40f
private const val SNAP_PX = 10f
private const val FIT_MARGIN = 60f

/** Above every board and note (their layers count up from 0): a board holding the workspace being dragged. */
private const val DRAGGING_Z = 1e9f

/** Above that: the canvas controls, minimap, hints and menus. */
private const val OVERLAY_Z = 2e9f

