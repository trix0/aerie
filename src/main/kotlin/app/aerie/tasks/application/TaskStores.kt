package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds the tasks of every task board (loaded when first asked for), applies changes atomically and saves each board
 * on its own (debounced). Use cases are the only writers.
 */
class TaskStores(
    private val repository: TaskListRepository,
    private val scope: CoroutineScope,
    private val saveDebounceMillis: Long = 300,
) {
    private val lock = Any()
    private val lists = HashMap<Pair<ProjectId, BoardId>, MutableStateFlow<TaskList>>()
    private val pending = HashMap<Pair<ProjectId, BoardId>, Job>()

    /** Boards changed since they were last saved. */
    private val dirty = HashSet<Pair<ProjectId, BoardId>>()

    /** Held while a board is written, so two saves (or a save and an archive) never overlap. */
    private val saveLock = Any()

    /** Boards whose saved tasks could not be read, with why: shown empty and never changed (or saved over). */
    private val unreadable = HashMap<Pair<ProjectId, BoardId>, String>()

    /** Why a board's tasks could not be read, or null when they could. */
    fun problemOf(project: ProjectId, board: BoardId): String? = synchronized(lock) {
        state(project, board)
        unreadable[project to board]
    }

    /** The board's tasks as they change (an empty list for a board without any yet). */
    fun flow(project: ProjectId, board: BoardId): StateFlow<TaskList> = state(project, board).asStateFlow()

    fun get(project: ProjectId, board: BoardId): TaskList = state(project, board).value

    /** Applies [block] (which may throw a `TaskException`: then nothing changes) and saves soon after. */
    fun <R> change(project: ProjectId, board: BoardId, block: (TaskList) -> Pair<TaskList, R>): R {
        val key = project to board
        val result = synchronized(lock) {
            val s = state(project, board)
            unreadable[key]?.let { throw TaskException(it) }
            val (next, result) = block(s.value)
            if (next != s.value) {
                s.value = next
                scheduleSave(key)
            }
            result
        }
        return result
    }

    fun update(project: ProjectId, board: BoardId, block: (TaskList) -> TaskList) {
        change(project, board) { block(it) to Unit }
    }

    /** The board was deleted: save what is pending, forget its tasks here and put its files aside. */
    fun archive(board: BoardId) {
        synchronized(saveLock) {
            val keys = synchronized(lock) { lists.keys.filter { it.second == board } }
            keys.forEach(::saveNow)
            synchronized(lock) {
                keys.forEach { key ->
                    pending.remove(key)?.cancel()
                    lists.remove(key)
                    unreadable.remove(key)
                }
            }
            repository.archive(board)
        }
    }

    /** Writes everything not saved yet (waiting for a save under way); call on shutdown and before a push. */
    fun flush() {
        val keys = synchronized(lock) {
            pending.values.forEach { it.cancel() }
            pending.clear()
            dirty.toList()
        }
        // Taking the save lock also waits for a save that took its board off [dirty] and is still writing.
        synchronized(saveLock) { keys.forEach(::saveNow) }
    }

    /** Saves a board's tasks if they changed since they were last saved. One save at a time. */
    private fun saveNow(key: Pair<ProjectId, BoardId>) = synchronized(saveLock) {
        val list = synchronized(lock) { if (dirty.remove(key)) lists[key]?.value else null } ?: return@synchronized
        try {
            repository.save(key.first, key.second, list)
        } catch (e: Exception) {
            synchronized(lock) { dirty += key }
            System.err.println("Aerie: could not save the tasks of board ${key.second.value}: ${e.message}")
        }
    }

    private fun state(project: ProjectId, board: BoardId): MutableStateFlow<TaskList> = synchronized(lock) {
        lists.getOrPut(project to board) {
            val loaded = try {
                repository.load(project, board)
            } catch (e: TaskException) {
                unreadable[project to board] = e.message ?: "The tasks of this board could not be read."
                null
            }
            MutableStateFlow(loaded ?: TaskList())
        }
    }

    private fun scheduleSave(key: Pair<ProjectId, BoardId>) {
        pending.remove(key)?.cancel()
        dirty += key
        pending[key] = scope.launch(Dispatchers.IO) {
            delay(saveDebounceMillis)
            saveNow(key)
        }
    }
}
