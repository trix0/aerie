package app.tasker.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick
import app.tasker.ui.common.swallowPointer
import kotlin.math.roundToInt

class MenuItem(val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** A small right-click menu at [at] (window px). Any press outside it closes it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ContextMenu(at: Offset, items: List<MenuItem>, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Press && event.changes.none { it.isConsumed }) {
                        event.changes.forEach { it.consume() }
                        dismiss()
                    }
                }
            }
        },
    ) {
        Column(
            Modifier
                .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
                .width(220.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(TaskerColors.areaHeader)
                .border(1.dp, TaskerColors.areaBorder, RoundedCornerShape(8.dp))
                .swallowPointer()
                .padding(vertical = 4.dp),
        ) {
            items.forEach { item ->
                var hovered by remember { mutableStateOf(false) }
                BasicText(
                    item.label,
                    Modifier
                        .fillMaxWidth()
                        .onPointerEvent(PointerEventType.Enter) { hovered = true }
                        .onPointerEvent(PointerEventType.Exit) { hovered = false }
                        .background(if (hovered) TaskerColors.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .onPrimaryClick { dismiss(); item.onClick() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(color = if (item.danger) TaskerColors.error else TaskerColors.text, fontSize = 13.sp),
                )
            }
        }
    }
}
