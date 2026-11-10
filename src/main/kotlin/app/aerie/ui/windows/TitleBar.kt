package app.aerie.ui.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.ui.common.AerieColors
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations
import java.awt.Window

/** Height of Aerie's own title bar, in AWT units (= dp before the interface size is applied). */
private const val TITLE_BAR_HEIGHT = 32f

/**
 * A window without the system's title bar: Aerie draws a slim bar in its own colours with [title], and the JetBrains
 * Runtime keeps the native window buttons (min/max/close on Windows, traffic lights on macOS), dragging, double-click
 * to maximize, snapping and resizing. Falls back to the system title bar when the runtime cannot do this.
 * Must be called outside `WithAppearance`, so its dp are AWT units.
 */
@Composable
fun WithTitleBar(window: Window, title: String, content: @Composable () -> Unit) {
    val dark = AerieColors.palette.dark
    val installed = remember(window) { install(window) }
    // The native buttons follow the theme.
    LaunchedEffect(installed, dark) {
        installed ?: return@LaunchedEffect
        runCatching { installed.putProperty("controls.dark", dark); JBR.getWindowDecorations().setCustomTitleBar(window as java.awt.Frame, installed) }
    }
    Column(Modifier.fillMaxSize()) {
        if (installed != null) Box(
            Modifier
                .fillMaxWidth()
                .height(TITLE_BAR_HEIGHT.dp)
                .background(AerieColors.board)
                // Nothing here is clickable: every press on the bar moves the window (or maximizes it on a double-click).
                .pointerInput(installed) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            installed.forceHitTest(event.changes.any { it.isConsumed })
                        }
                    }
                }
                .padding(start = installed.leftInset.dp + 12.dp, end = installed.rightInset.dp + 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                title,
                style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f)) { content() }
    }
}

private fun install(window: Window): WindowDecorations.CustomTitleBar? = try {
    if (!JBR.isWindowDecorationsSupported()) {
        null
    } else {
        val decorations = JBR.getWindowDecorations()
        decorations.createCustomTitleBar().also { bar ->
            bar.height = TITLE_BAR_HEIGHT
            decorations.setCustomTitleBar(window as? java.awt.Frame ?: return null, bar)
        }
    }
} catch (_: Throwable) {
    null // not the JetBrains Runtime, or an older one: keep the system title bar
}
