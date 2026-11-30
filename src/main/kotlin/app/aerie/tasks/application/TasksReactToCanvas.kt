package app.aerie.tasks.application

import app.aerie.canvas.domain.CanvasEvent
import app.aerie.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** When a task board is deleted, its tasks and briefs are put aside (never deleted). */
class TasksReactToCanvas(private val events: EventBus, private val stores: TaskStores, private val scope: CoroutineScope) {
    fun start() {
        scope.launch {
            events.stream.collect { event ->
                if (event is CanvasEvent.BoardRemoved) stores.archive(event.boardId)
            }
        }
    }
}
