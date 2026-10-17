package app.tasker.canvas.application

import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.CanvasChange
import app.tasker.shared.events.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds the one Canvas aggregate, applies changes atomically, publishes their events and auto-saves
 * (debounced). Use cases are the only callers.
 */
class CanvasStore(
    private val repository: CanvasRepository,
    private val events: EventBus,
    private val scope: CoroutineScope,
    private val saveDebounceMillis: Long = 500,
) {
    private val lock = Any()
    private val state = MutableStateFlow(repository.load() ?: Canvas())
    val canvas: StateFlow<Canvas> = state.asStateFlow()
    private var pendingSave: Job? = null

    fun change(block: (Canvas) -> CanvasChange): CanvasChange {
        val result = synchronized(lock) { block(state.value).also { state.value = it.canvas } }
        result.events.forEach(events::publish)
        scheduleSave()
        return result
    }

    /** For changes that produce no domain events (viewport, z-order). */
    fun update(block: (Canvas) -> Canvas) {
        synchronized(lock) { state.value = block(state.value) }
        scheduleSave()
    }

    /** Writes immediately; call on shutdown. */
    fun flush() {
        synchronized(lock) { pendingSave?.cancel() }
        repository.save(state.value)
    }

    private fun scheduleSave() = synchronized(lock) {
        pendingSave?.cancel()
        pendingSave = scope.launch(Dispatchers.IO) {
            delay(saveDebounceMillis)
            repository.save(state.value)
        }
    }
}
