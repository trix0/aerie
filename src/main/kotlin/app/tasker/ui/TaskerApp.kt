package app.tasker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.tasker.board.application.AddTerminalToArea
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.ui.board.BoardScreen
import app.tasker.ui.board.NewTerminalDialog
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.isMac
import app.tasker.ui.terminal.FocusedTerminal
import kotlinx.coroutines.delay

/** Root of the UI: the board, plus the maximised terminal and the new-terminal dialog on top. */
@Composable
fun TaskerApp(services: TaskerServices) {
    val board by services.boardStore.board.collectAsState()
    val statuses by services.monitor.statuses.collectAsState()
    val handles by services.sessions.handles.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    var focused by remember { mutableStateOf<TerminalId?>(null) }
    var addingTo by remember { mutableStateOf<AreaId?>(null) }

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
                    board.allCards.firstOrNull { statuses[it.id]?.status == SessionStatus.NeedsInput }?.let { open(it.id) }
                    true
                } else {
                    false
                }
            },
        ) {
            BoardScreen(
                services = services,
                board = board,
                statuses = statuses,
                handles = handles,
                now = now,
                onOpenTerminal = open,
                onAddTerminal = { addingTo = it },
            )

            addingTo?.let { board.area(it) }?.let { area ->
                NewTerminalDialog(
                    area = area,
                    onCreate = { title, command, cwd ->
                        services.addTerminal(AddTerminalToArea.Input(area.id, title, command, cwd))
                        addingTo = null
                    },
                    onCancel = { addingTo = null },
                )
            }

            focused?.let { board.findCard(it) }?.let { (_, card) ->
                FocusedTerminal(
                    card = card,
                    handle = handles[card.id],
                    status = statuses[card.id],
                    onSend = { services.sendInput(card.id, it) },
                    onResize = { services.focusSession.focus(card.id, it) },
                    onClose = close,
                )
            }
        }
    }
}
