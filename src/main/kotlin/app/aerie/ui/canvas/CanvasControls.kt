package app.aerie.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Board
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.onPrimaryClick
import app.aerie.ui.common.swallowPointer
import app.aerie.ui.master.MASTER_SHORTCUT

/** Vertical zoom buttons on the left edge: zoom in, zoom out, fit everything on screen. */
@Composable
fun ZoomControls(modifier: Modifier, onZoomIn: () -> Unit, onZoomOut: () -> Unit, onFit: () -> Unit) {
    Column(
        modifier
            .swallowPointer()
            .clip(RoundedCornerShape(10.dp))
            .background(AerieColors.boardHeader)
            .border(1.dp, AerieColors.boardBorder, RoundedCornerShape(10.dp))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ControlButton(onZoomIn) { BasicText("+", style = TextStyle(color = AerieColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)) }
        ControlButton(onZoomOut) { BasicText("−", style = TextStyle(color = AerieColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)) }
        ControlButton(onFit) { FitIcon() }
    }
}

/**
 * Tool buttons under the zoom buttons. For now one: show or hide the master terminal, with its status as a dot
 * (none until it has started) and highlighted while it is shown.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolControls(modifier: Modifier, masterShown: Boolean, masterStatus: SessionStatus?, onToggleMaster: () -> Unit) {
    Column(
        modifier
            .swallowPointer()
            .clip(RoundedCornerShape(10.dp))
            .background(AerieColors.boardHeader)
            .border(1.dp, AerieColors.boardBorder, RoundedCornerShape(10.dp))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TooltipArea(
            tooltip = {
                BasicText(
                    (if (masterShown) "Hide" else "Show") + " the master terminal ($MASTER_SHORTCUT)" +
                        (masterStatus?.let { " · ${it.label}" } ?: ""),
                    Modifier.clip(RoundedCornerShape(6.dp)).background(AerieColors.workspace)
                        .border(1.dp, AerieColors.boardBorder, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                )
            },
            delayMillis = 400,
            tooltipPlacement = TooltipPlacement.ComponentRect(anchor = Alignment.CenterEnd, alignment = Alignment.CenterEnd, offset = DpOffset(8.dp, 0.dp)),
        ) {
            ControlButton(onToggleMaster, selected = masterShown) {
                BasicText(">_", style = TextStyle(color = AerieColors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
                if (masterStatus != null) Box(Modifier.align(Alignment.TopEnd).padding(3.dp)) { StatusDot(masterStatus, 7.dp) }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ControlButton(onClick: () -> Unit, selected: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(
                when {
                    selected -> AerieColors.accent.copy(alpha = 0.3f)
                    hovered -> AerieColors.accent.copy(alpha = 0.2f)
                    else -> Color.Transparent
                },
            )
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onPrimaryClick(onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Four corner brackets: "fit to screen". */
@Composable
private fun FitIcon() {
    Canvas(Modifier.size(16.dp)) {
        val s = size.width
        val arm = s * 0.35f
        val w = 2.dp.toPx()
        fun l(a: Offset, b: Offset) = drawLine(AerieColors.text, a, b, w, StrokeCap.Round)
        l(Offset(0f, 0f), Offset(arm, 0f)); l(Offset(0f, 0f), Offset(0f, arm))
        l(Offset(s, 0f), Offset(s - arm, 0f)); l(Offset(s, 0f), Offset(s, arm))
        l(Offset(0f, s), Offset(arm, s)); l(Offset(0f, s), Offset(0f, s - arm))
        l(Offset(s, s), Offset(s - arm, s)); l(Offset(s, s), Offset(s, s - arm))
    }
}

/**
 * Overview of the whole canvas: boards as coloured blocks, the visible part as a frame.
 * Click or drag on it to move the view there.
 */
@Composable
fun Minimap(
    modifier: Modifier,
    boards: List<Board>,
    highlighted: Set<app.aerie.shared.kernel.BoardId>,
    /** Notes on the canvas, drawn in the note colour. */
    notes: List<WorldRect> = emptyList(),
    visible: WorldRect,
    onCenterOn: (WorldPoint) -> Unit,
) {
    val world = remember(boards, notes, visible) { unionOf(boards.map { it.bounds } + notes + visible).inflate(120f) }
    val currentWorld by rememberUpdatedState(world)
    val center by rememberUpdatedState(onCenterOn)

    Box(
        modifier
            .size(220.dp, 150.dp)
            .swallowPointer()
            .clip(RoundedCornerShape(10.dp))
            .background(AerieColors.boardHeader.copy(alpha = 0.92f))
            .border(1.dp, AerieColors.boardBorder, RoundedCornerShape(10.dp))
            .padding(6.dp),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { p -> center(toWorld(p, Size(size.width.toFloat(), size.height.toFloat()), currentWorld)) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        center(toWorld(change.position, Size(size.width.toFloat(), size.height.toFloat()), currentWorld))
                    }
                },
        ) {
            val (scale, origin) = mapping(size, world)
            fun r(rect: WorldRect) = Pair(
                Offset(origin.x + (rect.x - world.x) * scale, origin.y + (rect.y - world.y) * scale),
                Size(rect.width * scale, rect.height * scale),
            )
            for (a in boards) {
                val (o, sz) = r(a.bounds)
                val color = a.tint?.let(AerieColors::tint) ?: AerieColors.textMuted
                drawRect(color.copy(alpha = 0.35f), o, sz)
                if (a.id in highlighted) drawRect(AerieColors.needsInput, o, sz, style = Stroke(2.dp.toPx()))
            }
            for (n in notes) {
                val (o, sz) = r(n)
                drawRect(AerieColors.note.copy(alpha = 0.8f), o, sz)
            }
            val (vo, vs) = r(visible)
            drawRect(AerieColors.accent, vo, vs, style = Stroke(1.5f.dp.toPx()))
        }
    }
}

private fun mapping(canvas: Size, world: WorldRect): Pair<Float, Offset> {
    val scale = minOf(canvas.width / world.width, canvas.height / world.height)
    val origin = Offset((canvas.width - world.width * scale) / 2f, (canvas.height - world.height * scale) / 2f)
    return scale to origin
}

private fun toWorld(p: Offset, canvas: Size, world: WorldRect): WorldPoint {
    val (scale, origin) = mapping(canvas, world)
    return WorldPoint(world.x + (p.x - origin.x) / scale, world.y + (p.y - origin.y) / scale)
}

fun unionOf(rects: List<WorldRect>): WorldRect {
    if (rects.isEmpty()) return WorldRect(0f, 0f, 1f, 1f)
    val l = rects.minOf { it.x }
    val t = rects.minOf { it.y }
    val r = rects.maxOf { it.x + it.width }
    val b = rects.maxOf { it.y + it.height }
    return WorldRect(l, t, maxOf(r - l, 1f), maxOf(b - t, 1f))
}

private fun WorldRect.inflate(by: Float) = WorldRect(x - by, y - by, width + 2 * by, height + 2 * by)
