package app.aerie.monitoring.application

import app.aerie.canvas.domain.CanvasEvent
import app.aerie.monitoring.domain.Progress
import app.aerie.projects.domain.ProjectEvent
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Use case: a workspace's agent says how far it is (e.g. step 3 of 7 of a plan or workflow), shown on its card. It is
 * kept while Aerie runs; total 0 clears it, and so does closing the workspace.
 */
class ReportProgress(private val events: EventBus? = null) {
    sealed interface Result {
        data class Reported(val progress: Progress) : Result
        data object Cleared : Result
        data class Refused(val reason: String) : Result
    }

    private val state = MutableStateFlow<Map<TerminalId, Progress>>(emptyMap())
    val progress: StateFlow<Map<TerminalId, Progress>> = state.asStateFlow()

    operator fun invoke(id: TerminalId, done: Int, total: Int, step: String = ""): Result {
        if (total == 0) {
            clear(id)
            return Result.Cleared
        }
        val (progress, problem) = Progress.of(done, total, step)
        if (progress == null) return Result.Refused(problem!!)
        state.update { it + (id to progress) }
        return Result.Reported(progress)
    }

    fun clear(id: TerminalId) = state.update { it - id }

    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events?.stream?.collect { event ->
            when (event) {
                is CanvasEvent.WorkspaceRemoved -> clear(event.terminalId)
                is CanvasEvent.BoardRemoved -> event.removedTerminals.forEach(::clear)
                is ProjectEvent.ProjectRemoved -> event.removedTerminals.forEach(::clear)
                else -> Unit
            }
        }
    }
}
