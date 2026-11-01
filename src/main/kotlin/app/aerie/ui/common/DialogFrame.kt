package app.aerie.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * A modal panel over a dimmed window: clicking outside or Esc calls [onCancel], Enter calls [onSubmit] (if given).
 */
@Composable
fun DialogFrame(
    title: String,
    onCancel: () -> Unit,
    onSubmit: (() -> Unit)? = null,
    width: Dp = 460.dp,
    /** Scrolls, with a scroll bar, when taller than the window (for long forms; their content must not fill the height). */
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        val scroll = rememberScrollState()
        Box(
            Modifier
                .width(width)
                .clip(RoundedCornerShape(12.dp))
                .background(AerieColors.workspace)
                .pointerInput(Unit) { detectTapGestures { } } // clicks inside don't close
                .onPreviewKeyEvent {
                    when {
                        it.type == KeyEventType.KeyDown && it.key == Key.Enter && onSubmit != null -> { onSubmit(); true }
                        it.type == KeyEventType.KeyDown && it.key == Key.Escape -> { onCancel(); true }
                        else -> false
                    }
                },
        ) {
            Column(
                Modifier
                    .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, color = AerieColors.text)
                content()
            }
            if (scrollable) ScrollBar(scroll, Modifier.align(Alignment.CenterEnd).matchParentSize())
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
