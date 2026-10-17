package app.tasker.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.Workspace
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.sessions.domain.TerminalSize
import app.tasker.ui.canvas.Chip
import app.tasker.ui.canvas.PillButton
import app.tasker.ui.canvas.StatusDot
import app.tasker.ui.canvas.rememberScreen
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.isMac
import app.tasker.ui.common.swallowPointer
import app.tasker.ui.common.primaryModifierLabel
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.event.KeyEvent

/**
 * The maximised terminal. All keystrokes go straight to the session (captured at the AWT level so
 * TUIs like Claude Code and vim get every key, Esc included). [primaryModifierLabel]Enter returns to the canvas.
 */
@Composable
fun FocusedTerminal(
    workspace: Workspace,
    handle: SessionHandle?,
    status: StatusInfo?,
    onSend: (String) -> Unit,
    onResize: (TerminalSize) -> Unit,
    onClose: () -> Unit,
) {
    val snapshot by rememberScreen(handle)
    val currentSend by rememberUpdatedState(onSend)
    val currentClose by rememberUpdatedState(onClose)

    DisposableEffect(workspace.id) {
        val dispatcher = KeyEventDispatcher { e ->
            val primary = if (isMac) e.isMetaDown else e.isControlDown
            when {
                e.id == KeyEvent.KEY_PRESSED && e.keyCode == KeyEvent.VK_ENTER && primary -> currentClose()
                e.id == KeyEvent.KEY_PRESSED && isPaste(e) -> clipboardText()?.let { currentSend(it) }
                else -> KeyEncoder.encode(e)?.let { currentSend(it) }
            }
            true // the terminal owns the keyboard while focused
        }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher)
        onDispose { KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher) }
    }

    Column(Modifier.fillMaxSize().swallowPointer().background(Color(0xF00E1014)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusDot(status?.status, 12.dp)
            BasicText(workspace.title, style = TextStyle(color = TaskerColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
            status?.let { Chip(it.status.label, TaskerColors.of(it.status)) }
            BasicText(
                workspace.config.command.ifBlank { "shell" } + " · " + workspace.config.workingDirectory,
                style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp),
            )
            Spacer(Modifier.weight(1f))
            BasicText("${primaryModifierLabel}Enter to go back", style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp))
            PillButton("Back to board", onClose)
        }
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(TaskerColors.terminalBackground).padding(10.dp),
        ) {
            val cell = rememberCellSize(FONT_SIZE)
            val columns = (constraints.maxWidth / cell.width).toInt().coerceAtLeast(20)
            val rows = (constraints.maxHeight / cell.height).toInt().coerceAtLeast(5)
            LaunchedEffect(workspace.id, columns, rows) { onResize(TerminalSize(columns, rows)) }
            TerminalCanvas(snapshot, Modifier.fillMaxSize(), fontSize = FONT_SIZE, fit = false, showCursor = true)
        }
    }
}

private val FONT_SIZE = 14.sp

private fun isPaste(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_V && if (isMac) e.isMetaDown else (e.isControlDown && e.isShiftDown)

private fun clipboardText(): String? = try {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
} catch (_: Exception) {
    null
}
