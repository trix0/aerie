package app.tasker.ui.windows

import androidx.compose.runtime.staticCompositionLocalOf
import app.tasker.shared.kernel.TerminalId
import app.tasker.windows.application.CloseTerminalWindow
import app.tasker.windows.application.OpenTerminalWindow
import app.tasker.windows.application.TerminalWindow
import app.tasker.windows.application.TerminalWindows
import kotlinx.coroutines.flow.StateFlow
import java.awt.Frame
import java.awt.Window

/** Tasker's OS windows besides the main one, as the UI sees them: the terminals popped out of the canvas. */
class TaskerWindows(
    private val terminals: TerminalWindows,
    private val openWindow: OpenTerminalWindow,
    private val closeWindow: CloseTerminalWindow,
) {
    val open: StateFlow<List<TerminalWindow>> = terminals.open

    /** The AWT window of each popped-out terminal, once it is on screen (to bring it to the front). */
    private val frames = mutableMapOf<TerminalId, Window>()

    fun isPoppedOut(id: TerminalId): Boolean = terminals.isOpen(id)

    /** Opens [id] in its own window, or brings its window to the front when it has one already. */
    fun popOut(id: TerminalId) {
        if (openWindow(id) == OpenTerminalWindow.Result.AlreadyOpen) bringToFront(id)
    }

    /** Closes [id]'s window: it is shown on the canvas again. */
    fun popIn(id: TerminalId) {
        closeWindow(id)
    }

    fun bringToFront(id: TerminalId) {
        val window = frames[id] ?: return
        if (window is Frame) window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
        window.toFront()
        window.requestFocus()
    }

    internal fun register(id: TerminalId, window: Window) {
        frames[id] = window
    }

    internal fun unregister(id: TerminalId) {
        frames -= id
    }
}

/** Tasker's windows, for the UI in every window. */
val LocalTaskerWindows = staticCompositionLocalOf<TaskerWindows> { error("TaskerWindows not provided") }

/**
 * The OS window this part of the UI is in. Keyboard capture uses it to take only the keys typed into its own window,
 * so two windows never fight over the keyboard.
 */
val LocalAwtWindow = staticCompositionLocalOf<Window?> { null }
