package app.aerie.ui.terminal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.aerie.ui.common.isMac
import app.aerie.ui.windows.LocalAwtWindow
import java.awt.Component
import java.awt.KeyEventDispatcher
import java.awt.Window
import javax.swing.SwingUtilities
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.event.KeyEvent

/**
 * While this is in the composition, every keystroke goes to a terminal through [onSend], captured at the AWT level so
 * TUIs like Claude Code and vim get every key, Esc included. Paste ([primaryModifierLabel]V, also Ctrl+Shift+V on Windows
 * and Linux) sends the clipboard through [onPaste]. [intercept] sees each key press first and returns true for the ones it handled
 * (e.g. the shortcut that leaves the terminal). [key] restarts the capture, e.g. for another terminal. Only keys typed
 * into this UI's own window ([LocalAwtWindow]) are taken; other Aerie windows keep theirs.
 */
@Composable
fun CaptureTerminalKeys(key: Any, onSend: (String) -> Unit, onPaste: (String) -> Unit, intercept: (KeyEvent) -> Boolean = { false }) {
    val currentSend by rememberUpdatedState(onSend)
    val currentPaste by rememberUpdatedState(onPaste)
    val currentIntercept by rememberUpdatedState(intercept)
    val currentSyncPush by rememberUpdatedState(app.aerie.ui.settings.LocalSyncPush.current)
    val window = LocalAwtWindow.current
    DisposableEffect(key, window) {
        val dispatcher = KeyEventDispatcher { e ->
            if (window != null && !isIn(e.component, window)) return@KeyEventDispatcher false
            when {
                e.id == KeyEvent.KEY_PRESSED && currentIntercept(e) -> Unit
                e.id == KeyEvent.KEY_PRESSED && isSyncPush(e) && currentSyncPush != null -> currentSyncPush?.invoke()
                e.id == KeyEvent.KEY_PRESSED && isPaste(e) -> clipboardText()?.let { currentPaste(it) }
                else -> KeyEncoder.encode(e)?.let { currentSend(it) }
            }
            true // the terminal owns the keyboard
        }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher)
        onDispose { KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher) }
    }
}

/** Whether [component] is inside [window], or inside a window it owns (a popup of it). */
private fun isIn(component: Component?, window: Window): Boolean {
    var w: Window? = component as? Window ?: component?.let { SwingUtilities.getWindowAncestor(it) }
    while (w != null) {
        if (w === window) return true
        w = w.owner
    }
    return false
}

/** Whether [e] is a key press of [primaryModifierLabel] plus [keyCode] (Cmd on macOS, Ctrl elsewhere). */
fun isPrimary(e: KeyEvent, keyCode: Int): Boolean = e.keyCode == keyCode && if (isMac) e.isMetaDown else e.isControlDown

/** In a terminal: ⌘S on macOS; Ctrl+Shift+S elsewhere (Ctrl+S belongs to the program there). */
private fun isSyncPush(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_S && if (isMac) e.isMetaDown else e.isControlDown && e.isShiftDown

/** Cmd+V on macOS; Ctrl+V (as in Windows Terminal) or Ctrl+Shift+V elsewhere. */
private fun isPaste(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_V && if (isMac) e.isMetaDown else e.isControlDown

internal fun clipboardText(): String? = try {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
} catch (_: Exception) {
    null
}
