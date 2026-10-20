package app.tasker.windows

import app.tasker.canvas.application.AddWorkspace
import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.application.CreateBoard
import app.tasker.canvas.domain.Canvas
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.windows.application.CloseTerminalWindow
import app.tasker.windows.application.OpenTerminalWindow
import app.tasker.windows.application.TerminalWindow
import app.tasker.windows.application.TerminalWindows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerminalWindowsTest {
    private class MemoryRepository : ProjectRepository {
        var saved: ProjectList? = null
        val canvases = HashMap<ProjectId, Canvas>()
        override fun load() = saved
        override fun save(projects: ProjectList) { saved = projects }
        override fun canvasOf(id: ProjectId) = object : CanvasRepository {
            override fun load() = canvases[id]
            override fun save(canvas: Canvas) { canvases[id] = canvas }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = ProjectStore(MemoryRepository(), EventBus(), scope)
    private val windows = TerminalWindows()
    private val open = OpenTerminalWindow(store, windows)
    private val close = CloseTerminalWindow(windows)
    private val terminal = AddWorkspace(store)(AddWorkspace.Input(CreateBoard(store)(WorldPoint(0f, 0f)), "fix login", "", "~"))!!

    @AfterTest fun cleanUp() = scope.cancel()

    @Test fun `a workspace opens in its own window once, with its project`() {
        assertEquals(OpenTerminalWindow.Result.Opened, open(terminal))
        assertEquals(OpenTerminalWindow.Result.AlreadyOpen, open(terminal))
        assertEquals(listOf(TerminalWindow(terminal, store.projects.value.activeId)), windows.open.value)
    }

    @Test fun `closing the window puts the terminal back`() {
        open(terminal)
        assertTrue(close(terminal))
        assertFalse(windows.isOpen(terminal))
        assertFalse(close(terminal))
    }

    @Test fun `an unknown workspace gets no window`() {
        assertEquals(OpenTerminalWindow.Result.NotFound, open(TerminalId("t_missing")))
        assertTrue(windows.open.value.isEmpty())
    }
}
