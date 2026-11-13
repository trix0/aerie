package app.aerie.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Workspace
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.sessions.application.SessionHandle
import app.aerie.sessions.domain.MouseInput
import app.aerie.sessions.domain.TerminalSize
import app.aerie.ui.canvas.Chip
import app.aerie.ui.canvas.PillButton
import app.aerie.ui.canvas.StatusDot
import app.aerie.ui.canvas.rememberView
import app.aerie.ui.common.AerieColors
import app.aerie.ui.settings.LocalTerminalFont
import app.aerie.ui.common.swallowPointer
import app.aerie.ui.common.primaryModifierLabel
import app.aerie.ui.common.isMac
import java.awt.event.KeyEvent

/**
 * The maximised terminal. All keystrokes go straight to the session (copy aside) (captured at the AWT level so
 * TUIs like Claude Code and vim get every key, Esc included). [primaryModifierLabel]Enter returns to the canvas.
 */
@Composable
fun FocusedTerminal(
    workspace: Workspace,
    handle: SessionHandle?,
    status: StatusInfo?,
    onSend: (String) -> Unit,
    onPaste: (String) -> Unit,
    onResize: (TerminalSize) -> Unit,
    /** Scrolls the history by this many lines (up positive). */
    onScroll: (Int) -> Unit,
    onLive: () -> Unit,
    /** Clicks, drags and the wheel for a program that asked for the mouse. */
    onMouse: (MouseInput) -> Unit,
    /** Opens the terminal in its own window (and leaves this view). */
    onPopOut: () -> Unit,
    onClose: () -> Unit,
    /** How many other terminals (here and in other projects) wait for the user. */
    waitingOthers: Int = 0,
    /** Opens the next terminal that waits for the user. */
    onNextWaiting: () -> Unit = {},
) {
    val view by rememberView(handle)
    val selection = remember(workspace.id) { TerminalSelection() }
    CaptureTerminalKeys(workspace.id, onSend, onPaste) { e ->
        when {
            isCopy(e, selection.range != null) -> { selection.copy(handle); true }
            pageScroll(e, view) != null -> { onScroll(pageScroll(e, view)!!); true }
            isPrimary(e, KeyEvent.VK_ENTER) -> { onClose(); true }
            isNextWaitingInTerminal(e) -> { onNextWaiting(); true }
            else -> { if (!isModifierKey(e)) selection.clear(); false }
        }
    }

    Column(Modifier.fillMaxSize().swallowPointer().background(AerieColors.canvas.copy(alpha = 0.94f)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusDot(status?.status, 12.dp)
            BasicText(workspace.title, style = TextStyle(color = AerieColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
            status?.let { Chip(it.status.label, AerieColors.of(it.status)) }
            // Only the folder, on one line: the command can be very long (agent options, a project's launch wrapper).
            BasicText(
                workspace.config.workingDirectory.replace(System.getProperty("user.home"), "~"),
                Modifier.weight(1f),
                style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            app.aerie.ui.canvas.ProgressLabel(workspace.id, maxWidth = 280.dp, fontSize = 12)
            app.aerie.ui.terminal.TerminalActionBar(workspace.id, compact = false)
            // Another terminal needs an answer: the canvas banner is hidden behind this view, so say it here.
            if (waitingOthers > 0) {
                PillButton("$waitingOthers more waiting for you ·$NEXT_WAITING_IN_TERMINAL", onNextWaiting, AerieColors.needsInput)
            }
            BasicText("${primaryModifierLabel}Enter to go back", style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp), maxLines = 1)
            PillButton("Open in new window", onPopOut)
            PillButton("Back to board", onClose)
        }
        CompositionLocalProvider(LocalTerminalTint provides workspace.terminalTint) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(terminalBackground).padding(10.dp),
            ) {
                val fontSize = LocalTerminalFont.current.size
                val cell = rememberCellSize(fontSize)
                val columns = (constraints.maxWidth / cell.width).toInt().coerceAtLeast(20)
                val rows = (constraints.maxHeight / cell.height).toInt().coerceAtLeast(5)
                LaunchedEffect(workspace.id, columns, rows) { onResize(TerminalSize(columns, rows)) }
                InteractiveTerminal(view, handle, selection, fontSize, showCursor = true, onScroll, onLive, onPaste, Modifier.fillMaxSize(), onMouse = onMouse)
            }
        }
    }
}

/**
 * In an open terminal, the key that goes to the next terminal waiting for the user: ⌘J on macOS (Cmd keys never reach
 * the program), Ctrl+Shift+J elsewhere (Ctrl+J is a newline for the program, e.g. in Claude Code).
 */
fun isNextWaitingInTerminal(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_J && if (isMac) e.isMetaDown else e.isControlDown && e.isShiftDown

val NEXT_WAITING_IN_TERMINAL: String = if (isMac) "⌘J" else "Ctrl+Shift+J"

