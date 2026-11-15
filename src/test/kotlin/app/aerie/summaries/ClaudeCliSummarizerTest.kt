package app.aerie.summaries

import app.aerie.summaries.domain.EntryKind
import app.aerie.summaries.domain.SummaryRequests
import app.aerie.summaries.domain.ToolOutcome
import app.aerie.summaries.domain.TranscriptEntry
import app.aerie.summaries.infrastructure.ClaudeCliSummarizer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClaudeCliSummarizerTest {
    @Test fun `arguments are quoted the way Windows programs read them`() {
        assertEquals("\"\"", ClaudeCliSummarizer.windowsQuoted(""))
        assertEquals("\"a b\"", ClaudeCliSummarizer.windowsQuoted("a b"))
        assertEquals("\"{\\\"t\\\":1}\"", ClaudeCliSummarizer.windowsQuoted("{\"t\":1}"))
        assertEquals("\"C:\\dir\\\\\"", ClaudeCliSummarizer.windowsQuoted("C:\\dir\\"))
        assertEquals("\"a\\\\\\\"b\"", ClaudeCliSummarizer.windowsQuoted("a\\\"b"))
    }

    /** A real call to the user's Claude Code (uses their subscription): only with AERIE_SUMMARIZER_TEST set. */
    @Test fun `a real summary comes back with points citing the entries`() {
        if (System.getenv("AERIE_SUMMARIZER_TEST") == null) return
        val entries = listOf(
            TranscriptEntry("u1#0", EntryKind.Prompt, "fix the rounding bug in checkout"),
            TranscriptEntry("a1#0", EntryKind.ToolCall, "Edit Cart.kt", "Edit", "/src/Cart.kt", outcome = ToolOutcome("ok", false)),
            TranscriptEntry("a2#0", EntryKind.ToolCall, "$ gradlew test", "Bash", "gradlew test", outcome = ToolOutcome("BUILD SUCCESSFUL", false)),
            TranscriptEntry("a3#0", EntryKind.Answer, "Fixed: totals round once at the end; tests pass."),
        )
        val request = SummaryRequests.request(null, entries)
        val work = Files.createTempDirectory("aerie-summarizer").toFile()
        val answer = ClaudeCliSummarizer(work).summarize(SummaryRequests.SYSTEM_PROMPT, request.prompt, SummaryRequests.SCHEMA, null)
        val summary = SummaryRequests.read(answer, request, keep = false, now = 0L)!!
        println("SUMMARY " + summary.points)
        assertTrue(summary.points.isNotEmpty())
        assertTrue(summary.points.all { p -> p.entries.all { it in entries.map(TranscriptEntry::id) } })
        work.deleteRecursively()
    }
}
