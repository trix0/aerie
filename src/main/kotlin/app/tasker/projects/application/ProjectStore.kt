package app.tasker.projects.application

import app.tasker.canvas.application.CanvasStore
import app.tasker.canvas.application.Canvases
import app.tasker.canvas.domain.Workspace
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectEvent
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the project list and one [CanvasStore] per project. Every project stays loaded, so the terminals of
 * projects not on screen keep running. Saves the list right away (it changes rarely). Use cases are the only writers.
 */
class ProjectStore(
    private val repository: ProjectRepository,
    private val events: EventBus,
    private val scope: CoroutineScope,
) : Canvases {
    private val lock = Any()
    private val state = MutableStateFlow(repository.load() ?: ProjectList.initial().also(repository::save))
    val projects: StateFlow<ProjectList> = state.asStateFlow()
    private val stores = HashMap<ProjectId, CanvasStore>()

    init {
        state.value.projects.forEach { open(it.id) }
    }

    override val active: CanvasStore get() = synchronized(lock) { stores.getValue(state.value.activeId) }

    fun canvasOf(id: ProjectId): CanvasStore? = synchronized(lock) { stores[id] }

    override fun of(project: ProjectId?): CanvasStore? = if (project == null) active else canvasOf(project)

    override fun holding(id: TerminalId): CanvasStore? = all().firstOrNull { it.second.canvas.value.findWorkspace(id) != null }?.second

    /** Every project with its canvas store, in list order. */
    fun all(): List<Pair<Project, CanvasStore>> = synchronized(lock) { state.value.projects.map { it to stores.getValue(it.id) } }

    /** The project a workspace belongs to, and the workspace. */
    fun findWorkspace(id: TerminalId): Pair<Project, Workspace>? =
        all().firstNotNullOfOrNull { (project, store) -> store.canvas.value.findWorkspace(id)?.let { project to it.second } }

    /** Applies [block], opens canvases of added projects, flushes and drops those of removed ones, then saves. */
    fun change(event: ProjectEvent?, block: (ProjectList) -> ProjectList): ProjectList {
        val result = synchronized(lock) {
            val next = block(state.value)
            next.projects.filter { it.id !in stores }.forEach { open(it.id) }
            stores.keys.filter { id -> next.find(id) == null }.forEach { stores.remove(it)?.flush() }
            state.value = next
            repository.save(next)
            next
        }
        event?.let(events::publish)
        return result
    }

    /** Writes every canvas immediately; call on shutdown. */
    fun flush() = synchronized(lock) { stores.values.forEach { it.flush() } }

    private fun open(id: ProjectId) {
        stores[id] = CanvasStore(repository.canvasOf(id), events, scope)
    }
}
