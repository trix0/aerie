package app.tasker.monitoring

import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusStabilizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatusStabilizerTest {
    @Test fun `a new status must hold before it shows`() {
        val s = StatusStabilizer(holdMillis = 1_000)
        s.offer(SessionStatus.Starting, 0)
        s.offer(SessionStatus.Working, 10)
        assertFalse(s.offer(SessionStatus.Idle, 100).changed)
        assertEquals(SessionStatus.Working, s.offer(SessionStatus.Idle, 900).info.status)
        val r = s.offer(SessionStatus.Idle, 1_150)
        assertTrue(r.changed)
        assertEquals(SessionStatus.Working, r.previous)
    }

    @Test fun `leaving needs input and exiting are immediate`() {
        val s = StatusStabilizer(holdMillis = 1_000)
        s.offer(SessionStatus.NeedsInput, 0)
        assertTrue(s.offer(SessionStatus.Working, 10).changed)
        assertTrue(s.offer(SessionStatus.Exited, 20).changed)
    }
}
