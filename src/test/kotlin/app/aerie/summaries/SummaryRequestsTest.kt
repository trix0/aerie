package app.aerie.summaries

import app.aerie.summaries.domain.EntryKind
import app.aerie.summaries.domain.Summary
import app.aerie.summaries.domain.SummaryPoint
import app.aerie.summaries.domain.SummaryRequests
import app.aerie.summaries.domain.ToolOutcome
import app.aerie.summaries.domain.Transcript
import app.aerie.summaries.domain.TranscriptEntry
import app.aerie.summaries.domain.TranscriptItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SummaryRequestsTest {
    private val entries = listOf(
        TranscriptEntry("u1#0", EntryKind.Prompt, "fix checkout"),
        TranscriptEntry("a1#0", EntryKind.ToolCall, "Edit Cart.kt", "Edit", "/src/Cart.kt", outcome = ToolOutcome("ok", false)),
        TranscriptEntry("a2#0", EntryKind.ToolCall, "$ gradlew test", "Bash", "gradlew test", outcome = ToolOutcome("1 failed", true)),
        TranscriptEntry("a3#0", EntryKind.Answer, "Fixed."),
    )

    @Test fun `the request labels entries and previous points, and the answer's labels become entry ids`() {
        val previous = Summary(listOf(SummaryPoint("Earlier: set up the project", listOf("x1#0", "x2#0"))), coveredUpTo = "x2#0")
        val request = SummaryRequests.request(previous, entries)
        assertTrue("[P1] Earlier: set up the project" in request.prompt)
        assertTrue("[e2] Tool Edit: /src/Cart.kt → ok" in request.prompt)
        assertTrue("[e3] Tool Bash: gradlew test → FAILED: 1 failed" in request.prompt)
        val answer = """{"points":[
            {"text":"Set up the project, then asked to fix checkout","entries":["e1"],"previous":["P1"]},
            {"text":"Tests fail after the edit","entries":["e2","e3","e99"],"previous":[]},
            {"text":"Made up","entries":["e42"],"previous":["P7"]},
            {"text":"  ","entries":["e1"],"previous":[]}
        ]}"""
        val summary = SummaryRequests.read(answer, request, keep = true, now = 5L)!!
        assertEquals(
            listOf(
                SummaryPoint("Set up the project, then asked to fix checkout", listOf("x1#0", "x2#0", "u1#0")),
                SummaryPoint("Tests fail after the edit", listOf("a1#0", "a2#0")),
            ),
            summary.points, // unknown labels dropped, a point citing nothing known dropped, an empty one too
        )
        assertEquals("a3#0", summary.coveredUpTo)
        assertTrue(summary.keep)
        assertNull(SummaryRequests.read("not json", request, keep = false, now = 0L))
    }

    @Test fun `a summary about a subject asks Claude about it, keeps it, and a new subject starts over`() {
        val request = SummaryRequests.request(null, entries, focus = "why\ncheckout fails")
        assertTrue(request.prompt.startsWith("Developer's question: why checkout fails\n\n"))
        assertEquals(SummaryRequests.FOCUSED_PROMPT, SummaryRequests.systemPrompt("why checkout fails"))
        assertEquals(SummaryRequests.SYSTEM_PROMPT, SummaryRequests.systemPrompt(null))
        assertTrue("Developer's question" !in SummaryRequests.request(null, entries).prompt)
        val summary = SummaryRequests.read("""{"points":[]}""", request, keep = true, now = 1L, focus = "why checkout fails")!!
        assertEquals("why checkout fails", summary.focus)
        assertEquals("a3#0", summary.coveredUpTo) // nothing about it yet, but these entries were read
        assertEquals(Summary(keep = true, focus = "how sync works"), summary.refocused("  how sync works "))
        assertNull(summary.refocused(" ").focus)
    }

    @Test fun `only entries after the covered one are new, and a conversation rewritten under it starts over`() {
        val t = Transcript() + entries.map { TranscriptItem.Entry(it) }
        assertEquals(listOf("a2#0", "a3#0"), Summary(coveredUpTo = "a1#0").newEntries(t).map { it.id })
        assertEquals(4, Summary().newEntries(t).size)
        assertEquals(4, Summary(coveredUpTo = "gone#0").newEntries(t).size)
        assertEquals(emptyList(), Summary(coveredUpTo = "a3#0").newEntries(t))
    }

    @Test fun `a long conversation is sent in parts, oldest first`() {
        val many = (1..50).map { TranscriptEntry("e$it", EntryKind.Answer, "x".repeat(100)) }
        val parts = SummaryRequests.parts(many, maxChars = 1_000)
        assertTrue(parts.size > 1)
        assertEquals(many, parts.flatten())
    }
}
