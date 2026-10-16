package app.tasker.board.application

import app.tasker.board.domain.Board
import app.tasker.board.domain.BoardChange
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
 * Holds the one Board aggregate, applies changes atomically, publishes their events and auto-saves
 * (debounced). Use cases are the only callers.
 */
class BoardStore(
    private val repository: BoardRepository,
    private val events: EventBus,
    private val scope: CoroutineScope,
    private val saveDebounceMillis: Long = 500,
) {
    private val lock = Any()
    private val state = MutableStateFlow(repository.load() ?: Board())
    val board: StateFlow<Board> = state.asStateFlow()
    private var pendingSave: Job? = null

    fun change(block: (Board) -> BoardChange): BoardChange {
        val result = synchronized(lock) { block(state.value).also { state.value = it.board } }
        result.events.forEach(events::publish)
        scheduleSave()
        return result
    }

    /** For changes that produce no domain events (viewport, z-order). */
    fun update(block: (Board) -> Board) {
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
