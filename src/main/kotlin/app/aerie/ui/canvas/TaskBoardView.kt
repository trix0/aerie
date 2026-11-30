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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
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
import app.aerie.ui.common.SymbolButton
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
)

/**
 * A task board: a board holding free text and numbered tasks (T-1, T-2, …) instead of workspaces. Each task row shows
 * its id, title, state, verdict or closing note, and its workspace's live status; Open, Close (✓) or Reopen (↺),
 * details (≡) and the red ✕ act on it. Closed tasks drop out 14 days after closing unless "Show closed" is on.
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
    val shape = RoundedCornerShape(14.dp)
    val all = tasks.tasks
    val open = all.count { !it.state.closed }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(AerieColors.board, shape)
            .border(1.dp, tint?.copy(alpha = 0.7f) ?: AerieColors.boardBorder, shape)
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
            // Header: drag to move, double-click the title to rename.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(Board.HEADER_HEIGHT.dp)
                    .background(
                        tint?.copy(alpha = 0.16f)?.compositeOver(AerieColors.boardHeader) ?: AerieColors.boardHeader,
                        RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                    )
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
                    .padding(start = 18.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tint != null) Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                if (editing) {
                    InlineTitleEditor(board.title, Modifier.weight(1f), 17) { title ->
                        editing = false
                        if (title != null) current.onRename(title)
                    }
                } else {
                    BasicText(
                        board.title, Modifier.weight(1f),
                        style = TextStyle(color = AerieColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Chip("$prefix-#", AerieColors.textMuted)
                BasicText("$open open", style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                PillButton(if (showClosed) "Closed shown ✓" else "Show closed", { showClosed = !showClosed }, if (showClosed) AerieColors.accent else AerieColors.textMuted)
                SymbolButton("⚙", "Task board settings: id prefix, where workspaces go", { current.onSettings() })
                CloseButton(if (confirmDelete) "Delete board?" else null) {
                    if (confirmDelete || all.isEmpty()) current.onDelete() else confirmDelete = true
                }
            }
            if (confirmDelete) {
                BasicText(
                    "Its ${all.size} tasks, notes and briefs are kept aside (not deleted). Click “Delete board?” again to delete it.",
                    Modifier.fillMaxWidth().background(AerieColors.error.copy(alpha = 0.10f)).padding(horizontal = 18.dp, vertical = 6.dp),
                    style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                )
            }
            problem?.let {
                BasicText(
                    "⚠ $it",
                    Modifier.fillMaxWidth().background(AerieColors.error.copy(alpha = 0.12f)).padding(horizontal = 18.dp, vertical = 6.dp),
                    style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                )
            }

            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val blocks = tasks.visibleBlocks(now, showClosed)
                if (all.isEmpty() && blocks.none { it is TaskText }) {
                    BasicText(
                        "No tasks yet. Type one below; it gets the id $prefix-${tasks.next}.",
                        Modifier.padding(6.dp),
                        style = TextStyle(color = AerieColors.textMuted, fontSize = 13.sp),
                    )
                }
                blocks.forEach { block ->
                    key(block.key) {
                        when (block) {
                            is TaskText -> TaskTextBlock(block, { current.onEditText(block.id, it) }, { current.onRemoveText(block.id) })
                            is TaskRow -> TaskRowView(block.task, prefix, workspaceOf(block.task), current)
                        }
                    }
                }
                val hidden = all.size - blocks.count { it is TaskRow }
                if (hidden > 0 && !showClosed) {
                    BasicText(
                        "$hidden closed more than 14 days ago · show",
                        Modifier.padding(6.dp).onPrimaryClick { showClosed = true },
                        style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp),
                    )
                }
            }

            // Add a task (Enter) or a block of free text.
            Row(
                Modifier.fillMaxWidth().background(AerieColors.boardHeader.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                var newTitle by remember { mutableStateOf("") }
                BasicText("$prefix-${tasks.next}", style = TextStyle(color = AerieColors.textFaint, fontSize = 12.sp, fontFamily = FontFamily.Monospace))
                Box(Modifier.weight(1f)) {
                    if (newTitle.isEmpty()) {
                        BasicText("Add a task…  (Enter)", style = TextStyle(color = AerieColors.textFaint, fontSize = 13.sp))
                    }
                    BasicTextField(
                        newTitle,
                        { newTitle = it.replace("\n", " "); addError = null },
                        Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) {
                                if (newTitle.isNotBlank()) {
                                    addError = current.onAddTask(newTitle)
                                    if (addError == null) newTitle = ""
                                }
                                true
                            } else {
                                false
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = AerieColors.text, fontSize = 13.sp),
                        cursorBrush = SolidColor(AerieColors.accent),
                    )
                }
                PillButton("+ Text", { current.onAddText() }, AerieColors.textMuted)
            }
            addError?.let {
                BasicText(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = TextStyle(color = AerieColors.error, fontSize = 12.sp))
            }
        }

        var startRect by remember { mutableStateOf(board.bounds) }
        EdgeHandles(
            markColor = tint ?: AerieColors.textMuted,
            onStart = { startRect = currentBoard.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}

/** Free text between tasks; emptied and left, it goes away. */
@Composable
private fun TaskTextBlock(block: TaskText, onEdit: (String) -> Unit, onRemove: () -> Unit) {
    var text by remember { mutableStateOf(block.text) }
    var focused by remember { mutableStateOf(false) }
    // Changed elsewhere (e.g. through MCP) while not being typed in: show the new text.
    LaunchedEffect(block.text) { if (!focused) text = block.text }
    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        if (text.isEmpty()) BasicText("Write anything here…", style = TextStyle(color = AerieColors.textFaint, fontSize = 13.sp))
        BasicTextField(
            text,
            { text = it; onEdit(it) },
            Modifier.fillMaxWidth().onFocusChanged {
                if (focused && !it.isFocused && text.isBlank()) onRemove()
                focused = it.isFocused
            },
            textStyle = TextStyle(color = AerieColors.text, fontSize = 13.sp, lineHeight = 19.sp),
            cursorBrush = SolidColor(AerieColors.accent),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TaskRowView(task: Task, prefix: String, workspace: TaskWorkspace?, actions: TaskBoardActions) {
    var hovered by remember { mutableStateOf(false) }
    val closed = task.state.closed
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.04f) else Color.Transparent)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            task.id(prefix),
            Modifier.widthIn(min = 44.dp),
            style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            maxLines = 1,
        )
        Column(
            Modifier.weight(1f).pointerInput(task.number) { detectTapGestures(onDoubleTap = { actions.onDetails(task) }) },
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            BasicText(
                task.title,
                style = TextStyle(
                    color = if (closed) AerieColors.textMuted else AerieColors.text, fontSize = 13.sp,
                    textDecoration = if (task.state == TaskState.Done) TextDecoration.LineThrough else null,
                ),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val second = when {
                closed -> task.state.label + (if (task.note.isNotBlank()) ": " + task.note.lineSequence().first() else " · no note")
                task.verdict.isNotBlank() -> task.verdict
                else -> null
            }
            if (second != null) {
                BasicText(second, style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        WorkspaceBadge(workspace, actions)
        if (task.links.isNotEmpty()) SymbolButton("↗", task.links.joinToString("\n"), { openLink(task.links.first()) })
        if (!closed) {
            PillButton("Open", { actions.onOpenTask(task) })
            SymbolButton("✓", "Close: done, or parked", { actions.onCloseTask(task) }, color = AerieColors.working)
        } else {
            SymbolButton("↺", "Reopen (its note is kept in its history)", { actions.onReopenTask(task) })
        }
        SymbolButton("≡", "Details, brief and history", { actions.onDetails(task) })
        if (task.deletable) {
            SymbolButton("✕", "Delete (its number is never used again)", { actions.onDeleteTask(task) }, color = AerieColors.error)
        } else {
            Box(Modifier.width(28.dp)) // keeps the columns lined up; tasks from another system are parked, not deleted
        }
    }
}

/** The task's workspace, found live: its status (click to show it), or nothing. */
@Composable
private fun WorkspaceBadge(workspace: TaskWorkspace?, actions: TaskBoardActions) {
    when (workspace) {
        is TaskWorkspace.OnCanvas -> Row(
            Modifier.clip(RoundedCornerShape(4.dp)).onPrimaryClick { actions.onShowWorkspace(workspace.workspace.id) }.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val s = workspace.status.takeIf { workspace.live }
            StatusDot(s, 9.dp)
            BasicText(
                workspace.label,
                style = TextStyle(color = if (workspace.live) AerieColors.of(s) else AerieColors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
        is TaskWorkspace.FolderOnly -> BasicText("folder, not on canvas", style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp), maxLines = 1)
        is TaskWorkspace.Gone, TaskWorkspace.None, null -> Unit
    }
}
