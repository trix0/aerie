package app.tasker.sessions.application

import app.tasker.board.domain.BoardEvent
import app.tasker.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Policy: keep sessions in step with the board. A new card starts a process; a removed card or
 * area stops it. Moving a card between areas deliberately does nothing here.
 */
class SessionsReactToBoard(
    private val events: EventBus,
    private val start: StartSession,
    private val stop: StopSession,
) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            when (event) {
                is BoardEvent.TerminalAdded -> event.card.config.let { start(event.card.id, it.command, it.workingDirectory, it.environment) }
                is BoardEvent.TerminalRemoved -> stop(event.terminalId)
                is BoardEvent.AreaRemoved -> event.removedTerminals.forEach { stop(it) }
                else -> Unit
            }
        }
    }
}
