package app.aerie.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.Edges
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import app.aerie.tasks.application.TaskWorkspace
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskRow
import app.aerie.tasks.domain.TaskState
import app.aerie.tasks.domain.TaskText
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.ScrollBar
import app.aerie.ui.common.onPrimaryClick
import app.aerie.ui.common.openLink

/** Callbacks from a task board to the canvas screen, which maps them to use cases. */
class TaskBoardActions(
    val onDragTo: (WorldPoint) -> Unit,
    val onResize: (WorldRect, Edges, Float, Float) -> Unit,
    val onGestureEnd: () -> Unit,
    val onFront: () -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
    val onContextMenu: () -> Unit,
    val onSettings: () -> Unit,
    /** Adds a task with this title at the end; returns why it could not, or null. */
    val onAddTask: (String) -> String?,
    val onAddText: () -> Unit,
    val onEditText: (String, String) -> Unit,
    val onRemoveText: (String) -> Unit,
    val onOpenTask: (Task) -> Unit,
    val onCloseTask: (Task) -> Unit,
    val onReopenTask: (Task) -> Unit,
    val onDetails: (Task) -> Unit,
    val onDeleteTask: (Task) -> Unit,
    val onShowWorkspace: (TerminalId) -> Unit,
    /** Drag on a task's or text's handle: the block (by key) moves to that position among all the board's blocks. */
    val onMoveBlock: (String, Int) -> Unit,
)

