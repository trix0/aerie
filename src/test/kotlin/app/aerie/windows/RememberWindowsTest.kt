package app.aerie.windows

import app.aerie.canvas.application.AddWorkspace
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.application.CreateBoard
import app.aerie.canvas.domain.Canvas
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.application.SwitchProject
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.windows.application.CanvasWindows
import app.aerie.windows.application.OpenCanvasWindow
import app.aerie.windows.application.OpenTerminalWindow
import app.aerie.windows.application.RememberWindows
import app.aerie.windows.application.TerminalWindows
import app.aerie.windows.application.WindowBounds
import app.aerie.windows.application.WindowLayout
import app.aerie.windows.application.WindowLayoutRepository
import app.aerie.windows.infrastructure.JsonWindowLayoutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RememberWindowsTest {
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

    private class MemoryLayouts : WindowLayoutRepository {
        var layout: WindowLayout? = null
        override fun load() = layout
        override fun save(layout: WindowLayout) { this.layout = layout }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val repository = MemoryRepository()
    private val layouts = MemoryLayouts()

    @AfterTest fun cleanUp() = scope.cancel()

    /** A fresh Aerie on the same saved data, as after a restart. */
    private inner class App {
        val store = ProjectStore(repository, EventBus(), scope)
        val canvases = CanvasWindows(store, SwitchProject(store)).also { it.attach(scope) }
        val terminals = TerminalWindows()
        val remember = RememberWindows(store, canvases, terminals, layouts)
    }

    @Test fun `windows open again where they were, with their projects and popped-out terminals`() {
        val before = App()
        val first = before.store.projects.value.activeId
        val terminal = AddWorkspace(before.store)(AddWorkspace.Input(CreateBoard(before.store)(WorldPoint(0f, 0f)), "fix", "", "~"))!!
        val second = OpenCanvasWindow(before.store, before.canvases)(first)!!
        before.canvases.setBounds(1, WindowBounds(0, 0, 1440, 900))
        before.canvases.setBounds(second.id, WindowBounds(1920, 0, 1200, 800, maximized = true))
        OpenTerminalWindow(before.store, before.terminals)(terminal)
        before.terminals.setBounds(terminal, WindowBounds(100, 100, 1100, 720))
        before.remember.save()
        before.store.flush()

        val after = App()
        after.remember.restore()
        assertEquals(listOf(1, 2), after.canvases.open.value.map { it.id })
        assertEquals(WindowBounds(1920, 0, 1200, 800, maximized = true), after.canvases.boundsOf(2))
        assertEquals(listOf(terminal), after.terminals.open.value.map { it.terminal })
        assertEquals(WindowBounds(100, 100, 1100, 720), after.terminals.boundsOf(terminal))
    }

    @Test fun `gone projects and workspaces are skipped`() {
        layouts.layout = WindowLayout(
            listOf(WindowLayout.SavedCanvasWindow(ProjectId("p_gone"), null)),
            listOf(WindowLayout.SavedTerminalWindow(TerminalId("t_gone"), null)),
        )
        val app = App()
        app.remember.restore()
        assertEquals(1, app.canvases.open.value.size)
        assertEquals(app.store.projects.value.activeId, app.canvases.open.value.single().project)
        assertEquals(emptyList(), app.terminals.open.value)
    }

    @Test fun `the layout file keeps bounds and copes with windows that were never shown`() {
        val dir = Files.createTempDirectory("aerie-windows").toFile()
        val file = JsonWindowLayoutRepository(dir)
        val layout = WindowLayout(
            listOf(WindowLayout.SavedCanvasWindow(ProjectId("p_1"), WindowBounds(-1200, 40, 1100, 700, maximized = true))),
            listOf(WindowLayout.SavedTerminalWindow(TerminalId("t_1"), null)),
        )
        file.save(layout)
        assertEquals(layout, file.load())
        dir.resolve("windows.json").writeText("{ not json")
        assertNull(file.load())
        dir.deleteRecursively()
    }
}
