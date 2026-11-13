package app.aerie.ui.windows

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
import app.aerie.app.AerieServices
import app.aerie.master.domain.MasterTerminal
import app.aerie.sessions.domain.TerminalSize
import app.aerie.ui.canvas.Chip
import app.aerie.ui.canvas.PillButton
import app.aerie.ui.canvas.StatusDot
import app.aerie.ui.canvas.rememberView
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.appIcon
import app.aerie.ui.settings.WithAppearance
import app.aerie.ui.settings.LocalTerminalFont
import app.aerie.ui.terminal.CaptureTerminalKeys
import app.aerie.ui.terminal.InteractiveTerminal
import app.aerie.ui.terminal.LocalTerminalTint
import app.aerie.ui.terminal.terminalBackground
import app.aerie.ui.terminal.TerminalSelection
import app.aerie.ui.terminal.isCopy
import app.aerie.ui.terminal.isModifierKey
import app.aerie.ui.terminal.pageScroll
import app.aerie.ui.terminal.rememberCellSize
import app.aerie.windows.application.TerminalWindow

/**
 * A workspace's terminal (or a master terminal) in its own OS window, e.g. on another monitor. While the window has the
 * keyboard every key goes to the terminal (copy aside). Its PTY takes the window's size; closing the window, or the
 * workspace going away, puts it back on the canvas at its preview size (the master back in its panel).
 */
@Composable
fun PopOutWindow(services: AerieServices, windows: AerieWindows, popped: TerminalWindow, onWindowFocus: (Boolean) -> Unit) {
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
    val terminalTint = canvas?.findWorkspace(id)?.second?.terminalTint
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

    val actionsRunning by services.runTerminalAction.running.collectAsState()
    val progress by services.reportProgress.progress.collectAsState()
    val state = rememberPlacedWindowState(services.terminalWindows.boundsOf(id), DpSize(1100.dp, 720.dp))
    Window(
        onCloseRequest = popIn,
        state = state,
        icon = appIcon,
        title = "${shown.first} — Aerie",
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
        CompositionLocalProvider(
            LocalAwtWindow provides window,
            LocalTerminalTint provides terminalTint,
            app.aerie.ui.canvas.LocalWorkspaceProgress provides progress,
            app.aerie.ui.terminal.LocalLinkRules provides projects.find(popped.project)?.linkRules.orEmpty(),
            app.aerie.ui.terminal.LocalTerminalActions provides app.aerie.ui.terminal.TerminalActions(
                projects.find(popped.project)?.terminalActions.orEmpty(), actionsRunning, services.actionFiles::file,
            ) { tid, action -> Thread { services.runTerminalAction(tid, action.name) }.apply { isDaemon = true }.start() },
        ) { WithTitleBar(window, "${shown.first} — Aerie") { WithAppearance(services) {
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
                Modifier.fillMaxSize().background(AerieColors.canvas).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusDot(status?.status, 12.dp)
                    BasicText(
                        shown.first,
                        Modifier.weight(1f, fill = false),
                        style = TextStyle(color = AerieColors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    status?.let { Chip(it.status.label, AerieColors.of(it.status)) }
                    shown.second?.let {
                        BasicText("⎇ $it", style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    app.aerie.ui.canvas.ProgressLabel(id, maxWidth = 320.dp, fontSize = 12)
                    if (MasterTerminal.projectOf(id) == null) app.aerie.ui.terminal.TerminalActionBar(id, compact = false)
                    PillButton(if (MasterTerminal.projectOf(id) != null) "Back to the panel" else "Back to canvas", popIn)
                }
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(terminalBackground).padding(10.dp),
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
        } } }
    }
}
