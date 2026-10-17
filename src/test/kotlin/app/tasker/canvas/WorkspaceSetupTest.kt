package app.tasker.canvas

import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.CanvasEvent
import app.tasker.canvas.domain.TerminalConfig
import app.tasker.canvas.domain.WorkspaceCode
import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceSetupTest {
    private val running = BoardId("a_running")
    private val plain = TerminalId("t_plain")
    private val coded = TerminalId("t_coded")
    private val code = WorkspaceCode(
        repoPath = "/src/shop",
        branch = "tasker/refund-api",
        baseBranch = "develop",
        worktreePath = "/src/shop.tasker-worktrees/refund-api",
    )

    private fun canvas() = Canvas()
        .createBoard(running, "Running", WorldPoint(0f, 0f)).canvas
        .addWorkspace(running, plain, "Shell", TerminalConfig("", "~/notes")).canvas
        .addWorkspace(running, coded, "Refund API", TerminalConfig("claude", "~"), code = code).canvas

    private fun Canvas.workspace(id: TerminalId) = findWorkspace(id)!!.second

    @Test fun `a plain workspace is ready at once`() {
        val workspace = canvas().workspace(plain)
        assertEquals(WorkspaceSetup.Ready, workspace.setup)
        assertTrue(workspace.canRun)
        assertNull(workspace.code)
    }

    @Test fun `a workspace with code waits for its worktree and runs inside it`() {
        val workspace = canvas().workspace(coded)
        assertEquals(WorkspaceSetup.Preparing, workspace.setup)
        assertFalse(workspace.canRun)
        assertEquals(code.worktreePath, workspace.config.workingDirectory)
    }

    @Test fun `marking ready lets the terminal start`() {
        val change = canvas().markWorkspaceReady(coded)
        val ready = change.canvas.workspace(coded)
        assertTrue(ready.canRun)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.WorkspaceReady(ready, firstStart = true)), change.events)
    }

    @Test fun `marking ready twice does nothing the second time`() {
        val once = canvas().markWorkspaceReady(coded).canvas
        val twice = once.markWorkspaceReady(coded)
        assertEquals(once, twice.canvas)
        assertTrue(twice.events.isEmpty())
    }

    @Test fun `a failed setup keeps the reason and never runs`() {
        val failed = canvas().markWorkspaceFailed(coded, "  branch already exists ").canvas
        assertEquals(WorkspaceSetup.Failed("branch already exists"), failed.workspace(coded).setup)
        assertTrue(failed.markWorkspaceReady(coded).events.isEmpty())
    }

    @Test fun `only workspaces still preparing can fail`() {
        val ready = canvas().markWorkspaceReady(coded).canvas
        assertEquals(ready, ready.markWorkspaceFailed(coded, "late").canvas)
    }

    @Test fun `a ready worktree can go missing and come back`() {
        val missing = canvas().markWorkspaceReady(coded).canvas.markWorkspaceMissing(coded).canvas
        assertEquals(WorkspaceSetup.Missing, missing.workspace(coded).setup)
        assertFalse(missing.workspace(coded).canRun)
        val back = missing.markWorkspaceReady(coded)
        assertTrue(back.canvas.workspace(coded).canRun)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.WorkspaceReady(back.canvas.workspace(coded), firstStart = false)), back.events)
    }

    @Test fun `failed and missing workspaces can be prepared again`() {
        val failed = canvas().markWorkspaceFailed(coded, "boom").canvas
        val retried = failed.prepareWorkspaceAgain(coded).canvas
        assertEquals(WorkspaceSetup.Preparing, retried.workspace(coded).setup)
        assertTrue(retried.markWorkspaceReady(coded).canvas.workspace(coded).canRun)

        val missing = canvas().markWorkspaceReady(coded).canvas.markWorkspaceMissing(coded).canvas
        assertEquals(WorkspaceSetup.Preparing, missing.prepareWorkspaceAgain(coded).canvas.workspace(coded).setup)
    }

    @Test fun `ready, preparing and plain workspaces are not prepared again`() {
        val ready = canvas().markWorkspaceReady(coded).canvas
        assertEquals(ready, ready.prepareWorkspaceAgain(coded).canvas)
        assertEquals(ready, ready.prepareWorkspaceAgain(plain).canvas)
        val preparing = canvas()
        assertEquals(preparing, preparing.prepareWorkspaceAgain(coded).canvas)
    }

    @Test fun `plain workspaces are never missing`() {
        val c = canvas()
        assertEquals(c, c.markWorkspaceMissing(plain).canvas)
    }

    @Test fun `code and setup survive a save and load`() {
        val file = File.createTempFile("tasker-workspaces", ".json").also { it.deleteOnExit() }
        val repo = JsonCanvasRepository(file)
        val other = TerminalId("t_other")
        val original = canvas()
            .addWorkspace(running, other, "Broken", TerminalConfig("", "~"), code = code.copy(branch = "tasker/broken")).canvas
            .markWorkspaceFailed(other, "not a git repository").canvas
        repo.save(original)
        assertEquals(original, repo.load())
    }
}
