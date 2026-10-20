package app.tasker.windows

import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.domain.Canvas
import app.tasker.git.application.GitWorktrees
import app.tasker.git.domain.WorkAtRisk
import app.tasker.projects.application.AddProject
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.application.RemoveProject
import app.tasker.projects.application.SwitchProject
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.ProjectId
import app.tasker.windows.application.CanvasWindows
import app.tasker.windows.application.CloseCanvasWindow
import app.tasker.windows.application.OpenCanvasWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanvasWindowsTest {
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

    /** Every folder is the root of its own repository. */
    private class FakeGit : GitWorktrees {
        override fun repoRoot(path: String) = File(path).absolutePath
        override fun defaultBranch(repo: String) = "main"
        override fun localBranches(repo: String) = listOf("main")
        override fun addWorktree(repo: String, worktreePath: String, branch: String, base: String) = error("not used")
        override fun checkoutWorktree(repo: String, worktreePath: String, branch: String) = error("not used")
        override fun workAtRisk(repo: String, worktreePath: String, branch: String) = WorkAtRisk(emptyList(), emptyList())
        override fun removeWorktree(repo: String, worktreePath: String) = error("not used")
        override fun deleteBranch(repo: String, branch: String) = error("not used")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = ProjectStore(MemoryRepository(), EventBus(), scope)
    private val switchProject = SwitchProject(store)
    private val windows = CanvasWindows(store, switchProject).also { it.attach(scope) }
    private val openWindow = OpenCanvasWindow(store, windows)
    private val closeWindow = CloseCanvasWindow(windows)
    private val addProject = AddProject(store, FakeGit())
    private val first = store.projects.value.activeId
    private val shop = (addProject(File("/code/shop").absolutePath) as AddProject.Result.Added).id

    @AfterTest fun cleanUp() = scope.cancel()

    private fun projectOf(window: Int) = windows.find(window)!!.project

    @Test fun `Tasker starts with one window, which follows the active project`() {
        assertEquals(listOf(1), windows.open.value.map { it.id })
        assertEquals(shop, projectOf(1)) // adding a project opened it in the window the user works in
        switchProject(first)
        assertEquals(first, projectOf(1))
    }

    @Test fun `a new window shows its own project and focusing it makes that project active`() {
        switchProject(first)
        val second = openWindow(shop)!!
        assertEquals(first, projectOf(1))
        assertEquals(shop, projectOf(second.id))
        windows.focus(second.id)
        assertEquals(shop, store.projects.value.activeId)
        assertEquals(first, projectOf(1))
        windows.focus(1)
        assertEquals(first, store.projects.value.activeId)
        assertEquals(shop, projectOf(second.id))
    }

    @Test fun `switching projects changes only the focused window`() {
        val second = openWindow(first)!!
        windows.focus(second.id)
        switchProject(shop)
        assertEquals(shop, projectOf(second.id))
        assertEquals(shop, projectOf(1))
        switchProject(first)
        assertEquals(first, projectOf(second.id))
        assertEquals(shop, projectOf(1))
    }

    @Test fun `a window whose project is removed shows the active one`() {
        switchProject(first)
        val second = openWindow(shop)!!
        RemoveProject(store)(shop)
        assertEquals(first, projectOf(second.id))
    }

    @Test fun `the last window cannot be closed, others can`() {
        assertFalse(closeWindow(1))
        val second = openWindow(first)!!
        windows.focus(second.id)
        assertTrue(closeWindow(second.id))
        assertEquals(1, windows.focused)
        assertNull(openWindow(ProjectId("p_missing")))
    }
}
