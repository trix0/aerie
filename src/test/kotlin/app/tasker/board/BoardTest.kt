package app.tasker.board

import app.tasker.board.domain.Area
import app.tasker.board.domain.AreaLayout
import app.tasker.board.domain.Edges
import app.tasker.board.domain.Snapping
import app.tasker.board.domain.TerminalCard
import app.tasker.board.domain.Tint
import app.tasker.shared.kernel.WorldRect
import app.tasker.board.domain.Board
import app.tasker.board.domain.BoardEvent
import app.tasker.board.domain.TerminalConfig
import app.tasker.board.domain.Viewport
import app.tasker.board.infrastructure.JsonBoardRepository
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldSize
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoardTest {
    private val impl = AreaId("a_impl")
    private val review = AreaId("a_review")
    private val term = TerminalId("t_1")

    private fun board() = Board()
        .createArea(impl, "Implementing", WorldPoint(0f, 0f)).board
        .createArea(review, "  ", WorldPoint(1200f, 0f)).board
        .addTerminal(impl, term, "Refund API", TerminalConfig("claude", "~/repo")).board

    @Test fun `blank titles fall back`() = assertEquals("New board", board().area(review)!!.title)

    @Test fun `card is placed below the header`() {
        val card = board().findCard(term)!!.second
        assertTrue(card.position.y >= Area.HEADER_HEIGHT)
    }

    @Test fun `moving a card onto another area changes its area and emits an event`() {
        val change = board().moveTerminal(term, review, WorldPoint(1250f, 100f))
        assertEquals(review, change.board.findCard(term)!!.first.id)
        assertEquals(listOf<BoardEvent>(BoardEvent.TerminalMoved(term, impl, review)), change.events)
        assertTrue(change.board.area(impl)!!.cards.isEmpty())
    }

    @Test fun `a card is kept inside a free area`() {
        val free = board().setAreaLayout(impl, AreaLayout.Free).board
        val moved = free.moveTerminal(term, impl, WorldPoint(-500f, -500f)).board.findCard(term)!!.second
        assertEquals(WorldPoint(Area.PADDING, Area.CONTENT_TOP), moved.position)
    }

    @Test fun `grid areas keep cards in tidy rows`() {
        var b = board()
        repeat(3) { b = b.addTerminal(impl, TerminalId("t_x$it"), "x$it", TerminalConfig("", "~")).board }
        val area = b.area(impl)!!
        val xs = area.cards.map { it.position.x }.distinct().sorted()
        assertEquals(2, xs.size) // 960 wide area fits two 440 wide cards per row
        assertEquals(2, area.cards.map { it.position.y }.distinct().size)
        assertTrue(area.bounds.height >= area.cards.maxOf { it.position.y + it.size.height })
    }

    @Test fun `dropping into a grid inserts at the slot under the pointer`() {
        var b = board()
        val second = TerminalId("t_2")
        b = b.addTerminal(impl, second, "second", TerminalConfig("", "~")).board
        // Drag the second card onto the first slot: they swap order.
        b = b.moveTerminal(second, impl, WorldPoint(Area.PADDING, Area.CONTENT_TOP)).board
        val order = b.area(impl)!!.cards.sortedBy { it.position.x }.map { it.id }
        assertEquals(listOf(second, term), order)
    }

    @Test fun `widening a grid area reflows cards into more columns`() {
        var b = board()
        repeat(2) { b = b.addTerminal(impl, TerminalId("t_r$it"), "r$it", TerminalConfig("", "~")).board }
        assertEquals(2, b.area(impl)!!.cards.map { it.position.y }.distinct().size)
        b = b.resizeAreaBy(impl, 500f, 0f).board
        assertEquals(1, b.area(impl)!!.cards.map { it.position.y }.distinct().size)
    }

    @Test fun `an empty grid area resizes in both directions`() {
        val b = Board().createArea(impl, "Empty", WorldPoint(0f, 0f)).board
        val resized = b.resizeAreaBy(impl, 100f, 150f).board.area(impl)!!.bounds
        assertEquals(Area.DEFAULT_SIZE.width + 100f, resized.width)
        assertEquals(Area.DEFAULT_SIZE.height + 150f, resized.height)
    }

    @Test fun `collapsed cards free up their row in a grid`() {
        var b = board()
        val t2 = TerminalId("t_2"); val t3 = TerminalId("t_3")
        b = b.addTerminal(impl, t2, "two", TerminalConfig("", "~")).board
        b = b.addTerminal(impl, t3, "three", TerminalConfig("", "~")).board // goes to row 2
        val before = b.findCard(t3)!!.second.position.y
        b = b.setTerminalCollapsed(term, true).board.setTerminalCollapsed(t2, true).board
        val after = b.findCard(t3)!!.second.position.y
        assertEquals(Area.CONTENT_TOP + TerminalCard.COLLAPSED_HEIGHT + Area.PADDING, after)
        assertTrue(after < before)
    }

    @Test fun `dragging the left edge keeps free cards in place on the board`() {
        val free = board().setAreaLayout(impl, AreaLayout.Free).board
        val cardWorldX = free.area(impl)!!.let { it.worldRectOf(it.cards.single()).x }
        val start = free.area(impl)!!.bounds
        val rect = Edges(left = true).resize(start, -200f, 0f, 320f, 220f)
        val moved = free.setAreaBounds(impl, rect).board.area(impl)!!
        assertEquals(start.x - 200f, moved.bounds.x)
        assertEquals(cardWorldX, moved.worldRectOf(moved.cards.single()).x)
    }

    @Test fun `an edge cannot cut through a free card`() {
        val free = board().setAreaLayout(impl, AreaLayout.Free).board
        val start = free.area(impl)!!.bounds
        val squeezed = free.setAreaBounds(impl, Edges(right = true).resize(start, -900f, 0f, 320f, 220f)).board.area(impl)!!
        val card = squeezed.cards.single()
        assertTrue(squeezed.bounds.width >= card.position.x + card.size.width)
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
        val file = File.createTempFile("tasker-tint", ".json").also { it.deleteOnExit() }
        val b = board().setAreaTint(impl, Tint.Purple).board.setTerminalTint(term, Tint.Green).board.setTerminalCollapsed(term, true).board
        JsonBoardRepository(file).save(b)
        assertEquals(b, JsonBoardRepository(file).load())
    }

    @Test fun `delta moves accumulate`() {
        var b = board()
        repeat(10) { b = b.moveAreaBy(impl, 3f, -2f).board }
        assertEquals(WorldPoint(30f, -20f), b.area(impl)!!.bounds.origin)
    }

    @Test fun `an area cannot shrink below its cards`() {
        val resized = board().resizeArea(impl, WorldSize(10f, 10f)).board.area(impl)!!
        val card = resized.cards.single()
        assertTrue(resized.bounds.width >= card.position.x + card.size.width)
    }

    @Test fun `removing an area reports its terminals`() {
        val change = board().removeArea(impl)
        assertEquals(listOf<BoardEvent>(BoardEvent.AreaRemoved(impl, listOf(term))), change.events)
    }

    @Test fun `zoom keeps the point under the cursor fixed`() {
        val v = Viewport(100f, 50f, 1f)
        val before = v.toWorld(400f, 300f)
        val after = v.zoomedAt(400f, 300f, 2f).toWorld(400f, 300f)
        assertEquals(before.x, after.x, 0.01f)
        assertEquals(before.y, after.y, 0.01f)
    }

    @Test fun `board survives a save and load`() {
        val file = File.createTempFile("tasker-board", ".json").also { it.deleteOnExit() }
        val repo = JsonBoardRepository(file)
        val original = board().renameTerminal(term, "Refund \"v2\"\n").board.withViewport(Viewport(12.5f, -3f, 0.75f))
        repo.save(original)
        assertEquals(original, repo.load())
    }
}
