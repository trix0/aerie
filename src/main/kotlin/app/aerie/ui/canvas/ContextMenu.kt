package app.aerie.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Tint
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.onPrimaryClick
import app.aerie.ui.common.swallowPointer
import kotlin.math.roundToInt

/** One line of a right-click menu. */
sealed interface MenuEntry {
    /** [keepOpen]: the menu stays open after a click, for settings tried one after another. */
    class Item(val label: String, val danger: Boolean = false, val keepOpen: Boolean = false, val onClick: () -> Unit) : MenuEntry
    /** A row of colour dots; picking one (or "none") applies it. */
    class Colors(val label: String, val selected: Tint?, val keepOpen: Boolean = false, val onPick: (Tint?) -> Unit) : MenuEntry
    data object Divider : MenuEntry
}

/** A small right-click menu at [at] (window px). Any press outside it closes it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ContextMenu(at: Offset, entries: List<MenuEntry>, onDismiss: () -> Unit) {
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
                .width(240.dp)
                .shadow(16.dp, RoundedCornerShape(8.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(8.dp))
                .background(AerieColors.surface)
                .border(1.dp, AerieColors.divider, RoundedCornerShape(8.dp))
                .swallowPointer()
                .padding(4.dp),
        ) {
            entries.forEach { entry ->
                when (entry) {
                    is MenuEntry.Item -> MenuRow(entry) { if (!entry.keepOpen) dismiss(); entry.onClick() }
                    is MenuEntry.Colors -> ColorRow(entry) { tint -> if (!entry.keepOpen) dismiss(); entry.onPick(tint) }
                    MenuEntry.Divider -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 4.dp).height(1.dp).background(AerieColors.divider))
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MenuRow(item: MenuEntry.Item, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    BasicText(
        item.label,
        Modifier
            .fillMaxWidth()
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered) (if (item.danger) AerieColors.error.copy(alpha = 0.14f) else AerieColors.hover) else Color.Transparent)
            .onPrimaryClick(onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        style = TextStyle(color = if (item.danger) AerieColors.error else AerieColors.text, fontSize = 13.sp),
    )
}

@Composable
private fun ColorRow(entry: MenuEntry.Colors, onPick: (Tint?) -> Unit) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        BasicText(entry.label, style = app.aerie.ui.common.AerieType.caption.copy(color = AerieColors.textMuted))
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Swatch(null, entry.selected == null) { onPick(null) }
            Tint.entries.forEach { tint -> Swatch(tint, entry.selected == tint) { onPick(tint) } }
        }
    }
}

@Composable
private fun Swatch(tint: Tint?, selected: Boolean, onClick: () -> Unit) {
    val color = tint?.let(AerieColors::tint) ?: AerieColors.boardBorder
    Box(
        Modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(color)
            .then(if (selected) Modifier.border(2.dp, AerieColors.text, CircleShape) else Modifier)
            .onPrimaryClick(onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (tint == null) BasicText("∅", style = TextStyle(color = AerieColors.text, fontSize = 10.sp))
    }
}
