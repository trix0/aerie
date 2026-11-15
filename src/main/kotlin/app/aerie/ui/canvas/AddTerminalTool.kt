package app.aerie.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.ui.common.AerieColors

/**
 * Board header tool for new terminals, drawn like a tool in an image editor's toolbox: an icon only, with a small
 * triangle in the bottom-right corner that marks a flyout. A click starts [agent] (the project's default preset);
 * the triangle, a right-click or press-and-hold opens [onMenu] (the other presets). The name shows as a tooltip.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun AddTerminalTool(agent: String, onAdd: () -> Unit, onMenu: () -> Unit) {
    val add by rememberUpdatedState(onAdd)
    val menu by rememberUpdatedState(onMenu)
    var hovered by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    TooltipArea(
        tooltip = {
            BasicText(
                "New $agent terminal · right-click or hold for other agents",
                Modifier.clip(RoundedCornerShape(6.dp)).background(AerieColors.workspace)
                    .border(1.dp, AerieColors.boardBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
            )
        },
        delayMillis = 400,
        tooltipPlacement = TooltipPlacement.ComponentRect(anchor = Alignment.BottomCenter, alignment = Alignment.BottomCenter, offset = DpOffset(0.dp, 6.dp)),
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    when {
                        pressed -> AerieColors.accent.copy(alpha = 0.32f)
                        hovered -> AerieColors.accent.copy(alpha = 0.2f)
                        else -> Color.Transparent
                    },
                )
                .border(1.dp, if (hovered) AerieColors.accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(6.dp))
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent()
                            if (down.type != PointerEventType.Press) continue
                            val change = down.changes.first()
                            if (down.buttons.isSecondaryPressed) {
                                change.consume()
                                menu()
                                continue
                            }
                            if (!down.buttons.isPrimaryPressed) continue
                            change.consume()
                            val inCorner = change.position.x > size.width * 0.62f && change.position.y > size.height * 0.62f
                            if (inCorner) {
                                menu()
                                continue
                            }
                            pressed = true
                            val up: PointerEvent? = withTimeoutOrNull(450L) {
                                var e: PointerEvent
                                do { e = awaitPointerEvent() } while (e.type != PointerEventType.Release)
                                e
                            }
                            pressed = false
                            if (up == null) {
                                menu()
                            } else {
                                val p = up.changes.first()
                                p.consume()
                                if (p.position.x in 0f..size.width.toFloat() && p.position.y in 0f..size.height.toFloat()) add()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            NewTerminalIcon(AerieColors.text, AerieColors.accent)
            FlyoutTriangle(Modifier.align(Alignment.BottomEnd), AerieColors.textMuted)
        }
    }
}

/** A terminal window with a prompt (>_) and a plus badge in its top-right corner. */
@Composable
private fun NewTerminalIcon(color: Color, badge: Color) {
    Canvas(Modifier.size(18.dp)) {
        val s = size.width
        val w = 1.6f.dp.toPx()
        // Window, leaving room top-right for the plus.
        drawRoundRect(color, Offset(w / 2, s * 0.22f), Size(s * 0.82f, s * 0.68f), CornerRadius(2.5f.dp.toPx()), style = Stroke(w))
        // Prompt: ">" and "_".
        val chevron = Path().apply {
            moveTo(s * 0.18f, s * 0.42f)
            lineTo(s * 0.32f, s * 0.555f)
            lineTo(s * 0.18f, s * 0.69f)
        }
        drawPath(chevron, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(s * 0.40f, s * 0.71f), Offset(s * 0.60f, s * 0.71f), w, StrokeCap.Round)
        // Plus badge over the top-right corner.
        val c = Offset(s * 0.80f, s * 0.22f)
        val r = s * 0.22f
        drawCircle(badge, r, c)
        val arm = r * 0.55f
        val bw = 1.5f.dp.toPx()
        drawLine(Color.White, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), bw, StrokeCap.Round)
        drawLine(Color.White, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), bw, StrokeCap.Round)
    }
}

/** The small filled triangle in a tool's bottom-right corner that says "more tools here". */
@Composable
private fun FlyoutTriangle(modifier: Modifier, color: Color) {
    Canvas(modifier.size(8.dp)) {
        val s = size.width
        val inset = 1.5f.dp.toPx()
        val path = Path().apply {
            moveTo(s - inset, s * 0.25f)
            lineTo(s - inset, s - inset)
            lineTo(s * 0.25f, s - inset)
            close()
        }
        drawPath(path, color)
    }
}
