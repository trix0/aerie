package app.aerie.canvas

import app.aerie.canvas.domain.BoardLayout
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.Direction
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.workspaceToward
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavigationTest {
    private val running = BoardId("b_running")
    private val review = BoardId("b_review")
    private val a = TerminalId("a")
    private val b = TerminalId("b")
    private val low = TerminalId("low")
    private val c = TerminalId("c")

    /**
     * Board "Running" (free layout) with a at the top left, b to its right and `low` below b, board "Review" to the
     * right with c level with a.
     */
    private fun canvas(): Canvas {
        var x = Canvas()
            .createBoard(running, "Running", WorldPoint(0f, 0f), WorldSize(2000f, 1400f)).canvas
            .createBoard(review, "Review", WorldPoint(2400f, 0f), WorldSize(1000f, 1400f)).canvas
            .setBoardLayout(running, BoardLayout.Free).canvas
            .setBoardLayout(review, BoardLayout.Free).canvas
        for (id in listOf(a, b, low)) x = x.addWorkspace(running, id, id.value, TerminalConfig("claude", "~")).canvas
        x = x.addWorkspace(review, c, "c", TerminalConfig("claude", "~")).canvas
        x = x.moveWorkspace(a, running, WorldPoint(40f, 80f)).canvas
        x = x.moveWorkspace(b, running, WorldPoint(1000f, 80f)).canvas
        x = x.moveWorkspace(low, running, WorldPoint(1000f, 700f)).canvas
        return x.moveWorkspace(c, review, WorldPoint(2440f, 80f)).canvas
    }

    @Test fun `arrows go to the nearest workspace that way, across boards`() {
        val x = canvas()
        assertEquals(b, x.workspaceToward(a, Direction.Right))
        assertEquals(c, x.workspaceToward(b, Direction.Right), "into the next board")
        assertEquals(b, x.workspaceToward(c, Direction.Left))
        assertEquals(low, x.workspaceToward(b, Direction.Down))
        assertEquals(b, x.workspaceToward(low, Direction.Up))
        assertNull(x.workspaceToward(c, Direction.Right))
        assertNull(x.workspaceToward(a, Direction.Up))
        assertNull(x.workspaceToward(TerminalId("gone"), Direction.Left))
    }

    @Test fun `straight ahead wins over a nearer one off to the side`() {
        // From low, left: a is up and to the left, nothing is level; a is still the one that way.
        assertEquals(a, canvas().workspaceToward(low, Direction.Left))
        // From a, right: b (level) rather than low (lower, about as far).
        assertEquals(b, canvas().workspaceToward(a, Direction.Right))
    }
}
