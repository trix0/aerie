package app.tasker.monitoring

import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatusSummaryTest {
    @Test fun `needs input wins over everything`() {
        val s = StatusSummary.of(listOf(SessionStatus.Working, SessionStatus.NeedsInput, SessionStatus.Error, SessionStatus.NeedsInput))
        assertEquals("2 need input", s.text)
        assertEquals(SessionStatus.NeedsInput, s.headline)
    }

    @Test fun `singular wording`() {
        assertEquals("1 needs input", StatusSummary.of(listOf(SessionStatus.NeedsInput)).text)
        assertEquals("1 error", StatusSummary.of(listOf(SessionStatus.Error, SessionStatus.Idle)).text)
    }

    @Test fun `starting counts as working`() =
        assertEquals("2 working", StatusSummary.of(listOf(SessionStatus.Starting, SessionStatus.Working, null)).text)

    @Test fun `idle and empty groups`() {
        assertEquals("Idle", StatusSummary.of(listOf(SessionStatus.Idle, SessionStatus.Exited, null)).text)
        val empty = StatusSummary.of(emptyList())
        assertEquals("Empty", empty.text)
        assertNull(empty.headline)
    }
}
