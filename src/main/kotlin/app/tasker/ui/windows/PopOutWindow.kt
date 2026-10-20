package app.tasker.ui.windows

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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.unit.DpSize
import app.tasker.app.TaskerServices
import app.tasker.master.domain.MasterTerminal
import app.tasker.sessions.domain.TerminalSize
import app.tasker.ui.canvas.Chip
import app.tasker.ui.canvas.PillButton
import app.tasker.ui.canvas.StatusDot
import app.tasker.ui.canvas.rememberView
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.appIcon
import app.tasker.ui.settings.WithAppearance
import app.tasker.ui.settings.LocalTerminalFont
import app.tasker.ui.terminal.CaptureTerminalKeys
import app.tasker.ui.terminal.InteractiveTerminal
import app.tasker.ui.terminal.TerminalSelection
import app.tasker.ui.terminal.isCopy
import app.tasker.ui.terminal.isModifierKey
import app.tasker.ui.terminal.pageScroll
import app.tasker.ui.terminal.rememberCellSize
import app.tasker.windows.application.TerminalWindow

/**
 * A workspace's terminal (or a master terminal) in its own OS window, e.g. on another monitor. While the window has the
 * keyboard every key goes to the terminal (copy aside). Its PTY takes the window's size; closing the window, or the
 * workspace going away, puts it back on the canvas at its preview size (the master back in its panel).
 */
@Composable
fun PopOutWindow(services: TaskerServices, windows: TaskerWindows, popped: TerminalWindow, onWindowFocus: (Boolean) -> Unit) {
    val id = popped.terminal
    val store = remember(popped.project) { services.projects.canvasOf(popped.project) }
    val canvas = store?.canvas?.collectAsState()?.value
    val projects by services.projects.projects.collectAsState()
    // The title and branch shown: a workspace's, or the master terminal's of its project.
    val shown: Pair<String, String?>? = if (MasterTerminal.projectOf(id) != null) {
        projects.find(popped.project)?.let { "Master · ${it.name}" to null }
    } else {
        canvas?.findWorkspace(id)?.second?.takeIf { it.canRun }?.let { it.title to it.code?.branch }
    }
    val popIn = { windows.popIn(id) }
    if (shown == null) {
        // Closed (or its worktree went missing, or its project was removed) while popped out.
        LaunchedEffect(Unit) { popIn() }
        return
    }
    val statuses by services.monitor.statuses.collectAsState()
    val handles by services.sessions.handles.collectAsState()
    val handle = handles[id]
    val status = statuses[id]
    val currentFocus by rememberUpdatedState(onWindowFocus)

    val state = rememberPlacedWindowState(services.terminalWindows.boundsOf(id), DpSize(1100.dp, 720.dp))
    Window(
        onCloseRequest = popIn,
        state = state,
        icon = appIcon,
        title = "${shown.first} — Tasker",
    ) {
        TrackBounds(state) { services.terminalWindows.setBounds(id, it) }
        DisposableEffect(window) {
            windows.register(id, window)
            val listener = object : java.awt.event.WindowAdapter() {
                override fun windowGainedFocus(e: java.awt.event.WindowEvent) = currentFocus(true)
                override fun windowLostFocus(e: java.awt.event.WindowEvent) = currentFocus(false)
            }
            window.addWindowFocusListener(listener)
            onDispose {
                window.removeWindowFocusListener(listener)
                windows.unregister(id)
                services.focusSession.popIn(id)
            }
        }
        CompositionLocalProvider(LocalAwtWindow provides window) { WithAppearance(services) {
            val view by rememberView(handle)
            val selection = remember(id) { TerminalSelection() }
            CaptureTerminalKeys(id, { services.sendInput(id, it) }, { services.sendInput.paste(id, it) }) { e ->
                when {
                    isCopy(e, selection.range != null) -> { selection.copy(handle); true }
                    pageScroll(e, view) != null -> { services.scrollSession.by(id, pageScroll(e, view)!!); true }
                    else -> { if (!isModifierKey(e)) selection.clear(); false }
                }
            }
            Column(
                Modifier.fillMaxSize().background(TaskerColors.canvas).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusDot(status?.status, 12.dp)
                    BasicText(
                        shown.first,
                        Modifier.weight(1f, fill = false),
                        style = TextStyle(color = TaskerColors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    status?.let { Chip(it.status.label, TaskerColors.of(it.status)) }
                    shown.second?.let {
                        BasicText("⎇ $it", style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    PillButton(if (MasterTerminal.projectOf(id) != null) "Back to the panel" else "Back to canvas", popIn)
                }
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(TaskerColors.terminalBackground).padding(10.dp),
                ) {
                    val fontSize = LocalTerminalFont.current.size
                    val cell = rememberCellSize(fontSize)
                    val columns = (constraints.maxWidth / cell.width).toInt().coerceAtLeast(20)
                    val rows = (constraints.maxHeight / cell.height).toInt().coerceAtLeast(5)
                    LaunchedEffect(handle, columns, rows) { services.focusSession.popOut(id, TerminalSize(columns, rows)) }
                    InteractiveTerminal(
                        view, handle, selection, fontSize, showCursor = true,
                        onScroll = { services.scrollSession.by(id, it) },
                        onLive = { services.scrollSession.toLive(id) },
                        onPaste = { services.sendInput.paste(id, it) },
                        modifier = Modifier.fillMaxSize(),
                        onMouse = { services.sendMouse(id, it) },
                    )
                }
            }
        } }
    }
}
