package app.tasker.ui.board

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
import app.tasker.board.domain.Area
import app.tasker.board.domain.AreaLayout
import app.tasker.board.domain.Edges
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.ui.common.TaskerColors

/** Callbacks from a board (area) to the canvas screen, which maps them to use cases. */
class AreaActions(
    /** Header drag: where the board's top-left would be without snapping. */
    val onDragTo: (WorldPoint) -> Unit,
    /** Edge/corner drag: start rectangle, moving edges, total movement. */
    val onResize: (WorldRect, Edges, Float, Float) -> Unit,
    val onGestureEnd: () -> Unit,
    val onFront: () -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
    val onAddTerminal: () -> Unit,
    val onToggleAutoArrange: () -> Unit,
    val onContextMenu: () -> Unit,
    val onOpenTerminal: (TerminalId) -> Unit,
    val onCardDragging: (TerminalId?) -> Unit,
    val onDropCard: (TerminalId, WorldPoint) -> Unit,
    val onRenameTerminal: (TerminalId, String) -> Unit,
    val onCloseTerminal: (TerminalId) -> Unit,
    val onRelaunchTerminal: (TerminalId) -> Unit,
    val onToggleCollapse: (TerminalId) -> Unit,
    val onCardContextMenu: (TerminalId) -> Unit,
)

@Composable
fun AreaView(
    area: Area,
    statuses: Map<TerminalId, StatusInfo>,
    handles: Map<TerminalId, SessionHandle>,
    now: Long,
    startEditing: Boolean,
    actions: AreaActions,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(actions)
    val currentArea by rememberUpdatedState(area)
    var editing by remember(startEditing) { mutableStateOf(startEditing) }
    var confirmDelete by remember { mutableStateOf(false) }

    val cardStatuses = area.cards.mapNotNull { statuses[it.id]?.status }
    val needsInput = cardStatuses.count { it == SessionStatus.NeedsInput }
    val working = cardStatuses.count { it == SessionStatus.Working }
    val tint = area.tint?.let(TaskerColors::tint)
    val shape = RoundedCornerShape(14.dp)
    val borderColor = when {
        needsInput > 0 -> TaskerColors.needsInput
        tint != null -> tint.copy(alpha = 0.7f)
        else -> TaskerColors.areaBorder
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(TaskerColors.area)
            .border(if (needsInput > 0) 2.dp else 1.dp, borderColor, shape)
            // Right-click opens the board menu (unless a workspace inside already handled it). Presses are
            // swallowed so the canvas menu never opens behind a board.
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
                .height(Area.HEADER_HEIGHT.dp)
                .background(tint?.copy(alpha = 0.16f)?.compositeOver(TaskerColors.areaHeader) ?: TaskerColors.areaHeader)
                .pointerInput(Unit) {
                    var start = WorldPoint(0f, 0f)
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            start = currentArea.bounds.origin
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
                InlineTitleEditor(area.title, Modifier.weight(1f), 17) { title ->
                    editing = false
                    if (title != null) current.onRename(title)
                }
            } else {
                BasicText(
                    area.title,
                    Modifier.weight(1f),
                    style = TextStyle(color = TaskerColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (working > 0) Chip("$working working", TaskerColors.working)
            if (needsInput > 0) Chip("$needsInput needs input", TaskerColors.needsInput)
            val auto = area.layout == AreaLayout.Grid
            PillButton(if (auto) "Auto-arrange ✓" else "Auto-arrange", { current.onToggleAutoArrange() }, if (auto) TaskerColors.accent else TaskerColors.textMuted)
            PillButton("+ Terminal", { current.onAddTerminal() })
            CloseButton(if (confirmDelete) "Delete board?" else null) {
                if (confirmDelete) current.onDelete() else confirmDelete = true
            }
        }

        if (area.cards.isEmpty()) {
            Box(Modifier.align(Alignment.Center)) { PillButton("+ Add a terminal", { current.onAddTerminal() }) }
        }

        area.cards.forEach { card ->
            key(card.id.value) {
                var drag by remember { mutableStateOf(Offset.Zero) }
                val dragging = drag != Offset.Zero
                val shown = card.displaySize
                Box(
                    Modifier
                        .offset((card.position.x + drag.x).dp, (card.position.y + drag.y).dp)
                        .size(shown.width.dp, shown.height.dp)
                        .zIndex(if (dragging) 1f else 0f),
                ) {
                    val snapshot by rememberScreen(handles[card.id])
                    TerminalCardView(
                        card = card,
                        snapshot = snapshot,
                        status = statuses[card.id],
                        now = now,
                        onOpen = { current.onOpenTerminal(card.id) },
                        onDrag = { delta ->
                            if (drag == Offset.Zero) current.onCardDragging(card.id)
                            drag += delta
                        },
                        onDragEnd = {
                            val dropped = WorldPoint(currentArea.bounds.x + card.position.x + drag.x, currentArea.bounds.y + card.position.y + drag.y)
                            drag = Offset.Zero
                            current.onCardDragging(null)
                            current.onDropCard(card.id, dropped)
                        },
                        onRename = { current.onRenameTerminal(card.id, it) },
                        onClose = { current.onCloseTerminal(card.id) },
                        onRelaunch = { current.onRelaunchTerminal(card.id) },
                        onToggleCollapse = { current.onToggleCollapse(card.id) },
                        onContextMenu = { current.onCardContextMenu(card.id) },
                    )
                }
            }
        }

        // Resize from any edge or corner.
        var startRect by remember { mutableStateOf(area.bounds) }
        EdgeHandles(
            markColor = tint ?: TaskerColors.textMuted,
            onStart = { startRect = currentArea.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}
