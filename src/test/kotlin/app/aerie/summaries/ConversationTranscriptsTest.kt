package app.aerie.summaries

import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.application.ConversationTranscripts
import app.aerie.summaries.infrastructure.ClaudeTranscriptFiles
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ConversationTranscriptsTest {
    private fun prompt(uuid: String, text: String) = """{"type":"user","uuid":"$uuid","message":{"content":"$text"}}"""

    @Test fun `a conversation is read as it grows, only complete lines, and again from the start when replaced`() {
        val claude = Files.createTempDirectory("aerie-claude").toFile()
        try {
            val id = "0f1e2d3c-aaaa-bbbb-cccc-000000000001"
            val file = File(claude, "projects/C--work/$id.jsonl").apply { parentFile.mkdirs() }
            val transcripts = ConversationTranscripts(ClaudeTranscriptFiles(claude)) { t -> if (t.value == "t_1") id else null }
            val terminal = TerminalId("t_1")

            assertNull(transcripts.refresh(terminal)) // no file yet
            assertNull(transcripts.refresh(TerminalId("t_2"))) // no conversation at all

            file.writeText(prompt("u1", "one") + "\n" + """{"type":"user","uuid":"u2","mess""")
            assertEquals(listOf("one"), transcripts.refresh(terminal)!!.entries.map { it.text }) // the cut-off line waits

            val same = transcripts.refresh(terminal)
            assertSame(same, transcripts.refresh(terminal)) // nothing new: the same transcript

            file.writeText(prompt("u1", "one") + "\n" + prompt("u2", "two") + "\n" + prompt("u3", "three") + "\n")
            assertEquals(listOf("one", "two", "three"), transcripts.refresh(terminal)!!.entries.map { it.text })

            file.writeText(prompt("x1", "new") + "\n") // replaced by a shorter file (e.g. a restore)
            assertEquals(listOf("new"), transcripts.refresh(terminal)!!.entries.map { it.text })
        } finally {
            claude.deleteRecursively()
        }
    }
}
