package app.aerie.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A modal dialog over a dimmed window: clicking outside, the ✕ or Esc calls [onCancel]; Enter calls [onSubmit] (if
 * given). A header with [title] (and [subtitle]) and a [footer] for the buttons stay in place; the content between
 * them scrolls when [scrollable] and taller than the window. [height] fixes the height (dialogs with a side
 * navigation, whose pages differ in length); [bodyPadding] is the content's padding (zero for such dialogs).
 * Width and height shrink to fit a small window.
 */
@Composable
fun DialogFrame(
    title: String,
    onCancel: () -> Unit,
    onSubmit: (() -> Unit)? = null,
    width: Dp = 480.dp,
    scrollable: Boolean = false,
    subtitle: String? = null,
    height: Dp? = null,
    bodyPadding: PaddingValues = PaddingValues(horizontal = Space.xl, vertical = Space.l),
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (AerieColors.palette.dark) Color(0x8C000000) else Color(0x59000000)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        val maxW = (maxWidth - Space.xxl * 2).coerceAtLeast(320.dp)
        val maxH = (maxHeight - Space.xxl * 2).coerceAtLeast(240.dp)
        val sized = Modifier.width(minOf(width, maxW)).let { m -> if (height != null) m.height(minOf(height, maxH)) else m.heightIn(max = maxH) }
        Column(
            sized
                .shadow(24.dp, Radius.dialog, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(Radius.dialog)
                .background(AerieColors.surface)
                .border(1.dp, AerieColors.divider, Radius.dialog)
                .pointerInput(Unit) { detectTapGestures { } } // clicks inside don't close
                .onPreviewKeyEvent {
                    when {
                        it.type == KeyEventType.KeyDown && it.key == Key.Enter && onSubmit != null -> { onSubmit(); true }
                        it.type == KeyEventType.KeyDown && it.key == Key.Escape -> { onCancel(); true }
                        else -> false
                    }
                },
        ) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.m, top = Space.l, bottom = Space.m),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f).padding(top = Space.xxs), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                    Text(title, style = AerieType.title, color = AerieColors.text)
                    subtitle?.let { Text(it, style = AerieType.help, color = AerieColors.textMuted) }
                }
                SymbolButton("✕", "Close (Esc)", onCancel)
            }
            HorizontalLine()
            // Body
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxWidth().weight(1f, fill = height != null)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (height != null) Modifier.fillMaxHeight() else Modifier)
                        .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
                        .padding(bodyPadding),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                    content = content,
                )
                if (scrollable) ScrollBar(scroll, Modifier.matchParentSize())
            }
            // Footer
            if (footer != null) {
                HorizontalLine()
                Row(
                    Modifier.fillMaxWidth().background(AerieColors.surfaceRaised.copy(alpha = 0.5f)).padding(horizontal = Space.xl, vertical = Space.m),
                    horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = footer,
                )
            }
        }
    }
}

/** A thin vertical scroll bar for [state], shown only while there is something to scroll. */
@Composable
fun ScrollBar(state: ScrollState, modifier: Modifier = Modifier) {
    if (state.maxValue <= 0) return
    Box(modifier) {
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp))
    }
}
