package app.aerie.summaries.application

import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusChanged
import app.aerie.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * When an agent pauses (finishes its turn and waits, or asks the user), its summary is brought up to date if it is
 * shown or kept: the natural moments, so an agent at work does not cost a summary every few seconds.
 */
class SummariesReactToStatus(private val events: EventBus, private val summaries: WorkspaceSummaries) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            if (event is StatusChanged && event.from == SessionStatus.Working &&
                (event.to == SessionStatus.NeedsInput || event.to == SessionStatus.Idle)
            ) {
                summaries.onPause(event.terminalId)
            }
        }
    }
}
