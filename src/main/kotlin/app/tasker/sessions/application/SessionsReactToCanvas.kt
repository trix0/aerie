package app.tasker.sessions.application

import app.tasker.canvas.domain.CanvasEvent
import app.tasker.canvas.domain.Workspace
import app.tasker.projects.domain.ProjectEvent
import app.tasker.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Policy: keep sessions in step with the canvas. A workspace starts a process once its code is ready; removing
 * the workspace, its board or its project stops it. Moving a workspace between boards deliberately does nothing here.
 */
class SessionsReactToCanvas(
    private val events: EventBus,
    private val start: StartSession,
    private val stop: StopSession,
) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            when (event) {
                is CanvasEvent.WorkspaceAdded -> if (event.workspace.canRun) startTerminal(event.workspace, firstStart = true)
                is CanvasEvent.WorkspaceReady -> startTerminal(event.workspace, event.firstStart)
                is CanvasEvent.WorkspaceRemoved -> stop(event.terminalId)
                is CanvasEvent.BoardRemoved -> event.removedTerminals.forEach { stop(it) }
                is ProjectEvent.ProjectRemoved -> event.removedTerminals.forEach { stop(it) }
                else -> Unit
            }
        }
    }

    private fun startTerminal(workspace: Workspace, firstStart: Boolean) =
        workspace.config.let { start(workspace.id, it.commandFor(firstStart), it.workingDirectory, it.environment, !it.resumesConversation) }
}
