package app.aerie.tasks

import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.infrastructure.JsonCanvasRepository
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncedFiles
import app.aerie.tasks.application.AddTask
import app.aerie.tasks.application.ChangeTaskBoard
import app.aerie.tasks.application.CloseTask
import app.aerie.tasks.application.CreateTaskBoard
import app.aerie.tasks.application.DeleteTask
import app.aerie.tasks.application.SetTaskBrief
import app.aerie.tasks.application.TaskBoards
import app.aerie.tasks.application.TaskStores
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskOrigin
import app.aerie.tasks.domain.TaskState
import app.aerie.tasks.infrastructure.JsonTaskListRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskBoardsTest {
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
    private val dir: File = Files.createTempDirectory("aerie-tasks").toFile()
    private val projects = ProjectStore(MemoryRepository(), EventBus(), scope)
    private val files = JsonTaskListRepository(dir)
    private val stores = TaskStores(files, scope, saveDebounceMillis = 0)
    private var now = 1_000L
    private val boards = TaskBoards(projects, stores, Clock { now })
    private val createTaskBoard = CreateTaskBoard(projects)
    private val addTask = AddTask(boards)
    private val closeTask = CloseTask(boards)
    private val deleteTask = DeleteTask(boards)
    private val changeTaskBoard = ChangeTaskBoard(boards)
    private val setBrief = SetTaskBrief(boards, files)

    @AfterTest fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private val canvas get() = projects.active.canvas.value

    @Test fun `a task board has a title and a prefix, and no two task boards share a prefix`() {
        val id = createTaskBoard("Working tasks", "T-number")
        val board = canvas.board(id)!!
        assertEquals("Working tasks", board.title)
        assertEquals("T", board.tasks!!.prefix)
        assertFailsWith<TaskException> { createTaskBoard("Other", "t") }
        assertFailsWith<TaskException> { createTaskBoard("Bad", "7") }
        createTaskBoard("Bring-up", "B")
        assertEquals(2, canvas.taskBoards.size)
    }

    @Test fun `a task board never takes workspaces, never collects them, and workspaces cannot be moved into it`() {
        val tasks = createTaskBoard("Working tasks", "T")
        val config = TerminalConfig("sh", "~")
        val c0 = canvas.createBoard(BoardId("a_run"), "Running", WorldPoint(0f, 0f)).canvas
        assertTrue(c0.addWorkspace(tasks, TerminalId("t_1"), "x", config).events.isEmpty())
        val c1 = c0.addWorkspace(BoardId("a_run"), TerminalId("t_1"), "x", config).canvas
        assertEquals(c1, c1.moveWorkspace(TerminalId("t_1"), tasks, WorldPoint(10f, 10f)).canvas)
        assertEquals(c1, c1.setBoardRule(tasks, app.aerie.canvas.domain.BoardRule(app.aerie.canvas.domain.Collect.NeedsInput)).canvas)
    }

    @Test fun `tasks are saved per board and read back with every field`() {
        val board = createTaskBoard("Working tasks", "T")
        val (_, task) = addTask(board, "Fix login", origin = TaskOrigin("meeting", "row-1"), aliases = listOf("MEET-1"))
        now = 2_000L
        closeTask(board, task.number, TaskState.Done, "fixed")
        stores.flush()
        val project = projects.projects.value.activeId
        val file = File(dir, "projects/${project.value}/tasks/${board.value}.json")
        assertTrue(file.isFile)
        val back = files.load(project, board)!!
        assertEquals(stores.get(project, board), back)
        assertEquals(2_000L, back.task(1)!!.closedAt)
        assertEquals("meeting", back.task(1)!!.origin.source)
    }

    @Test fun `closing without a note warns, deleting is only for hand-added tasks`() {
        val board = createTaskBoard("Working tasks", "T")
        addTask(board, "a")
        addTask(board, "b", origin = TaskOrigin("meeting"))
        assertNotNull(closeTask(board, 1, TaskState.Done, "").warning)
        assertNull(closeTask(board, 1, TaskState.Done, "did it").warning)
        deleteTask(board, 1)
        assertFailsWith<TaskException> { deleteTask(board, 2) }
        assertEquals(3, addTask(board, "c").second.number)
    }

    @Test fun `a task stays linked to its workspace, also one without git, like a note's task`() {
        val board = createTaskBoard("Working tasks", "T")
        addTask(board, "Fix login")
        val run = BoardId("a_run")
        val ws = TerminalId("t_plain")
        projects.active.change { it.createBoard(run, "Running", WorldPoint(900f, 0f)) }
        projects.active.change { it.addWorkspace(run, ws, "T-1 · Fix login", TerminalConfig("sh", "~")) }
        val workspaces = app.aerie.tasks.application.TaskWorkspaces(projects, statusOf = { null }, hasSession = { true })

        app.aerie.tasks.application.LinkTaskWorkspace(boards)(board, 1, ws)
        stores.flush()
        val project = projects.projects.value.activeId
        val task = files.load(project, board)!!.task(1)!! // the link is saved
        assertEquals(ws, task.workspace)
        assertNull(task.slug) // a plain workspace has no branch name
        val found = workspaces.of(projects.projects.value.active, task)
        assertTrue(found is app.aerie.tasks.application.TaskWorkspace.OnCanvas && found.workspace.id == ws && found.live)
        // A linked workspace is not offered again as a look-alike.
        assertTrue(workspaces.candidates(projects.projects.value.active, "T-1", "T", task).isEmpty())

        app.aerie.tasks.application.LinkTaskWorkspace(boards)(board, 1, null)
        assertNull(stores.get(project, board).task(1)!!.workspace)
        assertEquals(listOf("T-1 · Fix login"), stores.get(project, board).task(1)!!.workedUnder)
    }

    @Test fun `the prefix cannot change once a number was issued`() {
        val board = createTaskBoard("Working tasks", "T")
        changeTaskBoard(board, prefix = "W")
        assertEquals("W", canvas.board(board)!!.tasks!!.prefix)
        addTask(board, "a")
        assertFailsWith<TaskException> { changeTaskBoard(board, prefix = "X") }
    }

    @Test fun `a brief is never written over blindly, and hand edits need an explicit yes`() {
        val board = createTaskBoard("Working tasks", "T")
        addTask(board, "a")
        val written = setBrief(board, 1, "# T-1\n\n## Open questions\n")
        assertFalse(written.editedByHand)
        assertFailsWith<TaskException> { setBrief(board, 1, "new") }
        setBrief(board, 1, "second", replace = true)

        // The user edits it in Aerie: saved, and from then on it counts as edited by hand.
        assertTrue(setBrief(board, 1, "second, with my notes", byHand = true).editedByHand)
        assertFailsWith<TaskException> { setBrief(board, 1, "third", replace = true) }
        assertEquals("third", setBrief(board, 1, "third", replaceEdited = true).text)
    }

    @Test fun `a broken tasks file makes the board read-only instead of numbering from 1 again`() {
        val board = createTaskBoard("Working tasks", "T")
        val project = projects.projects.value.activeId
        File(dir, "projects/${project.value}/tasks/${board.value}.json").apply { parentFile.mkdirs(); writeText("{not json") }
        val fresh = TaskBoards(projects, TaskStores(files, scope, 0), Clock { now })
        assertFailsWith<TaskException> { AddTask(fresh)(board, "a") }
        assertNotNull(fresh.stores.problemOf(project, board))
    }

    @Test fun `deleting a task board puts its tasks aside`() {
        val board = createTaskBoard("Working tasks", "T")
        addTask(board, "a")
        stores.flush()
        stores.archive(board)
        val project = projects.projects.value.activeId
        val tasks = File(dir, "projects/${project.value}/tasks")
        assertFalse(File(tasks, "${board.value}.json").exists())
        assertEquals(1, File(tasks, "deleted").listFiles()!!.count { it.name.endsWith(".json") })
    }

    @Test fun `the task board's spec is saved in the canvas`() {
        val file = File(dir, "canvas.json")
        val repo = JsonCanvasRepository(file)
        val c = Canvas().createTaskBoard(BoardId("a_t"), "Working tasks", TaskBoardSpec("T", BoardId("a_run")), WorldPoint(0f, 0f)).canvas
        repo.save(c)
        assertEquals(TaskBoardSpec("T", BoardId("a_run")), repo.load()!!.board(BoardId("a_t"))!!.tasks)
        repo.save(c.setPrimaryTaskBoard(BoardId("a_t")).canvas)
        assertEquals(BoardId("a_t"), repo.load()!!.primaryTaskBoard?.id)
    }

    @Test fun `a canvas has at most one primary task board`() {
        var c = Canvas()
            .createTaskBoard(BoardId("a_t"), "Working", TaskBoardSpec("T"), WorldPoint(0f, 0f)).canvas
            .createTaskBoard(BoardId("a_b"), "Bugs", TaskBoardSpec("B", primary = true), WorldPoint(500f, 0f)).canvas
            .createBoard(BoardId("a_run"), "Running", WorldPoint(1000f, 0f)).canvas
        assertEquals(BoardId("a_b"), c.primaryTaskBoard?.id) // created as primary
        c = c.setPrimaryTaskBoard(BoardId("a_t")).canvas
        assertEquals(listOf(BoardId("a_t")), c.taskBoards.filter { it.tasks!!.primary }.map { it.id }) // the other one unmarked
        assertEquals(c, c.setPrimaryTaskBoard(BoardId("a_run")).canvas) // an ordinary board cannot be primary
        c = c.setTaskBoardSpec(BoardId("a_t"), TaskBoardSpec("W")).canvas
        assertEquals(BoardId("a_t"), c.primaryTaskBoard?.id) // a prefix change keeps it primary…
        c = c.setTaskBoardSpec(BoardId("a_b"), TaskBoardSpec("B", primary = true)).canvas
        assertEquals(BoardId("a_t"), c.primaryTaskBoard?.id) // …and cannot make a second one
        assertNull(c.setPrimaryTaskBoard(null).canvas.primaryTaskBoard)
    }

    @Test fun `tasks and briefs sync as their own part, without home-folder rewriting`() {
        assertEquals(SyncPart.Tasks, SyncedFiles.partOf("projects/p_1/tasks/a_1.json"))
        assertEquals(SyncPart.Tasks, SyncedFiles.partOf("projects/p_1/tasks/a_1/T-7.md"))
        assertEquals(SyncPart.Tasks, SyncedFiles.partOf("projects/p_1/tasks/deleted/a_1-5.json"))
        assertNull(SyncedFiles.partOf("projects/p_1/tasks/a_1.json.tmp"))
        assertEquals(SyncPart.Projects, SyncedFiles.partOf("projects/p_1/canvas.json"))
        assertFalse(SyncedFiles.holdsPaths("projects/p_1/tasks/a_1.json"))
    }
}
