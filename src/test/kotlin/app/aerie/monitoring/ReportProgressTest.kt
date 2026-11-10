package app.aerie.monitoring

import app.aerie.monitoring.application.ReportProgress
import app.aerie.monitoring.domain.Progress
import app.aerie.shared.kernel.TerminalId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReportProgressTest {
    private val id = TerminalId("w1")

    @Test fun `an agent reports how far it is, and total 0 clears it`() {
        val report = ReportProgress()
        assertIs<ReportProgress.Result.Reported>(report(id, 0, 7, "Reading the code"))
        assertEquals(Progress(0, 7, "Reading the code"), report.progress.value[id])
        report(id, 3, 7, "Writing\ntests ")
        assertEquals(Progress(3, 7, "Writing tests"), report.progress.value[id], "one line, trimmed")
        assertEquals("3/7", report.progress.value[id]!!.label)
        assertIs<ReportProgress.Result.Cleared>(report(id, 0, 0))
        assertNull(report.progress.value[id])
    }

    @Test fun `impossible counts are refused and keep the last progress`() {
        val report = ReportProgress()
        report(id, 2, 5)
        assertIs<ReportProgress.Result.Refused>(report(id, 6, 5))
        assertIs<ReportProgress.Result.Refused>(report(id, -1, 5))
        assertIs<ReportProgress.Result.Refused>(report(id, 0, 1000))
        assertEquals(Progress(2, 5), report.progress.value[id])
    }

    @Test fun `all steps done is finished`() {
        assertTrue(Progress(4, 4).finished)
        assertEquals(1f, Progress(4, 4).fraction)
        assertEquals(Progress.MAX_STEP_LENGTH, Progress.of(1, 2, "x".repeat(500)).first!!.step.length)
    }
}
