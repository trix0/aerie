package app.tasker.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.tasker.canvas.domain.Board
import app.tasker.canvas.domain.BoardLayout
import app.tasker.canvas.domain.Edges
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.windows.LocalTaskerWindows

/** Callbacks from a canvas (board) to the canvas screen, which maps them to use cases. */
class BoardActions(
    /** Header drag: where the canvas's top-left would be without snapping. */
    val onDragTo: (WorldPoint) -> Unit,
    /** Edge/corner drag: start rectangle, moving edges, total movement. */
    val onResize: (WorldRect, Edges, Float, Float) -> Unit,
    val onGestureEnd: () -> Unit,
    val onFront: () -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
    /** "+ <default agent>": New workspace with the project's default preset. */
    val onAddWorkspace: () -> Unit,
    /** "▾" next to it: the other presets and "Manage presets…". */
    val onAgentMenu: () -> Unit,
    val onToggleAutoArrange: () -> Unit,
    val onContextMenu: () -> Unit,
    val onOpenTerminal: (TerminalId) -> Unit,
    val onWorkspaceDragging: (TerminalId?) -> Unit,
    val onDropWorkspace: (TerminalId, WorldPoint) -> Unit,
    val onRenameWorkspace: (TerminalId, String) -> Unit,
    val onCloseWorkspace: (TerminalId) -> Unit,
    val onRelaunchTerminal: (TerminalId) -> Unit,
    val onRetrySetup: (TerminalId) -> Unit,
    val onToggleCollapse: (TerminalId) -> Unit,
    val onWorkspaceContextMenu: (TerminalId) -> Unit,
)

@Composable
fun BoardView(
    board: Board,
    statuses: Map<TerminalId, StatusInfo>,
    handles: Map<TerminalId, SessionHandle>,
    now: Long,
    startEditing: Boolean,
    /** Name of the preset "+ …" starts, e.g. "Claude Code". */
    defaultAgent: String,
    actions: BoardActions,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(actions)
    val currentBoard by rememberUpdatedState(board)
    val ownWindows by LocalTaskerWindows.current.open.collectAsState()
    var editing by remember(startEditing) { mutableStateOf(startEditing) }
    var confirmDelete by remember { mutableStateOf(false) }

    val workspaceStatuses = board.workspaces.mapNotNull { statuses[it.id]?.status }
    val needsInput = workspaceStatuses.count { it == SessionStatus.NeedsInput }
    val working = workspaceStatuses.count { it == SessionStatus.Working }
    val tint = board.tint?.let(TaskerColors::tint)
    val shape = RoundedCornerShape(14.dp)
    val borderColor = when {
        needsInput > 0 -> TaskerColors.needsInput
        tint != null -> tint.copy(alpha = 0.7f)
        else -> TaskerColors.boardBorder
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(TaskerColors.board)
            .border(if (needsInput > 0) 2.dp else 1.dp, borderColor, shape)
            // Right-click opens the canvas menu (unless a workspace inside already handled it). Presses are
            // swallowed so the canvas menu never opens behind a canvas.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed &&
                            event.changes.none { it.isConsumed }
                        ) {
                            current.onContextMenu()
                        }
                        event.changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
                    }
                }
            },
    ) {
        // Header: drag to move (with snapping), double-click the title to rename.
        Row(
            Modifier
                .fillMaxWidth()
                .height(Board.HEADER_HEIGHT.dp)
                .background(tint?.copy(alpha = 0.16f)?.compositeOver(TaskerColors.boardHeader) ?: TaskerColors.boardHeader)
                .pointerInput(Unit) {
                    var start = WorldPoint(0f, 0f)
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            start = currentBoard.bounds.origin
                            total = Offset.Zero
                            current.onFront()
                        },
                        onDragEnd = { current.onGestureEnd() },
                        onDragCancel = { current.onGestureEnd() },
                    ) { change, amount ->
                        change.consume()
                        total += amount
                        current.onDragTo(WorldPoint(start.x + total.x / density, start.y + total.y / density))
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { editing = true }, onTap = { current.onFront() }) }
                .padding(start = 18.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (tint != null) Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
            if (editing) {
                InlineTitleEditor(board.title, Modifier.weight(1f), 17) { title ->
                    editing = false
                    if (title != null) current.onRename(title)
                }
            } else {
                BasicText(
                    board.title,
                    Modifier.weight(1f),
                    style = TextStyle(color = TaskerColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (working > 0) Chip("$working working", TaskerColors.working)
            if (needsInput > 0) Chip("$needsInput needs input", TaskerColors.needsInput)
            board.rule?.let { Chip("⇅ Auto-sort: " + it.collect.short, TaskerColors.accent) }
            val auto = board.layout == BoardLayout.Grid
            PillButton(if (auto) "Auto-arrange ✓" else "Auto-arrange", { current.onToggleAutoArrange() }, if (auto) TaskerColors.accent else TaskerColors.textMuted)
            PillButton("+ $defaultAgent", { current.onAddWorkspace() })
            PillButton("▾", { current.onAgentMenu() })
            CloseButton(if (confirmDelete) "Delete board?" else null) {
                // A board with workspaces asks in a dialog instead.
                if (confirmDelete || board.workspaces.isNotEmpty()) current.onDelete() else confirmDelete = true
            }
        }

        if (board.workspaces.isEmpty()) {
            Box(Modifier.align(Alignment.Center)) { PillButton("+ Add a workspace", { current.onAddWorkspace() }) }
        }

        board.workspaces.forEach { workspace ->
            key(workspace.id.value) {
                var drag by remember { mutableStateOf(Offset.Zero) }
                val dragging = drag != Offset.Zero
                val shown = workspace.displaySize
                Box(
                    Modifier
                        .offset((workspace.position.x + drag.x).dp, (workspace.position.y + drag.y).dp)
                        .size(shown.width.dp, shown.height.dp)
                        .zIndex(if (dragging) 1f else 0f),
                ) {
                    val snapshot by rememberScreen(handles[workspace.id])
                    WorkspaceView(
                        workspace = workspace,
                        snapshot = snapshot,
                        status = statuses[workspace.id],
                        now = now,
                        inOwnWindow = ownWindows.any { it.terminal == workspace.id },
                        onOpen = { current.onOpenTerminal(workspace.id) },
                        onDrag = { delta ->
                            if (drag == Offset.Zero) current.onWorkspaceDragging(workspace.id)
                            drag += delta
                        },
                        onDragEnd = {
                            val dropped = WorldPoint(currentBoard.bounds.x + workspace.position.x + drag.x, currentBoard.bounds.y + workspace.position.y + drag.y)
                            drag = Offset.Zero
                            current.onWorkspaceDragging(null)
                            current.onDropWorkspace(workspace.id, dropped)
                        },
                        onRename = { current.onRenameWorkspace(workspace.id, it) },
                        onClose = { current.onCloseWorkspace(workspace.id) },
                        onRelaunch = { current.onRelaunchTerminal(workspace.id) },
                        onRetrySetup = { current.onRetrySetup(workspace.id) },
                        onToggleCollapse = { current.onToggleCollapse(workspace.id) },
                        onContextMenu = { current.onWorkspaceContextMenu(workspace.id) },
                    )
                }
            }
        }

        // Resize from any edge or corner.
        var startRect by remember { mutableStateOf(board.bounds) }
        EdgeHandles(
            markColor = tint ?: TaskerColors.textMuted,
            onStart = { startRect = currentBoard.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}
