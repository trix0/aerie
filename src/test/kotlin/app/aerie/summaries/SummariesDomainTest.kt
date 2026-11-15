package app.aerie.summaries

import app.aerie.summaries.domain.ClaudeTranscriptFormat
import app.aerie.summaries.domain.EntryFilter
import app.aerie.summaries.domain.EntryKind
import app.aerie.summaries.domain.Outlines
import app.aerie.summaries.domain.PointKind
import app.aerie.summaries.domain.Transcript
import app.aerie.summaries.domain.TranscriptQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SummariesDomainTest {
    private fun user(uuid: String, content: String, extra: String = "") =
        """{"type":"user","uuid":"$uuid","timestamp":"2026-11-15T10:00:00Z"$extra,"message":{"role":"user","content":$content}}"""

    private fun assistant(uuid: String, content: String) =
        """{"type":"assistant","uuid":"$uuid","timestamp":"2026-11-15T10:00:01Z","message":{"role":"assistant","content":$content}}"""

    private fun tool(id: String, name: String, input: String) = """[{"type":"tool_use","id":"$id","name":"$name","input":$input}]"""

    private fun result(id: String, text: String, error: Boolean = false) =
        """[{"type":"tool_result","tool_use_id":"$id","content":"$text","is_error":$error}]"""

    private fun transcript(vararg lines: String) = Transcript() + lines.flatMap { ClaudeTranscriptFormat.parseLine(it) }

    @Test fun `prompts, answers and tool calls are read, bookkeeping and Claude Code's own notes are not`() {
        val t = transcript(
            """{"type":"ai-title","title":"x"}""",
            """{"type":"permission-mode","mode":"default"}""",
            user("u1", "\"fix the rounding <system-reminder>secret</system-reminder> bug\""),
            assistant("a1", """[{"type":"thinking","thinking":"hm"},{"type":"text","text":"I'll look."}]"""),
            assistant("a2", tool("t1", "Edit", """{"file_path":"C:\\src\\Cart.kt","old_string":"a","new_string":"b"}""")),
            user("u2", result("t1", "ok")),
            user("u3", "\"<command-name>/model</command-name><command-args>opus</command-args>\""),
            user("u4", "\"<local-command-stdout>Set model</local-command-stdout>\""),
            user("u5", "\"hidden\"", extra = ""","isMeta":true"""),
            user("u6", "\"[Request interrupted by user]\""),
            user("u7", "\"<bash-input>git status</bash-input>\""),
            "not json at all",
            """{"type":"user","uuid":"u8","message":{"content":[{"type":"text","text":"cut short""",
        )
        val kinds = t.entries.map { it.kind to it.text }
        assertEquals(
            listOf(
                EntryKind.Prompt to "fix the rounding  bug",
                EntryKind.Answer to "I'll look.",
                EntryKind.ToolCall to "Edit C:\\src\\Cart.kt",
                EntryKind.Prompt to "/model opus",
                EntryKind.Interrupted to "Interrupted by the user",
                EntryKind.Prompt to "! git status",
            ),
            kinds,
        )
        val edit = t.entries[2]
        assertEquals("a2#0", edit.id)
        assertEquals("ok", edit.outcome?.text) // the result joined its call
        assertEquals(false, edit.outcome?.failed)
        assertEquals("a1#1", t.entries[1].id) // the block's place in its line
    }

    @Test fun `search matches all words in an entry's text, target or output, quoted phrases as written, narrowed by kind`() {
        val t = transcript(
            user("u1", "\"Fix the Checkout totals\""),
            assistant("a1", tool("b1", "Bash", """{"command":"gradlew test --tests Checkout"}""")),
            user("u2", result("b1", "2 tests FAILED", error = true)),
            assistant("a2", tool("e1", "Edit", """{"file_path":"/src/Checkout.kt"}""")),
        )
        fun hits(text: String, vararg filters: EntryFilter) =
            TranscriptQuery.parse(text, filters.toSet()).let { q -> t.entries.filter(q::matches).map { it.id } }
        assertEquals(listOf("u1#0", "a1#0", "a2#0"), hits("checkout"))
        assertEquals(listOf("a1#0"), hits("checkout failed")) // both words, the second in the output
        assertEquals(listOf("u1#0"), hits("\"checkout totals\""))
        assertEquals(emptyList(), hits("\"totals checkout\""))
        assertEquals(listOf("a1#0"), hits("checkout", EntryFilter.Commands))
        assertEquals(listOf("a1#0"), hits("", EntryFilter.Errors))
        assertEquals(listOf("a1#0", "a2#0"), hits("", EntryFilter.Commands, EntryFilter.Edits))
        assertEquals(emptyList(), hits("   "))
    }

    @Test fun `a result arriving in a later read still joins its call`() {
        val first = transcript(assistant("a1", tool("t1", "Bash", """{"command":"gradlew test\nmore"}""")))
        assertNull(first.entries.single().outcome)
        assertEquals("$ gradlew test", first.entries.single().text)
        val later = first + ClaudeTranscriptFormat.parseLine(user("u1", result("t1", "2 failed", error = true)))
        assertTrue(later.entries.single().outcome!!.failed)
    }

    @Test fun `the outline gives each prompt what was changed, run, asked and answered`() {
        val t = transcript(
            user("u1", "\"fix checkout\""),
            assistant("a1", tool("r1", "Read", """{"file_path":"/src/Cart.kt"}""")),
            assistant("a2", tool("e1", "Edit", """{"file_path":"/src/Cart.kt"}""")),
            assistant("a3", tool("r2", "Grep", """{"pattern":"total"}""")),
            assistant("a4", tool("e2", "Write", """{"file_path":"/src/CartTest.kt"}""")),
            assistant("a5", tool("b1", "Bash", """{"command":"gradlew test"}""")),
            user("u2", result("b1", "BUILD FAILED", error = true)),
            assistant("a6", tool("b2", "Bash", """{"command":"git add ."}""")),
            assistant("a7", tool("b3", "Bash", """{"command":"git commit -m x"}""")),
            assistant("a8", """[{"type":"text","text":"Fixed it.\nDetails…"}]"""),
            user("u3", "\"also tax?\""),
            assistant("a9", tool("q1", "AskUserQuestion", """{"questions":[{"question":"Round tax per line?"}]}""")),
            assistant("a10", """[{"type":"text","text":"Which one should I change?"}]"""),
        )
        val sections = Outlines.of(t)
        assertEquals(2, sections.size)
        assertEquals("fix checkout", sections[0].prompt?.text)
        assertEquals(
            listOf(
                PointKind.Changed to "Changed Cart.kt, CartTest.kt",
                PointKind.Failed to "Failed: gradlew test",
                PointKind.Ran to "Ran 2 commands: git add ., git commit -m x",
                PointKind.Answer to "Fixed it.",
            ),
            sections[0].points.map { it.kind to it.text },
        )
        assertEquals("a2#0", sections[0].points[0].anchor) // jumps to the first edit
        assertEquals(
            listOf(PointKind.Question to "Round tax per line?", PointKind.Question to "Which one should I change?"),
            sections[1].points.map { it.kind to it.text },
        )
    }
}
