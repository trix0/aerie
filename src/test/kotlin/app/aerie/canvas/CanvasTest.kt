package app.aerie.canvas

import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.BoardLayout
import app.aerie.canvas.domain.Edges
import app.aerie.canvas.domain.Snapping
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.Tint
import app.aerie.shared.kernel.WorldRect
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CanvasEvent
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.Viewport
import app.aerie.canvas.infrastructure.JsonCanvasRepository
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldSize
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasTest {
    private val impl = BoardId("a_impl")
    private val review = BoardId("a_review")
    private val term = TerminalId("t_1")

    private fun canvas() = Canvas()
        .createBoard(impl, "Implementing", WorldPoint(0f, 0f)).canvas
        .createBoard(review, "  ", WorldPoint(1200f, 0f)).canvas
        .addWorkspace(impl, term, "Refund API", TerminalConfig("claude", "~/repo")).canvas

    @Test fun `blank titles fall back`() = assertEquals("New board", canvas().board(review)!!.title)

    @Test fun `workspace is placed below the header`() {
        val workspace = canvas().findWorkspace(term)!!.second
        assertTrue(workspace.position.y >= Board.HEADER_HEIGHT)
    }

    @Test fun `moving a workspace onto another board changes its board and emits an event`() {
        val change = canvas().moveWorkspace(term, review, WorldPoint(1250f, 100f))
        assertEquals(review, change.canvas.findWorkspace(term)!!.first.id)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.WorkspaceMoved(term, impl, review)), change.events)
        assertTrue(change.canvas.board(impl)!!.workspaces.isEmpty())
    }

    @Test fun `a workspace is kept inside a free board`() {
        val free = canvas().setBoardLayout(impl, BoardLayout.Free).canvas
        val moved = free.moveWorkspace(term, impl, WorldPoint(-500f, -500f)).canvas.findWorkspace(term)!!.second
        assertEquals(WorldPoint(Board.PADDING, Board.CONTENT_TOP), moved.position)
    }

    @Test fun `grid boards keep workspaces in tidy rows`() {
        var b = canvas()
        repeat(3) { b = b.addWorkspace(impl, TerminalId("t_x$it"), "x$it", TerminalConfig("", "~")).canvas }
        val board = b.board(impl)!!
        val xs = board.workspaces.map { it.position.x }.distinct().sorted()
        assertEquals(2, xs.size) // 960 wide board fits two 440 wide workspaces per row
        assertEquals(2, board.workspaces.map { it.position.y }.distinct().size)
        assertTrue(board.bounds.height >= board.workspaces.maxOf { it.position.y + it.size.height })
    }

    @Test fun `dropping into a grid inserts at the slot under the pointer`() {
        var b = canvas()
        val second = TerminalId("t_2")
        b = b.addWorkspace(impl, second, "second", TerminalConfig("", "~")).canvas
        // Drag the second workspace onto the first slot: they swap order.
        b = b.moveWorkspace(second, impl, WorldPoint(Board.PADDING, Board.CONTENT_TOP)).canvas
        val order = b.board(impl)!!.workspaces.sortedBy { it.position.x }.map { it.id }
        assertEquals(listOf(second, term), order)
    }

    @Test fun `widening a grid board reflows workspaces into more columns`() {
        var b = canvas()
        repeat(2) { b = b.addWorkspace(impl, TerminalId("t_r$it"), "r$it", TerminalConfig("", "~")).canvas }
        assertEquals(2, b.board(impl)!!.workspaces.map { it.position.y }.distinct().size)
        b = b.resizeBoardBy(impl, 500f, 0f).canvas
        assertEquals(1, b.board(impl)!!.workspaces.map { it.position.y }.distinct().size)
    }

    @Test fun `an empty grid board resizes in both directions`() {
        val b = Canvas().createBoard(impl, "Empty", WorldPoint(0f, 0f)).canvas
        val resized = b.resizeBoardBy(impl, 100f, 150f).canvas.board(impl)!!.bounds
        assertEquals(Board.DEFAULT_SIZE.width + 100f, resized.width)
        assertEquals(Board.DEFAULT_SIZE.height + 150f, resized.height)
    }

    @Test fun `collapsed workspaces free up their row in a grid`() {
        var b = canvas()
        val t2 = TerminalId("t_2"); val t3 = TerminalId("t_3")
        b = b.addWorkspace(impl, t2, "two", TerminalConfig("", "~")).canvas
        b = b.addWorkspace(impl, t3, "three", TerminalConfig("", "~")).canvas // goes to row 2
        val before = b.findWorkspace(t3)!!.second.position.y
        b = b.setWorkspaceCollapsed(term, true).canvas.setWorkspaceCollapsed(t2, true).canvas
        val after = b.findWorkspace(t3)!!.second.position.y
        assertEquals(Board.CONTENT_TOP + Workspace.COLLAPSED_HEIGHT + Board.PADDING, after)
        assertTrue(after < before)
    }

    @Test fun `dragging the left edge keeps free workspaces in place on the canvas`() {
        val free = canvas().setBoardLayout(impl, BoardLayout.Free).canvas
        val workspaceWorldX = free.board(impl)!!.let { it.worldRectOf(it.workspaces.single()).x }
        val start = free.board(impl)!!.bounds
        val rect = Edges(left = true).resize(start, -200f, 0f, 320f, 220f)
        val moved = free.setBoardBounds(impl, rect).canvas.board(impl)!!
        assertEquals(start.x - 200f, moved.bounds.x)
        assertEquals(workspaceWorldX, moved.worldRectOf(moved.workspaces.single()).x)
    }

    @Test fun `an edge cannot cut through a free workspace`() {
        val free = canvas().setBoardLayout(impl, BoardLayout.Free).canvas
        val start = free.board(impl)!!.bounds
        val squeezed = free.setBoardBounds(impl, Edges(right = true).resize(start, -900f, 0f, 320f, 220f)).canvas.board(impl)!!
        val workspace = squeezed.workspaces.single()
        assertTrue(squeezed.bounds.width >= workspace.position.x + workspace.size.width)
    }

    @Test fun `moving snaps to a neighbour's edge with a gap`() {
        val other = WorldRect(0f, 0f, 400f, 300f)
        val moving = WorldRect(437f, 5f, 200f, 200f) // 5 units from "right of other + GAP" (432)
        val snap = Snapping.move(moving, listOf(other), threshold = 10f)
        assertEquals(400f + Snapping.GAP, snap.rect.x)
        assertEquals(0f, snap.rect.y) // top aligns with the other's top
        assertEquals(2, snap.guides.size)
    }

    @Test fun `without neighbours positions snap to the grid`() {
        val snap = Snapping.move(WorldRect(13f, 21f, 100f, 100f), emptyList(), threshold = 10f)
        assertEquals(WorldPoint(16f, 24f), snap.rect.origin)
        assertTrue(snap.guides.isEmpty())
    }

    @Test fun `tints are saved`() {
        val file = File.createTempFile("aerie-tint", ".json").also { it.deleteOnExit() }
        val b = canvas().setBoardTint(impl, Tint.Purple).canvas.setWorkspaceTint(term, Tint.Green).canvas.setWorkspaceCollapsed(term, true).canvas
            .setTerminalTint(term, Tint.Blue).canvas
        assertEquals(Tint.Blue, b.findWorkspace(term)!!.second.terminalTint)
        JsonCanvasRepository(file).save(b)
        assertEquals(b, JsonCanvasRepository(file).load())
    }

    @Test fun `delta moves accumulate`() {
        var b = canvas()
        repeat(10) { b = b.moveBoardBy(impl, 3f, -2f).canvas }
        assertEquals(WorldPoint(30f, -20f), b.board(impl)!!.bounds.origin)
    }

    @Test fun `a board cannot shrink below its workspaces`() {
        val resized = canvas().resizeBoard(impl, WorldSize(10f, 10f)).canvas.board(impl)!!
        val workspace = resized.workspaces.single()
        assertTrue(resized.bounds.width >= workspace.position.x + workspace.size.width)
    }

    @Test fun `removing a board reports its terminals`() {
        val change = canvas().removeBoard(impl)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.BoardRemoved(impl, listOf(term))), change.events)
    }

    @Test fun `a board without a position goes right of the others`() {
        assertEquals(WorldPoint(0f, 0f), Canvas().freeSpotForBoard())
        val spot = canvas().moveBoard(review, WorldPoint(1200f, -50f)).canvas.freeSpotForBoard()
        assertEquals(1200f + Board.DEFAULT_SIZE.width + 60f, spot.x)
        assertEquals(-50f, spot.y)
    }

    @Test fun `zoom keeps the point under the cursor fixed`() {
        val v = Viewport(100f, 50f, 1f)
        val before = v.toWorld(400f, 300f)
        val after = v.zoomedAt(400f, 300f, 2f).toWorld(400f, 300f)
        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
    }

    @Test fun `canvas survives a save and load`() {
        val file = File.createTempFile("aerie-board", ".json").also { it.deleteOnExit() }
        val repo = JsonCanvasRepository(file)
        val original = canvas().renameWorkspace(term, "Refund \"v2\"\n").canvas.withViewport(Viewport(12.5f, -3f, 0.75f))
        repo.save(original)
        assertEquals(original, repo.load())
    }
}
