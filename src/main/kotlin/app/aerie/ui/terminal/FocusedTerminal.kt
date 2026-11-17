package app.aerie.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
    /** The other terminals (here and in other projects) that wait for the user, by name. */
    waitingOthers: List<String> = emptyList(),
    /** Opens the next terminal that waits for the user. */
    onNextWaiting: () -> Unit = {},
    /** Whether the summary (conversation and outline) shows instead of the terminal. */
    summaryOpen: Boolean = false,
    onToggleSummary: () -> Unit = {},
    /** The summary view, drawn in the terminal's place while [summaryOpen]. */
    summary: @Composable (Modifier) -> Unit = {},
) {
    val view by rememberView(handle)
    val selection = remember(workspace.id) { TerminalSelection() }
    // While the summary shows, keys go to it (its search), not to the program.
    if (!summaryOpen) CaptureTerminalKeys(workspace.id, onSend, onPaste) { e ->
        when {
            isSummaryKey(e) -> { onToggleSummary(); true }
            isCopy(e, selection.range != null) -> { selection.copy(handle); true }
            pageScroll(e, view) != null -> { onScroll(pageScroll(e, view)!!); true }
            isPrimary(e, KeyEvent.VK_ENTER) -> { onClose(); true }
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
            BasicText("${primaryModifierLabel}Enter to go back", style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp), maxLines = 1)
            PillButton(if (summaryOpen) "Terminal" else "Summary", onToggleSummary)
            PillButton("Open in new window", onPopOut)
            PillButton("Back to board", onClose)
        }
        // The project's terminal buttons: their own box under the title, room for many.
        app.aerie.ui.terminal.TerminalActionBar(workspace.id)
        if (summaryOpen) {
            Box(
                Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                    val primary = if (app.aerie.ui.common.isMac) e.isMetaPressed else e.isCtrlPressed
                    when {
                        e.type != KeyEventType.KeyDown -> false
                        primary && e.isShiftPressed && e.key == Key.Y -> { onToggleSummary(); true }
                        primary && e.key == Key.Enter -> { onClose(); true }
                        else -> false
                    }
                },
            ) { summary(Modifier.fillMaxSize()) }
        } else CompositionLocalProvider(LocalTerminalTint provides workspace.terminalTint) {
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
        // Other terminals need an answer: the canvas banner is hidden behind this view, so say it under the terminal.
        if (waitingOthers.isNotEmpty()) WaitingStrip(waitingOthers, onNextWaiting)
    }
}

/** Under the open terminal: which other terminals wait for the user, and a button to go to the next one. */
@Composable
private fun WaitingStrip(names: List<String>, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AerieColors.needsInput.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(app.aerie.monitoring.domain.SessionStatus.NeedsInput, 9.dp)
        val shown = names.take(3).joinToString("  ·  ") + if (names.size > 3) "  ·  +${names.size - 3} more" else ""
        BasicText(
            "Needs input:  $shown",
            Modifier.weight(1f),
            style = TextStyle(color = AerieColors.needsInput, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        PillButton("Open next", onNext, AerieColors.needsInput)
    }
}


/** Ctrl+Shift+Y (⌘⇧Y on macOS): the summary of the open terminal, or back to the terminal. */
private fun isSummaryKey(e: KeyEvent): Boolean = isPrimary(e, KeyEvent.VK_Y) && e.isShiftDown
