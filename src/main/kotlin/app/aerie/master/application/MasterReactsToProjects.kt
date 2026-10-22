package app.aerie.master.application

import app.aerie.master.domain.MasterTerminal
import app.aerie.projects.domain.ProjectEvent
import app.aerie.sessions.application.StopSession
import app.aerie.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Policy: removing a project stops its master terminal. */
class MasterReactsToProjects(private val events: EventBus, private val stop: StopSession) {
    fun attach(scope: CoroutineScope) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        events.stream.collect { event ->
            if (event is ProjectEvent.ProjectRemoved) stop(MasterTerminal.idOf(event.projectId))
        }
    }
}
