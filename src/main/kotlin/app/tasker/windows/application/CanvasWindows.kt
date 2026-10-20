package app.tasker.windows.application

import app.tasker.projects.application.ProjectStore
import app.tasker.projects.application.SwitchProject
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** A Tasker window with its own sidebar, canvas and master panel, showing [project]. */
data class CanvasWindow(val id: Int, val project: ProjectId)

/**
 * The canvas windows, e.g. one project per monitor. Tasker starts with one, showing the active project.
 *
 * The active project is the one in the window the user last worked in: focusing a window makes its project the active
 * one, and when the active project changes (switching projects in the menu, `open_project`, adding a project) that
 * window shows it. A window whose project is removed shows the active project.
 */
class CanvasWindows(private val projects: ProjectStore, private val switchProject: SwitchProject) {
    private val lock = Any()
    private val state = MutableStateFlow(listOf(CanvasWindow(1, projects.projects.value.activeId)))
    val open: StateFlow<List<CanvasWindow>> = state
    private var nextId = 2

    /** The window the user last worked in. */
    @Volatile var focused: Int = 1
        private set

    fun find(id: Int): CanvasWindow? = state.value.find { it.id == id }

    private val bounds = ConcurrentHashMap<Int, WindowBounds>()

    /** Where window [id] was last seen; null until it was shown. */
    fun boundsOf(id: Int): WindowBounds? = bounds[id]

    fun setBounds(id: Int, windowBounds: WindowBounds) {
        bounds[id] = windowBounds
    }

    /**
     * Replaces the windows with [saved] ones (project and bounds), e.g. at launch. The user works in the one showing the
     * active project, else in the first, whose project becomes active.
     */
    internal fun restore(saved: List<Pair<ProjectId, WindowBounds?>>) {
        if (saved.isEmpty()) return
        val first = synchronized(lock) {
            bounds.clear()
            val windows = saved.mapIndexed { i, (project, b) -> CanvasWindow(i + 1, project).also { w -> b?.let { bounds[w.id] = it } } }
            nextId = windows.size + 1
            val active = projects.projects.value.activeId
            focused = (windows.firstOrNull { it.project == active } ?: windows.first()).id
            state.value = windows
            find(focused)!!
        }
        switchProject(first.project)
    }

    internal fun add(project: ProjectId): CanvasWindow = synchronized(lock) {
        CanvasWindow(nextId++, project).also { state.value += it }
    }

    /** Removes window [id]; false when it is the last one (Tasker quits instead) or unknown. */
    internal fun remove(id: Int): Boolean = synchronized(lock) {
        if (state.value.size <= 1 || find(id) == null) return false
        state.value = state.value.filterNot { it.id == id }
        bounds -= id
        if (focused == id) focused = state.value.first().id
        true
    }

    /** The user works in window [id] now: its project becomes the active one. */
    fun focus(id: Int) {
        val window = synchronized(lock) {
            val window = find(id) ?: return
            focused = id
            window
        }
        switchProject(window.project)
    }

    /** Keeps the windows in step with the projects (see the class comment). */
    fun attach(scope: CoroutineScope) = scope.launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        projects.projects.collect(::follow)
    }

    private fun follow(list: ProjectList) = synchronized(lock) {
        state.value = state.value.map { w ->
            when {
                w.id == focused -> w.copy(project = list.activeId)
                list.find(w.project) == null -> w.copy(project = list.activeId)
                else -> w
            }
        }
    }
}