/**
 * A task board: free text and numbered tasks (T-1, T-2, …), drawn like a note. Each task is a checklist row: its id,
 * a tick box (☐ closes it, ☑ reopens it) or its workspace's live status, its title with the verdict or closing note
 * under it, ⓘ for details and, on hover, Open and ✕. The last row adds a task. Closed tasks drop out 14 days after
 * closing unless "Show closed" is on.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TaskBoardView(
    board: Board,
    tasks: TaskList,
    /** Why the board's tasks could not be read, if they could not (then nothing can change). */
    problem: String?,
    /** A task's workspace, found live; null: not looked up (closed tasks). */
    workspaceOf: (Task) -> TaskWorkspace?,
    now: Long,
    startEditing: Boolean,
    actions: TaskBoardActions,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(actions)
    val currentBoard by rememberUpdatedState(board)
    var editing by remember(startEditing) { mutableStateOf(startEditing) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showClosed by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    val prefix = board.tasks?.prefix ?: "?"
    val tint = board.tint?.let(AerieColors::tint)
    val shape = RoundedCornerShape(10.dp)
    val all = tasks.tasks
    val blocks = tasks.visibleBlocks(now, showClosed)
    val rows = blocks.filterIsInstance<TaskRow>().map { it.task to workspaceOf(it.task) }
    val waiting = rows.any { (_, w) -> w is TaskWorkspace.OnCanvas && w.live && w.status == SessionStatus.NeedsInput }
    val currentBlocks by rememberUpdatedState(blocks)
    val currentAllBlocks by rememberUpdatedState(tasks.blocks)
    val reorder = remember { Reorder() }

    /** Where the dragged block would land: the shown blocks without it, and its place among them. */
    fun dropSpot(): Pair<List<String>, Int>? {
        val key = reorder.key ?: return null
        val me = reorder.bounds[key] ?: return null
        val center = me.center.y + reorder.dy
        val others = currentBlocks.map { it.key }.filter { it != key }
        return others to others.count { k -> reorder.bounds[k]?.let { it.center.y < center } == true }
    }

    /** Whether the drop spot is where the block already is (nothing to move). */
    fun unchanged(others: List<String>, at: Int): Boolean = currentBlocks.indexOfFirst { it.key == reorder.key } == at

    /**
     * Drops the dragged block at its spot. Hidden (old closed) tasks are among all the blocks too, so the place is
     * counted among all of them: right before the shown block it lands above, or right after the last one.
     */
    fun drop() {
        val key = reorder.key ?: return
        val (others, at) = dropSpot() ?: return
        if (others.isEmpty() || unchanged(others, at)) return
        val rest = currentAllBlocks.map { it.key }.filter { it != key }
        val index = if (at < others.size) rest.indexOf(others[at]) else rest.indexOf(others.last()) + 1
        if (index >= 0) current.onMoveBlock(key, index)
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(AerieColors.note)
            .border(if (waiting) 2.dp else 1.dp, if (waiting) AerieColors.needsInput else AerieColors.noteBorder, shape)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press) {
                            if (event.buttons.isSecondaryPressed && event.changes.none { it.isConsumed }) current.onContextMenu()
                            if (!event.buttons.isSecondaryPressed) current.onFront()
                        }
                        event.changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // Header, as on a note: drag to move, double-click the title to rename.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(HEADER_HEIGHT.dp)
                    .background(AerieColors.noteHeader)
                    .pointerInput(Unit) {
                        var start = WorldPoint(0f, 0f)
                        var total = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start = currentBoard.bounds.origin; total = Offset.Zero; current.onFront() },
                            onDragEnd = { current.onGestureEnd() },
                            onDragCancel = { current.onGestureEnd() },
                        ) { change, amount ->
                            change.consume()
                            total += amount
                            current.onDragTo(WorldPoint(start.x + total.x / density, start.y + total.y / density))
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { editing = true }) }
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (tint != null) Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
                if (editing) {
                    InlineTitleEditor(board.title, Modifier.weight(1f), 13) { title ->
                        editing = false
                        if (title != null) current.onRename(title)
                    }
                } else {
                    BasicText(
                        board.title, Modifier.weight(1f),
                        style = TextStyle(color = AerieColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (board.tasks?.primary == true) {
                    BasicText(
                        "★ Primary",
                        style = TextStyle(color = AerieColors.noteMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
                if (all.isNotEmpty()) {
                    val done = all.count { it.state.closed }
                    BasicText(
                        "$done/${all.size} done",
                        style = TextStyle(color = AerieColors.noteMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
                ToolbarButton("+ Text", "Add a block of free text") { current.onAddText() }
                ToolbarButton(if (showClosed) "Closed ✓" else "Closed", "Show tasks closed more than 14 days ago") { showClosed = !showClosed }
                ToolbarButton("⚙", "Task board settings: id prefix ($prefix-#), where workspaces go, primary") { current.onSettings() }
                CloseButton(if (confirmDelete) "Delete board?" else null) {
                    if (confirmDelete || all.isEmpty()) current.onDelete() else confirmDelete = true
                }
            }
            if (confirmDelete) {
                BasicText(
                    "Its ${all.size} tasks, notes and briefs are kept aside (not deleted). Click “Delete board?” again to delete it.",
                    Modifier.fillMaxWidth().background(AerieColors.error.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                )
            }
            problem?.let {
                BasicText(
                    "⚠ $it",
                    Modifier.fillMaxWidth().background(AerieColors.error.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                )
            }

            val scroll = rememberScrollState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val lineColor = AerieColors.accent
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp)
                        // While a block is dragged: a line where it would land.
                        .drawWithContent {
                            drawContent()
                            val (others, at) = dropSpot() ?: return@drawWithContent
                            if (others.isEmpty() || unchanged(others, at)) return@drawWithContent
                            val y = if (at < others.size) reorder.bounds[others[at]]?.top?.minus(1.dp.toPx())
                            else reorder.bounds[others.last()]?.bottom?.plus(1.dp.toPx())
                            if (y != null) drawRect(lineColor, Offset(0f, y - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
                        },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val workspaces = rows.toMap()
                    blocks.forEach { block ->
                        key(block.key) {
                            val handle = BlockMove(block.key, reorder, ::drop)
                            when (block) {
                                is TaskText -> TaskTextBlock(block, handle, { current.onEditText(block.id, it) }, { current.onRemoveText(block.id) })
                                is TaskRow -> TaskRowView(block.task, prefix, workspaces[block.task], handle, current)
                            }
                        }
                    }
                    NewTaskRow("$prefix-${tasks.next}", addError, { addError = null }) { title ->
                        addError = current.onAddTask(title)
                        addError == null
                    }
                    addError?.let {
                        BasicText(it, Modifier.padding(start = 4.dp), style = TextStyle(color = AerieColors.error, fontSize = 12.sp))
                    }
                    val hidden = all.size - rows.size
                    if (hidden > 0 && !showClosed) {
                        BasicText(
                            "$hidden closed more than 14 days ago · show",
                            Modifier.padding(top = 4.dp, start = 4.dp).onPrimaryClick { showClosed = true },
                            style = TextStyle(color = AerieColors.noteMuted, fontSize = 12.sp),
                        )
                    }
                }
                ScrollBar(scroll, Modifier.matchParentSize())
            }
        }

        var startRect by remember { mutableStateOf(board.bounds) }
        EdgeHandles(
            markColor = AerieColors.noteMuted,
            onStart = { startRect = currentBoard.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}

/** The block being dragged by its handle, how far it has moved, and where every shown block is (in the list). */
private class Reorder {
    var key by mutableStateOf<String?>(null)
    var dy by mutableStateOf(0f)
    val bounds = mutableStateMapOf<String, Rect>()
}

/** What a row needs to be dragged: its key, the board's [Reorder], and dropping it where it was let go. */
private class BlockMove(val key: String, val reorder: Reorder, val onDrop: () -> Unit) {
    val moving: Boolean get() = reorder.key == key
}

/** Hover on a row (its actions and handle show brighter then). */
private class RowDrag {
    var hovered by mutableStateOf(false)
}

/** A row that follows the mouse while dragged by its handle, and looks hovered or moved as on a note. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.dragRow(drag: RowDrag, move: BlockMove): Modifier = this
    // Measured before the drag's offset, so the bounds are where the row sits in the list.
    .onGloballyPositioned { move.reorder.bounds[move.key] = Rect(it.positionInParent(), it.size.toSize()) }
    .then(if (move.moving) Modifier.zIndex(1f).graphicsLayer { translationY = move.reorder.dy } else Modifier)
    .fillMaxWidth()
    .clip(RoundedCornerShape(4.dp))
    .background(
        when {
            move.moving -> AerieColors.accent.copy(alpha = 0.18f).compositeOver(AerieColors.note)
            drag.hovered -> Color.White.copy(alpha = 0.04f)
            else -> Color.Transparent
        },
    )
    .onPointerEvent(PointerEventType.Enter) { drag.hovered = true }
    .onPointerEvent(PointerEventType.Exit) { drag.hovered = false }

/**
 * The ⠿ handle, as on a note's tasks: the row follows the mouse, a line shows where it would land, and letting go
 * moves it there.
 */
@Composable
private fun DragHandle(drag: RowDrag, move: BlockMove) {
    val currentMove by rememberUpdatedState(move)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BasicText(
        "⠿",
        Modifier
            .onGloballyPositioned { coords = it }
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                // The row (and this handle with it) moves while dragged, so the pointer is followed in window
                // coordinates, scaled back to the list's (the canvas may be zoomed).
                var startY = 0f
                var scale = 1f
                fun windowY(local: Offset): Float? = coords?.takeIf { it.isAttached }?.localToWindow(local)?.y
                detectDragGestures(
                    onDragStart = { at ->
                        val c = coords
                        scale = c?.takeIf { it.isAttached }?.let { it.localToWindow(Offset(0f, 1f)).y - it.localToWindow(Offset.Zero).y }
                            ?.takeIf { it > 0f } ?: 1f
                        startY = windowY(at) ?: 0f
                        currentMove.reorder.dy = 0f
                        currentMove.reorder.key = currentMove.key
                    },
                    onDragEnd = {
                        currentMove.onDrop()
                        currentMove.reorder.key = null
                        currentMove.reorder.dy = 0f
                    },
                    onDragCancel = {
                        currentMove.reorder.key = null
                        currentMove.reorder.dy = 0f
                    },
                ) { change, _ ->
                    change.consume()
                    windowY(change.position)?.let { currentMove.reorder.dy = (it - startY) / scale }
                }
            },
        style = TextStyle(color = AerieColors.noteMuted.copy(alpha = if (drag.hovered || move.moving) 1f else 0.5f), fontSize = 13.sp),
    )
}

/** Free text between tasks, like a note's text; emptied and left, it goes away. */
@Composable
private fun TaskTextBlock(block: TaskText, move: BlockMove, onEdit: (String) -> Unit, onRemove: () -> Unit) {
    var text by remember { mutableStateOf(block.text) }
    var focused by remember { mutableStateOf(false) }
    val drag = remember { RowDrag() }
    // Changed elsewhere (e.g. through MCP) while not being typed in: show the new text.
    LaunchedEffect(block.text) { if (!focused) text = block.text }
    Row(Modifier.dragRow(drag, move), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DragHandle(drag, move)
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) BasicText("Write anything here…", style = noteTextStyle.copy(color = AerieColors.noteMuted))
            BasicTextField(
                text,
                { text = it; onEdit(it) },
                Modifier.fillMaxWidth().onFocusChanged {
                    if (focused && !it.isFocused && text.isBlank()) onRemove()
                    focused = it.isFocused
                },
                textStyle = noteTextStyle,
                cursorBrush = SolidColor(AerieColors.accent),
            )
        }
    }
}

/** A task as a note's checklist row. */
@Composable
private fun TaskRowView(task: Task, prefix: String, workspace: TaskWorkspace?, move: BlockMove, actions: TaskBoardActions) {
    val drag = remember { RowDrag() }
    val hovered = drag.hovered
    val closed = task.state.closed
    Row(
        Modifier.dragRow(drag, move).padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DragHandle(drag, move)
        TaskId(task.id(prefix))
        if (workspace is TaskWorkspace.OnCanvas && !closed) {
            // Linked, like a note's task: the workspace's live status instead of a tick. Click to bring it on screen.
            val s = workspace.status.takeIf { workspace.live }
            Row(
                Modifier.clip(RoundedCornerShape(4.dp)).onPrimaryClick { actions.onShowWorkspace(workspace.workspace.id) }.padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusDot(s, 9.dp)
                BasicText(
                    workspace.label,
                    style = TextStyle(color = if (workspace.live) AerieColors.of(s) else AerieColors.noteMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        } else {
            BasicText(
                when (task.state) {
                    TaskState.Open -> "☐"
                    TaskState.Done -> "☑"
                    TaskState.Parked -> "⊟"
                },
                Modifier.onPrimaryClick { if (closed) actions.onReopenTask(task) else actions.onCloseTask(task) },
                style = TextStyle(color = if (task.state == TaskState.Done) AerieColors.working else AerieColors.noteMuted, fontSize = 15.sp),
            )
        }
        Column(
            Modifier.weight(1f).pointerInput(task.number) { detectTapGestures(onDoubleTap = { actions.onDetails(task) }) },
        ) {
            BasicText(
                task.title,
                style = noteTextStyle.copy(
                    color = if (closed) AerieColors.noteMuted else AerieColors.text,
                    textDecoration = if (task.state == TaskState.Done) TextDecoration.LineThrough else null,
                ),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val second = when {
                closed -> task.state.label + (if (task.note.isNotBlank()) ": " + task.note.lineSequence().first() else " · no note")
                task.verdict.isNotBlank() -> task.verdict
                workspace is TaskWorkspace.FolderOnly -> "folder, not on canvas"
                else -> null
            }
            if (second != null) {
                BasicText(second, style = TextStyle(color = AerieColors.noteMuted, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (task.links.isNotEmpty()) {
            SmallAction("↗", AerieColors.accent, "Open ${task.links.first()}") { openLink(task.links.first()) }
        }
        // Always there and always the same, so the details are easy to find; brighter when they hold something.
        val hasDetails = task.verdict.isNotBlank() || task.note.isNotBlank() || task.links.isNotEmpty() || task.briefHash != null
        SmallAction("ⓘ", if (hasDetails) AerieColors.accent else AerieColors.noteMuted, "Details, brief and history") { actions.onDetails(task) }
        if (hovered) {
            if (!closed) SmallAction("Open", AerieColors.accent, "Open in a workspace") { actions.onOpenTask(task) }
            if (task.deletable) {
                SmallAction("✕", AerieColors.error, "Delete (its number is never used again)") { actions.onDeleteTask(task) }
            }
        }
    }
}

@Composable
private fun TaskId(id: String) {
    BasicText(
        id,
        Modifier.widthIn(min = 36.dp),
        style = TextStyle(color = AerieColors.noteMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace),
        maxLines = 1,
    )
}

/** The last row: an empty task to type into; Enter adds it (and [onAdd] says whether it was added). */
@Composable
private fun NewTaskRow(nextId: String, error: String?, onTyped: () -> Unit, onAdd: (String) -> Boolean) {
    var title by remember { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText("⠿", style = TextStyle(color = Color.Transparent, fontSize = 13.sp)) // lines up with the handles above
        TaskId(nextId)
        BasicText("☐", style = TextStyle(color = AerieColors.noteMuted.copy(alpha = 0.5f), fontSize = 15.sp))
        Box(Modifier.weight(1f)) {
            if (title.isEmpty()) BasicText("Add a task…  (Enter)", style = noteTextStyle.copy(color = AerieColors.noteMuted))
            BasicTextField(
                title,
                { title = it.replace("\n", " "); if (error != null) onTyped() },
                Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                        if (title.isNotBlank() && onAdd(title)) title = ""
                        true
                    } else {
                        false
                    }
                },
                singleLine = true,
                textStyle = noteTextStyle,
                cursorBrush = SolidColor(AerieColors.accent),
            )
        }
    }
}

private const val HEADER_HEIGHT = 30
