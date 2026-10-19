package app.tasker.master.application

import app.tasker.master.domain.MasterTerminal
import app.tasker.projects.domain.ProjectEvent
import app.tasker.sessions.application.StopSession
import app.tasker.shared.events.EventBus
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
