package app.aerie.projects

import app.aerie.canvas.application.AddWorkspace
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.application.CreateBoard
import app.aerie.canvas.domain.Canvas
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.application.RemoveProject
import app.aerie.projects.application.SwitchProject
import app.aerie.projects.application.UpdateProjectSettings
import app.aerie.projects.domain.ProjectEvent
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.DomainEvent
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.WorldPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectUseCasesTest {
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

    /** Knows one repository at /code/shop (default branch "trunk"); everything inside it belongs to it. */
    private class FakeGit : GitWorktrees {
        val root = File("/code/shop").absolutePath
        override fun repoRoot(path: String) = root.takeIf { File(path).absolutePath.startsWith(it) }
        override fun defaultBranch(repo: String) = "trunk"
        override fun localBranches(repo: String) = listOf("trunk")
        override fun checkout(path: String) = error("not used")
        override fun addWorktree(repo: String, worktreePath: String, branch: String, base: String) = error("not used")
        override fun checkoutWorktree(repo: String, worktreePath: String, branch: String) = error("not used")
        override fun workAtRisk(repo: String, worktreePath: String, branch: String) = WorkAtRisk(emptyList(), emptyList())
        override fun removeWorktree(repo: String, worktreePath: String) = error("not used")
        override fun deleteBranch(repo: String, branch: String) = error("not used")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val events = EventBus()
    private val published = mutableListOf<DomainEvent>()
    private val repository = MemoryRepository()
    private val git = FakeGit()

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { events.stream.collect { published += it } }
    }

    private val store = ProjectStore(repository, events, scope)
    private val addProject = AddProject(store, git)

    @AfterTest fun cleanUp() = scope.cancel()

    @Test fun `a fresh install gets a saved Default project`() {
        assertEquals(listOf("Default"), store.projects.value.projects.map { it.name })
        assertEquals(store.projects.value, repository.saved)
        assertNotNull(store.canvasOf(store.projects.value.activeId))
    }

    @Test fun `adding a repository names it after the folder, detects the base branch and opens it`() {
        val result = addProject(File(git.root, "src/main").path)

        val id = assertIs<AddProject.Result.Added>(result).id
        val project = store.projects.value.active
        assertEquals(id, project.id)
        assertEquals("shop", project.name)
        assertEquals(git.root, project.repoPath)
        assertEquals("trunk", project.baseBranch)
        assertNotNull(store.canvasOf(id))
        assertEquals(repository.saved, store.projects.value)
        assertTrue(ProjectEvent.ProjectAdded(id) in published)
    }

    @Test fun `adding the same repository again just opens it`() {
        val id = (addProject(git.root) as AddProject.Result.Added).id
        val default = store.projects.value.projects.first().id
        SwitchProject(store)(default)

        assertEquals(AddProject.Result.AlreadyAdded(id), addProject(File(git.root, "docs").path))
        assertEquals(id, store.projects.value.activeId)
        assertEquals(2, store.projects.value.projects.size)
    }

    @Test fun `a folder outside any repository is refused`() {
        assertEquals(AddProject.Result.NotARepository, addProject(File("/elsewhere").absolutePath))
        assertEquals(1, store.projects.value.projects.size)
    }

    @Test fun `canvas use cases act on the active project unless told otherwise`() {
        val default = store.projects.value.activeId
        val createBoard = CreateBoard(store)
        createBoard(WorldPoint(0f, 0f), "Default board")
        val shop = (addProject(git.root) as AddProject.Result.Added).id
        createBoard(WorldPoint(0f, 0f), "Shop board")

        assertEquals(listOf("Default board"), store.canvasOf(default)!!.canvas.value.boards.map { it.title })
        assertEquals(listOf("Shop board"), store.canvasOf(shop)!!.canvas.value.boards.map { it.title })

        createBoard.atFreeSpot("Background board", project = default)
        assertEquals(listOf("Default board", "Background board"), store.canvasOf(default)!!.canvas.value.boards.map { it.title })
        assertEquals(shop, store.projects.value.activeId)
        assertNull(store.of(ProjectId("p_nope")))
    }

    @Test fun `settings are saved`() {
        val id = store.projects.value.activeId
        assertEquals(UpdateProjectSettings.Result.Updated, UpdateProjectSettings(store)(id, name = "Scratch", defaultPreset = PresetId("ps_codex")))
        assertEquals("Scratch", repository.saved!!.active.name)
        assertEquals(PresetId("ps_codex"), repository.saved!!.active.defaultPresetId)
        assertEquals(UpdateProjectSettings.Result.NotFound, UpdateProjectSettings(store)(ProjectId("p_nope"), name = "x"))
    }

    @Test fun `files to copy into worktrees are saved, or refused without changing anything`() {
        val id = store.projects.value.activeId
        UpdateProjectSettings(store)(id, copyIntoWorktrees = listOf(".env", " .env.local "))
        assertEquals(listOf(".env", ".env.local"), repository.saved!!.active.copyIntoWorktrees)
        val refused = UpdateProjectSettings(store)(id, name = "Other", copyIntoWorktrees = listOf("../x"))
        assertIs<UpdateProjectSettings.Result.Refused>(refused)
        assertEquals(listOf(".env", ".env.local"), repository.saved!!.active.copyIntoWorktrees)
        assertEquals(false, repository.saved!!.active.name == "Other")
    }

    @Test fun `removing a project stops its terminals and forgets its canvas`() {
        val default = store.projects.value.activeId
        val shop = (addProject(git.root) as AddProject.Result.Added).id
        val board = CreateBoard(store)(WorldPoint(0f, 0f))
        val terminal = AddWorkspace(store)(AddWorkspace.Input(board, "fix login", "", "~"))!!

        assertTrue(RemoveProject(store)(shop))

        assertEquals(default, store.projects.value.activeId)
        assertNull(store.canvasOf(shop))
        assertTrue(ProjectEvent.ProjectRemoved(shop, listOf(terminal)) in published)
        assertNotNull(repository.canvases[shop], "its canvas was flushed before it was dropped")
    }

    @Test fun `the last project cannot be removed`() {
        assertFalse(RemoveProject(store)(store.projects.value.activeId))
        assertEquals(1, store.projects.value.projects.size)
    }
}
