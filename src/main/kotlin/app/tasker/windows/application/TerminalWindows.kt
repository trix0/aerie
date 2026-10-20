package app.tasker.windows.application

import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** A workspace's terminal shown in its own OS window; [project] is the one whose canvas holds the workspace. */
data class TerminalWindow(val terminal: TerminalId, val project: ProjectId)

/** The terminals popped out of the canvas into their own windows, in the order they were opened. */
class TerminalWindows {
    private val state = MutableStateFlow(emptyList<TerminalWindow>())
    val open: StateFlow<List<TerminalWindow>> = state

    fun isOpen(id: TerminalId): Boolean = state.value.any { it.terminal == id }

    private val bounds = ConcurrentHashMap<TerminalId, WindowBounds>()

    /** Where [id]'s window was last seen; null until it was shown. */
    fun boundsOf(id: TerminalId): WindowBounds? = bounds[id]

    fun setBounds(id: TerminalId, windowBounds: WindowBounds) {
        bounds[id] = windowBounds
    }

    internal fun add(window: TerminalWindow) = state.update { list -> if (list.any { it.terminal == window.terminal }) list else list + window }

    internal fun remove(id: TerminalId): Boolean {
        val before = state.value
        state.update { list -> list.filterNot { it.terminal == id } }
        bounds -= id
        return before != state.value
    }
}
