package app.tasker.canvas.application

import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.CanvasChange
import app.tasker.canvas.domain.Collect
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusChanged
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Policy: automatic boards follow the workspaces' statuses. A workspace that starts needing input, finishes its work
 * (Working, then Idle) or stops moves to the board collecting that; once it leaves that state, a board that sends back
 * returns it to where it came from.
 */
class AutoBoards(private val events: EventBus, private val canvases: Canvases) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            if (event is StatusChanged) canvases.holding(event.terminalId)?.change { react(it, event.terminalId, event.from, event.to) }
        }
    }

    companion object {
        /** What the canvas does when workspace [id] goes from [from] to [to]. */
        fun react(canvas: Canvas, id: TerminalId, from: SessionStatus?, to: SessionStatus): CanvasChange {
            val (board, _) = canvas.findWorkspace(id) ?: return CanvasChange.none(canvas)
            reached(from, to)?.let { what ->
                val collected = canvas.collect(id, what)
                if (collected.canvas != canvas) return collected
            }
            val rule = board.rule ?: return CanvasChange.none(canvas)
            return if (holds(rule.collect, to)) CanvasChange.none(canvas) else canvas.sendBack(id)
        }

        /** What a change from [from] to [to] makes a workspace, for automatic boards. */
        fun reached(from: SessionStatus?, to: SessionStatus): Collect? = when {
            to == SessionStatus.NeedsInput -> Collect.NeedsInput
            to == SessionStatus.Idle && from == SessionStatus.Working -> Collect.Finished
            to == SessionStatus.Exited || to == SessionStatus.Error -> Collect.Stopped
            else -> null
        }

        /** Whether a workspace with [status] still belongs in a board collecting [what]. */
        fun holds(what: Collect, status: SessionStatus): Boolean = when (what) {
            Collect.NeedsInput -> status == SessionStatus.NeedsInput
            Collect.Finished -> status == SessionStatus.Idle
            Collect.Stopped -> status == SessionStatus.Exited || status == SessionStatus.Error
        }
    }
}
