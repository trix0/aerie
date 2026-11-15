package app.aerie.summaries.domain

/** What an outline point tells. */
enum class PointKind { Prompt, Question, Changed, Ran, Failed, Answer, Interrupted }

/** One point of an outline: what happened, and the entry it points at ([anchor]), where a click jumps. */
data class OutlinePoint(val kind: PointKind, val text: String, val anchor: String)

/** What happened after one prompt ([prompt] null: before the first one). */
data class OutlineSection(val prompt: OutlinePoint?, val points: List<OutlinePoint>)

/**
 * The outline of a conversation, made without AI: for each prompt, the questions the agent asked, the files it
 * changed (one point for edits that follow each other), the commands it ran (failed ones on their own, the others
 * grouped), tools that failed, and its last answer. Reading and searching (Read, Grep…) is left out: it is how the
 * agent finds its way, not what it did.
 */
object Outlines {
    fun of(transcript: Transcript): List<OutlineSection> {
        val sections = ArrayList<OutlineSection>()
        var prompt: OutlinePoint? = null
        var entries = ArrayList<TranscriptEntry>()
        fun close() {
            val points = points(entries)
            if (prompt != null || points.isNotEmpty()) sections += OutlineSection(prompt, points)
        }
        for (entry in transcript.entries) {
            if (entry.subAgent) continue
            if (entry.kind == EntryKind.Prompt) {
                close()
                prompt = OutlinePoint(PointKind.Prompt, firstLine(entry.text, 160), entry.id)
                entries = ArrayList()
            } else {
                entries += entry
            }
        }
        close()
        return sections
    }

    private fun points(entries: List<TranscriptEntry>): List<OutlinePoint> {
        val points = ArrayList<OutlinePoint>()
        var i = 0
        while (i < entries.size) {
            val e = entries[i]
            when {
                e.kind == EntryKind.Question -> points += OutlinePoint(PointKind.Question, firstLine(e.text, 160), e.id)
                e.kind == EntryKind.Interrupted -> points += OutlinePoint(PointKind.Interrupted, e.text, e.id)
                e.edits -> {
                    // Edits that follow each other (reads and searches between them do not break the run).
                    val files = LinkedHashSet<String>()
                    var j = i
                    while (j < entries.size && (entries[j].edits || entries[j].kind == EntryKind.ToolCall && entries[j].tool in QUIET)) {
                        if (entries[j].edits) entries[j].target?.let { files += fileName(it) }
                        j++
                    }
                    val shown = files.take(3).joinToString(", ") + if (files.size > 3) " and ${files.size - 3} more" else ""
                    points += OutlinePoint(PointKind.Changed, "Changed " + shown.ifEmpty { "files" }, e.id)
                    i = j
                    continue
                }
                e.runs && e.outcome?.failed == true -> points += OutlinePoint(PointKind.Failed, "Failed: " + command(e), e.id)
                e.runs -> {
                    // Commands that follow each other and did not fail: one point.
                    var j = i
                    val commands = ArrayList<String>()
                    while (j < entries.size && entries[j].runs && entries[j].outcome?.failed != true) {
                        commands += command(entries[j])
                        j++
                    }
                    points += OutlinePoint(
                        PointKind.Ran,
                        if (commands.size == 1) "Ran " + commands[0] else "Ran ${commands.size} commands: " + commands.take(2).joinToString(", ") + if (commands.size > 2) ", …" else "",
                        e.id,
                    )
                    i = j
                    continue
                }
                e.kind == EntryKind.ToolCall && e.outcome?.failed == true && e.tool !in QUIET ->
                    points += OutlinePoint(PointKind.Failed, "${e.tool} failed: " + firstLine(e.outcome.text, 100), e.id)
            }
            i++
        }
        // The agent's last words in this part: its answer, or a question in plain text.
        entries.lastOrNull { it.kind == EntryKind.Answer }?.let { last ->
            val text = firstLine(last.text, 200)
            points += OutlinePoint(if (last.text.trimEnd().endsWith("?")) PointKind.Question else PointKind.Answer, text, last.id)
        }
        return points
    }

    private fun command(e: TranscriptEntry) = firstLine(e.target.orEmpty(), 60).ifEmpty { e.text }

    private fun fileName(path: String) = path.substringAfterLast('/').substringAfterLast('\\')

    /** The first non-empty line of [text], cut to [max] characters. */
    internal fun firstLine(text: String, max: Int): String {
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        return if (line.length > max) line.take(max - 1).trimEnd() + "…" else line
    }

    /** Tools that only look around. */
    private val QUIET = setOf("Read", "Grep", "Glob", "LS", "TodoWrite", "WebSearch", "WebFetch", "ToolSearch")
}
