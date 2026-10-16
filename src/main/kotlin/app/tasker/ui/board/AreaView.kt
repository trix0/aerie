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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.tasker.board.domain.Area
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick
import app.tasker.board.domain.AreaLayout
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed

/** Callbacks from an area to the board screen (which maps them to use cases). */
class AreaActions(
    val onMove: (Offset) -> Unit,
    val onResize: (Offset) -> Unit,
    val onFront: () -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
    val onAddTerminal: () -> Unit,
    val onOpenTerminal: (TerminalId) -> Unit,
    val onCardDragging: (TerminalId?) -> Unit,
    val onDropCard: (TerminalId, WorldPoint) -> Unit,
    val onRenameTerminal: (TerminalId, String) -> Unit,
    val onCloseTerminal: (TerminalId) -> Unit,
    val onRelaunchTerminal: (TerminalId) -> Unit,
    val onToggleAutoArrange: () -> Unit,
    val onContextMenu: () -> Unit,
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
    var editing by remember(startEditing) { mutableStateOf(startEditing) }
    var confirmDelete by remember { mutableStateOf(false) }

    val cardStatuses = area.cards.mapNotNull { statuses[it.id]?.status }
    val needsInput = cardStatuses.count { it == SessionStatus.NeedsInput }
    val working = cardStatuses.count { it == SessionStatus.Working }
    val shape = RoundedCornerShape(14.dp)

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(TaskerColors.area)
            .border(if (needsInput > 0) 2.dp else 1.dp, if (needsInput > 0) TaskerColors.needsInput else TaskerColors.areaBorder, shape)
            // Right-click opens the area menu; presses are swallowed so the canvas menu never opens behind an area.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) current.onContextMenu()
                        event.changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
                    }
                }
            },
    ) {
        // Header: drag to move, double-click title to rename.
        Row(
            Modifier
                .fillMaxWidth()
                .height(Area.HEADER_HEIGHT.dp)
                .background(TaskerColors.areaHeader)
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { current.onFront() }) { change, amount ->
                        change.consume()
                        current.onMove(Offset(amount.x / density, amount.y / density))
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { editing = true }, onTap = { current.onFront() }) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
            BasicText(
                if (confirmDelete) "Delete area?" else "✕",
                Modifier.onPrimaryClick { if (confirmDelete) current.onDelete() else confirmDelete = true },
                style = TextStyle(color = if (confirmDelete) TaskerColors.error else TaskerColors.textMuted, fontSize = 13.sp),
            )
        }

        if (area.cards.isEmpty()) {
            Box(Modifier.align(Alignment.Center)) { PillButton("+ Add a terminal", { current.onAddTerminal() }) }
        }

        area.cards.forEach { card ->
            key(card.id.value) {
                var drag by remember { mutableStateOf(Offset.Zero) }
                val dragging = drag != Offset.Zero
                Box(
                    Modifier
                        .offset((card.position.x + drag.x).dp, (card.position.y + drag.y).dp)
                        .size(card.size.width.dp, card.size.height.dp)
                        .zIndex(if (dragging) 1f else 0f),
                ) {
                    val handle = handles[card.id]
                    val snapshot by rememberScreen(handle)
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
                            val dropped = WorldPoint(
                                area.bounds.x + card.position.x + drag.x,
                                area.bounds.y + card.position.y + drag.y,
                            )
                            drag = Offset.Zero
                            current.onCardDragging(null)
                            current.onDropCard(card.id, dropped)
                        },
                        onRename = { current.onRenameTerminal(card.id, it) },
                        onClose = { current.onCloseTerminal(card.id) },
                        onRelaunch = { current.onRelaunchTerminal(card.id) },
                    )
                }
            }
        }

        // Resize handle, bottom-right corner.
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(18.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        current.onResize(Offset(amount.x / density, amount.y / density))
                    }
                },
        ) {
            BasicText("◢", Modifier.align(Alignment.Center), style = TextStyle(color = TaskerColors.textMuted, fontSize = 10.sp))
        }
    }
}
