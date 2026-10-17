package app.tasker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import app.tasker.app.TaskerServices
import app.tasker.canvas.application.AddWorkspace
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId
import app.tasker.ui.canvas.CanvasScreen
import app.tasker.ui.canvas.NewWorkspaceDialog
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.isMac
import app.tasker.ui.terminal.FocusedTerminal
import kotlinx.coroutines.delay

/** Root of the UI: the canvas, plus the maximised terminal and the new-terminal dialog on top. */
@Composable
fun TaskerApp(services: TaskerServices) {
    val projects by services.projects.projects.collectAsState()
    val canvasStore = remember(projects.activeId) { services.projects.canvasOf(projects.activeId) ?: services.projects.active }
    val canvas by key(projects.activeId) { canvasStore.canvas.collectAsState() }
    val statuses by services.monitor.statuses.collectAsState()
    val handles by services.sessions.handles.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    var focused by remember { mutableStateOf<TerminalId?>(null) }
    var addingTo by remember { mutableStateOf<BoardId?>(null) }

    val open: (TerminalId) -> Unit = { focused = it }
    val close: () -> Unit = {
        focused = null
        services.focusSession.unfocus()
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = TaskerColors.accent)) {
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                val primary = if (isMac) e.isMetaPressed else e.isCtrlPressed
                if (focused == null && e.type == KeyEventType.KeyDown && primary && e.key == Key.J) {
                    canvas.allWorkspaces.firstOrNull { statuses[it.id]?.status == SessionStatus.NeedsInput }?.let { open(it.id) }
                    true
                } else {
                    false
                }
            },
        ) {
            // Keyed by project so the screen (viewport, menus, drags) starts fresh on a switch.
            key(projects.activeId) {
                CanvasScreen(
                    services = services,
                    canvas = canvas,
                    statuses = statuses,
                    handles = handles,
                    now = now,
                    onOpenTerminal = open,
                    onAddWorkspace = { addingTo = it },
                )
            }

            addingTo?.let { canvas.board(it) }?.let { board ->
                NewWorkspaceDialog(
                    board = board,
                    onCreate = { title, command, cwd ->
                        services.addWorkspace(AddWorkspace.Input(board.id, title, command, cwd))
                        addingTo = null
                    },
                    onCancel = { addingTo = null },
                )
            }

            focused?.let { canvas.findWorkspace(it) }?.let { (_, workspace) ->
                FocusedTerminal(
                    workspace = workspace,
                    handle = handles[workspace.id],
                    status = statuses[workspace.id],
                    onSend = { services.sendInput(workspace.id, it) },
                    onResize = { services.focusSession.focus(workspace.id, it) },
                    onClose = close,
                )
            }
        }
    }
}
