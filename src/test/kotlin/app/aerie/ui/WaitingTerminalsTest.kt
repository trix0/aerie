package app.aerie.ui

import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaitingTerminalsTest {
    private val here = ProjectId("p_here")
    private val there = ProjectId("p_there")
    private val a = TerminalId("t_a")
    private val b = TerminalId("t_b")
    private val c = TerminalId("t_c")
    private val order = listOf(a, b, c)
    private val other = WaitingTerminal(there, TerminalId("t_x"))

    @Test fun `from the canvas the first waiting terminal opens`() {
        assertEquals(WaitingTerminal(here, b), nextWaiting(null, here, order, setOf(b, c), listOf(other)))
    }

    @Test fun `from a terminal the next waiting one after it opens, never itself`() {
        assertEquals(WaitingTerminal(here, c), nextWaiting(b, here, order, setOf(a, b, c), emptyList()))
        assertNull(nextWaiting(b, here, order, setOf(b), emptyList()))
    }

    @Test fun `after the last one here come other projects, then the ones before`() {
        assertEquals(other, nextWaiting(c, here, order, setOf(a, c), listOf(other)))
        assertEquals(WaitingTerminal(here, a), nextWaiting(c, here, order, setOf(a, c), emptyList()))
    }

    @Test fun `with nothing waiting here, another project's terminal opens`() {
        assertEquals(other, nextWaiting(null, here, order, emptySet(), listOf(other)))
    }
}
