package app.tasker.shared.events

import app.tasker.shared.kernel.DomainEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** In-process bus that carries domain events between features. Features never call each other's internals. */
class EventBus {
    private val events = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 1024)
    val stream: SharedFlow<DomainEvent> = events.asSharedFlow()

    fun publish(event: DomainEvent) {
        events.tryEmit(event)
    }
}
