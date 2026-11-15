package app.aerie.summaries.application

import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.domain.ClaudeTranscriptFormat
import app.aerie.summaries.domain.Transcript

/** Port: the conversation files an agent writes, read from a byte offset on. */
interface TranscriptFiles {
    /** New complete lines of conversation [conversationId] from byte [from] on, or null when it has no file here. */
    fun read(conversationId: String, from: Long): Chunk?

    /**
     * [lines] read, and the offset to read from next time. [restarted]: the file is shorter than [from] was (it was
     * replaced, e.g. by a restore), so the lines are from its start and the transcript is made again.
     */
    class Chunk(val lines: List<String>, val next: Long, val restarted: Boolean = false)
}

/**
 * The transcripts of the terminals' agent conversations, kept in memory and brought up to date by [refresh]: only the
 * lines written since the last read are read. [conversationOf] tells which conversation a terminal holds (null:
 * none, e.g. a plain shell).
 */
class ConversationTranscripts(
    private val files: TranscriptFiles,
    private val conversationOf: (TerminalId) -> String?,
) {
    private class Kept(val transcript: Transcript, val offset: Long)

    private val kept = HashMap<String, Kept>()

    /** Terminal [terminal]'s transcript, up to date; null when it has no conversation on this computer. */
    @Synchronized
    fun refresh(terminal: TerminalId): Transcript? {
        val id = conversationOf(terminal) ?: return null
        val before = kept[id]
        val chunk = files.read(id, before?.offset ?: 0) ?: return null.also { kept.remove(id) }
        val base = if (before == null || chunk.restarted) Transcript() else before.transcript
        if (chunk.lines.isEmpty() && before != null && !chunk.restarted) return before.transcript
        val transcript = base + chunk.lines.flatMap(ClaudeTranscriptFormat::parseLine)
        kept[id] = Kept(transcript, chunk.next)
        return transcript
    }
}
