package app.tasker.ui.windows

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import app.tasker.windows.application.WindowBounds
import java.awt.GraphicsEnvironment
import java.awt.Rectangle

/**
 * A window's state, placed at [saved] bounds when they are still on a screen (a monitor may have been unplugged since);
 * otherwise [defaultSize] at the system's default spot.
 */
@Composable
fun rememberPlacedWindowState(saved: WindowBounds?, defaultSize: DpSize): WindowState {
    val bounds = saved?.takeIf(::isOnScreen)
    return rememberWindowState(
        placement = if (bounds?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = bounds?.let { WindowPosition(it.x.dp, it.y.dp) } ?: WindowPosition.PlatformDefault,
        size = bounds?.let { DpSize(it.width.dp, it.height.dp) } ?: defaultSize,
    )
}

/** Reports [state]'s bounds whenever the window is moved, resized, maximised or restored. */
@Composable
fun TrackBounds(state: WindowState, onChange: (WindowBounds) -> Unit) {
    LaunchedEffect(state) {
        // While maximised the position and size are the screen's; the last floating ones are kept to restore to.
        var floating: WindowBounds? = null
        snapshotFlow { Triple(state.position, state.size, state.placement) }.collect { (position, size, placement) ->
            if (placement == WindowPlacement.Floating && position is WindowPosition.Absolute) {
                floating = WindowBounds(position.x.value.toInt(), position.y.value.toInt(), size.width.value.toInt(), size.height.value.toInt())
            }
            floating?.let { onChange(it.copy(maximized = placement == WindowPlacement.Maximized)) }
        }
    }
}

/** Whether a good part of the title bar is on one of the screens, so the user can grab the window. */
private fun isOnScreen(b: WindowBounds): Boolean = try {
    val titleBar = Rectangle(b.x, b.y, b.width, 40)
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { screen ->
        val visible = screen.defaultConfiguration.bounds.intersection(titleBar)
        !visible.isEmpty && visible.width >= minOf(100, b.width)
    }
} catch (_: Exception) {
    false
}
