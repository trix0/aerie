package app.tasker.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.tasker.app.TaskerServices
import app.tasker.board.domain.AreaLayout
import app.tasker.board.domain.Board
import app.tasker.board.domain.Viewport
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.primaryModifierLabel
import app.tasker.ui.common.swallowPointer
import kotlinx.coroutines.delay

/**
 * The infinite canvas. Click empty space to create an area, drag empty space to pan,
 * scroll to pan, Cmd/Ctrl + scroll to zoom around the cursor.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BoardScreen(
    services: TaskerServices,
    board: Board,
    statuses: Map<TerminalId, StatusInfo>,
    handles: Map<TerminalId, SessionHandle>,
    now: Long,
    onOpenTerminal: (TerminalId) -> Unit,
    onAddTerminal: (AreaId) -> Unit,
) {
    val density = LocalDensity.current.density
    var viewport by remember { mutableStateOf(board.viewport) }
    var newAreaId by remember { mutableStateOf<AreaId?>(null) }
    var draggingCard by remember { mutableStateOf<TerminalId?>(null) }
    var menu by remember { mutableStateOf<BoardMenu?>(null) }
    var lastPress by remember { mutableStateOf(Offset.Zero) }

    // Persist the viewport shortly after the user stops panning/zooming.
    LaunchedEffect(viewport) {
        delay(400)
        services.changeViewport(viewport)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(TaskerColors.canvas)
            .clipToBounds()
            .drawBehind { drawDotGrid(viewport, density) }
            // Remember where every press happens (Initial pass runs before areas see it), for menu placement.
            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> lastPress = e.changes.first().position }
            // Right-click on empty canvas: canvas menu. Areas consume their own presses, so this only fires on empty space.
            .onPointerEvent(PointerEventType.Press) { e ->
                if (e.buttons.isSecondaryPressed && e.changes.none { it.isConsumed }) {
                    val p = e.changes.first().position
                    menu = BoardMenu(p, viewport.toWorld(p.x / density, p.y / density), null)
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
                viewport = if (mods.isCtrlPressed || mods.isMetaPressed) {
                    val factor = if (delta.y < 0) 1.1f else 1f / 1.1f
                    viewport.zoomedAt(change.position.x / density, change.position.y / density, factor)
                } else {
                    viewport.pannedBy(-delta.x * SCROLL_SPEED, -delta.y * SCROLL_SPEED)
                }
            },
    ) {
        board.areas.forEach { area ->
            key(area.id.value) {
                val holdsDraggedCard = area.cards.any { it.id == draggingCard }
                WorldItem(area.bounds, viewport, Modifier.zIndex(if (holdsDraggedCard) 10f else 0f)) {
                    AreaView(
                        area = area,
                        statuses = statuses,
                        handles = handles,
                        now = now,
                        startEditing = area.id == newAreaId,
                        actions = AreaActions(
                            onMove = { d -> services.moveArea(area.id, d.x, d.y) },
                            onResize = { d -> services.resizeArea(area.id, d.x, d.y) },
                            onFront = { services.moveArea.bringToFront(area.id) },
                            onRename = { services.renameArea(area.id, it); newAreaId = null },
                            onDelete = { services.removeArea(area.id) },
                            onAddTerminal = { onAddTerminal(area.id) },
                            onOpenTerminal = onOpenTerminal,
                            onCardDragging = { draggingCard = it },
                            onDropCard = { id, at ->
                                board.findCard(id)?.second?.let { services.moveTerminal(id, at, it.size) }
                            },
                            onRenameTerminal = { id, title -> services.renameTerminal(id, title) },
                            onCloseTerminal = { services.removeTerminal(it) },
                            onRelaunchTerminal = { id ->
                                board.findCard(id)?.second?.let { services.startSession(id, it.config.command, it.config.workingDirectory) }
                            },
                            onToggleAutoArrange = { services.arrangeArea.setAutoArrange(area.id, area.layout != AreaLayout.Grid) },
                            onContextMenu = {
                                menu = BoardMenu(lastPress, viewport.toWorld(lastPress.x / density, lastPress.y / density), area.id)
                            },
                        ),
                    )
                }
            }
        }

        if (board.areas.isEmpty()) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("Right-click anywhere to create an area", style = TextStyle(color = TaskerColors.text, fontSize = 18.sp))
                BasicText(
                    "Areas are your steps — e.g. Planning, Implementing, Review. Add terminals inside them.",
                    Modifier.padding(top = 6.dp),
                    style = TextStyle(color = TaskerColors.textMuted, fontSize = 13.sp),
                )
            }
        }

        Hud(
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
            viewport = viewport,
            onZoom = { factor -> viewport = viewport.copy(zoom = (viewport.zoom * factor).coerceIn(Viewport.MIN_ZOOM, Viewport.MAX_ZOOM)) },
            onReset = { viewport = Viewport() },
        )

        val waiting = board.allCards.filter { statuses[it.id]?.status == SessionStatus.NeedsInput }
        if (waiting.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(16.dp).swallowPointer().clip(RoundedCornerShape(8.dp))
                    .background(TaskerColors.needsInput.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(
                    "${waiting.size} waiting for you",
                    style = TextStyle(color = TaskerColors.needsInput, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                )
                PillButton("Open next (${primaryModifierLabel}J)", { onOpenTerminal(waiting.first().id) }, TaskerColors.needsInput)
            }
        }

        menu?.let { m ->
            val area = m.areaId?.let { board.area(it) }
            val items = if (area == null) {
                listOf(MenuItem("New area here") { newAreaId = services.createArea(m.world) })
            } else {
                val auto = area.layout == AreaLayout.Grid
                listOf(
                    MenuItem("Add terminal") { onAddTerminal(area.id) },
                    MenuItem("Arrange terminals now") { services.arrangeArea.now(area.id) },
                    MenuItem(if (auto) "Turn auto-arrange off" else "Turn auto-arrange on") {
                        services.arrangeArea.setAutoArrange(area.id, !auto)
                    },
                    MenuItem("New area here") { newAreaId = services.createArea(m.world) },
                    MenuItem("Delete area", danger = true) { services.removeArea(area.id) },
                )
            }
            ContextMenu(m.screen, items) { menu = null }
        }
    }
}

/** An open right-click menu: where it is on screen, the board point under it, and the area it is for (if any). */
private data class BoardMenu(val screen: Offset, val world: WorldPoint, val areaId: AreaId?)

@Composable
private fun Hud(modifier: Modifier, viewport: Viewport, onZoom: (Float) -> Unit, onReset: () -> Unit) {
    Row(
        modifier.swallowPointer().clip(RoundedCornerShape(8.dp)).background(TaskerColors.areaHeader).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PillButton("−", { onZoom(1f / 1.2f) })
        BasicText("${(viewport.zoom * 100).toInt()}%", style = TextStyle(color = TaskerColors.text, fontSize = 12.sp))
        PillButton("+", { onZoom(1.2f) })
        PillButton("Reset", onReset)
        BasicText(
            "Right-click for menu · drag to pan · ${primaryModifierLabel}scroll to zoom · click a card to open it",
            style = TextStyle(color = TaskerColors.textMuted, fontSize = 11.sp),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDotGrid(viewport: Viewport, density: Float) {
    val step = GRID_STEP * viewport.zoom * density
    if (step < 12f) return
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
    drawPoints(points, PointMode.Points, TaskerColors.gridDot, strokeWidth = 2.4f * density, cap = StrokeCap.Round)
}

private const val GRID_STEP = 24f
private const val SCROLL_SPEED = 40f
