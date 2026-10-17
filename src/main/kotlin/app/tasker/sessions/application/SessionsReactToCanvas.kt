package app.tasker.sessions.application

import app.tasker.canvas.domain.CanvasEvent
import app.tasker.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Policy: keep sessions in step with the canvas. A new workspace starts a process; a removed workspace or
 * board stops it. Moving a workspace between boards deliberately does nothing here.
 */
class SessionsReactToCanvas(
    private val events: EventBus,
    private val start: StartSession,
    private val stop: StopSession,
) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            when (event) {
                is CanvasEvent.WorkspaceAdded -> event.workspace.config.let { start(event.workspace.id, it.command, it.workingDirectory, it.environment) }
                is CanvasEvent.WorkspaceRemoved -> stop(event.terminalId)
                is CanvasEvent.BoardRemoved -> event.removedTerminals.forEach { stop(it) }
                else -> Unit
            }
        }
    }
}
