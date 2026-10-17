package app.tasker.ui.canvas

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.tasker.canvas.domain.Edges
import java.awt.Cursor

private enum class Handle(val edges: Edges, val cursor: Int) {
    N(Edges(top = true), Cursor.N_RESIZE_CURSOR),
    S(Edges(bottom = true), Cursor.S_RESIZE_CURSOR),
    W(Edges(left = true), Cursor.W_RESIZE_CURSOR),
    E(Edges(right = true), Cursor.E_RESIZE_CURSOR),
    NW(Edges(left = true, top = true), Cursor.NW_RESIZE_CURSOR),
    NE(Edges(right = true, top = true), Cursor.NE_RESIZE_CURSOR),
    SW(Edges(left = true, bottom = true), Cursor.SW_RESIZE_CURSOR),
    SE(Edges(right = true, bottom = true), Cursor.SE_RESIZE_CURSOR),
}

private val EDGE = 10.dp
private val CORNER = 22.dp

/**
 * Grab zones on all four edges and corners of a canvas, with small visible marks. [onDrag] receives the edges
 * being moved and the total pointer movement since the drag started, in canvas units.
 */
@Composable
fun BoxScope.EdgeHandles(markColor: Color, onStart: () -> Unit, onDrag: (Edges, Float, Float) -> Unit, onEnd: () -> Unit) {
    Handle.entries.forEach { handle ->
        val placement = when (handle) {
            Handle.N -> Modifier.align(Alignment.TopCenter).padding(horizontal = CORNER).fillMaxWidth().height(EDGE)
            Handle.S -> Modifier.align(Alignment.BottomCenter).padding(horizontal = CORNER).fillMaxWidth().height(EDGE)
            Handle.W -> Modifier.align(Alignment.CenterStart).padding(vertical = CORNER).fillMaxHeight().width(EDGE)
            Handle.E -> Modifier.align(Alignment.CenterEnd).padding(vertical = CORNER).fillMaxHeight().width(EDGE)
            Handle.NW -> Modifier.align(Alignment.TopStart).size(CORNER)
            Handle.NE -> Modifier.align(Alignment.TopEnd).size(CORNER)
            Handle.SW -> Modifier.align(Alignment.BottomStart).size(CORNER)
            Handle.SE -> Modifier.align(Alignment.BottomEnd).size(CORNER)
        }
        HandleZone(handle, placement, markColor, onStart, onDrag, onEnd)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HandleZone(
    handle: Handle,
    modifier: Modifier,
    markColor: Color,
    onStart: () -> Unit,
    onDrag: (Edges, Float, Float) -> Unit,
    onEnd: () -> Unit,
) {
    val density = LocalDensity.current.density
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    var hovered by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val color = if (hovered || dragging) markColor else markColor.copy(alpha = 0.45f)

    Box(
        modifier
            .pointerHoverIcon(PointerIcon(Cursor(handle.cursor)))
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .pointerInput(Unit) {
                var total = Offset.Zero
                detectDragGestures(
                    onDragStart = { total = Offset.Zero; dragging = true; start() },
                    onDragEnd = { dragging = false; end() },
                    onDragCancel = { dragging = false; end() },
                ) { change, amount ->
                    change.consume()
                    total += amount
                    drag(handle.edges, total.x / density, total.y / density)
                }
            }
            .drawBehind { drawMark(handle, color) },
    )
}

/** Corner brackets at the corners, a short bar in the middle of each edge. */
private fun DrawScope.drawMark(handle: Handle, color: Color) {
    val stroke = 3.dp.toPx()
    val inset = 5.dp.toPx()
    val arm = 12.dp.toPx()
    val w = size.width
    val h = size.height
    fun line(a: Offset, b: Offset) = drawLine(color, a, b, strokeWidth = stroke, cap = StrokeCap.Round)
    when (handle) {
        Handle.NW -> { line(Offset(inset, inset), Offset(inset + arm, inset)); line(Offset(inset, inset), Offset(inset, inset + arm)) }
        Handle.NE -> { line(Offset(w - inset, inset), Offset(w - inset - arm, inset)); line(Offset(w - inset, inset), Offset(w - inset, inset + arm)) }
        Handle.SW -> { line(Offset(inset, h - inset), Offset(inset + arm, h - inset)); line(Offset(inset, h - inset), Offset(inset, h - inset - arm)) }
        Handle.SE -> { line(Offset(w - inset, h - inset), Offset(w - inset - arm, h - inset)); line(Offset(w - inset, h - inset), Offset(w - inset, h - inset - arm)) }
        Handle.N, Handle.S -> {
            val y = if (handle == Handle.N) inset else h - inset
            line(Offset(w / 2 - 14.dp.toPx(), y), Offset(w / 2 + 14.dp.toPx(), y))
        }
        Handle.W, Handle.E -> {
            val x = if (handle == Handle.W) inset else w - inset
            line(Offset(x, h / 2 - 14.dp.toPx()), Offset(x, h / 2 + 14.dp.toPx()))
        }
    }
}
