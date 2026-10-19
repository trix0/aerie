package app.tasker.ui.terminal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.tasker.ui.common.isMac
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.event.KeyEvent

/**
 * While this is in the composition, every keystroke goes to a terminal through [onSend], captured at the AWT level so
 * TUIs like Claude Code and vim get every key, Esc included. Paste ([primaryModifierLabel]V, Ctrl+Shift+V on Windows
 * and Linux) sends the clipboard. [intercept] sees each key press first and returns true for the ones it handled
 * (e.g. the shortcut that leaves the terminal). [key] restarts the capture, e.g. for another terminal.
 */
@Composable
fun CaptureTerminalKeys(key: Any, onSend: (String) -> Unit, intercept: (KeyEvent) -> Boolean = { false }) {
    val currentSend by rememberUpdatedState(onSend)
    val currentIntercept by rememberUpdatedState(intercept)
    DisposableEffect(key) {
        val dispatcher = KeyEventDispatcher { e ->
            when {
                e.id == KeyEvent.KEY_PRESSED && currentIntercept(e) -> Unit
                e.id == KeyEvent.KEY_PRESSED && isPaste(e) -> clipboardText()?.let { currentSend(it) }
                else -> KeyEncoder.encode(e)?.let { currentSend(it) }
            }
            true // the terminal owns the keyboard
        }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher)
        onDispose { KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher) }
    }
}

/** Whether [e] is a key press of [primaryModifierLabel] plus [keyCode] (Cmd on macOS, Ctrl elsewhere). */
fun isPrimary(e: KeyEvent, keyCode: Int): Boolean = e.keyCode == keyCode && if (isMac) e.isMetaDown else e.isControlDown

private fun isPaste(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_V && if (isMac) e.isMetaDown else (e.isControlDown && e.isShiftDown)

private fun clipboardText(): String? = try {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
} catch (_: Exception) {
    null
}
