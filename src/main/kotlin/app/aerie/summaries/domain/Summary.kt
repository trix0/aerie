package app.aerie.summaries.domain

import app.aerie.shared.json.MiniJson

/** One point of a summary Claude wrote, citing the conversation entries it comes from (a click jumps to the first). */
data class SummaryPoint(val text: String, val entries: List<String>)

/**
 * A conversation's summary written by Claude: [points] in order, up to entry [coveredUpTo] (later entries are not
 * in it yet), made at [madeAtMillis]. [focus]: what the user wants to know from the conversation (e.g. "how sync
 * works"); the summary is about that subject only. Null: what the agent was asked, did and left open. [keep]: the
 * user asked for it to be kept up to date even while not shown.
 */
data class Summary(
    val points: List<SummaryPoint> = emptyList(),
    val coveredUpTo: String? = null,
    val madeAtMillis: Long? = null,
    val keep: Boolean = false,
    val focus: String? = null,
) {
    /** This summary started over about [focus] (blank: no focus): nothing covered yet, [keep] stays. */
    fun refocused(focus: String?): Summary = Summary(keep = keep, focus = focus?.trim()?.takeIf { it.isNotEmpty() })

    /** The entries of [transcript] this summary does not cover yet (sub-agents' left out). */
    fun newEntries(transcript: Transcript): List<TranscriptEntry> {
        val entries = transcript.entries.filter { !it.subAgent }
        val from = coveredUpTo?.let { id -> entries.indexOfFirst { it.id == id } } ?: -1
        // The covered entry is gone (a rewritten conversation): start over.
        return if (coveredUpTo != null && from < 0) entries else entries.drop(from + 1)
    }
}

/**
 * The request to the summarizer and the reading of its answer. Entries are shown in a short form with labels
 * (e1, e2…) instead of their long ids, and the previous summary's points as P1, P2…; the answer is the whole updated
 * summary, each point citing entry labels and/or the previous points it continues. Labels are turned back into ids,
 * and a point citing nothing known is dropped: every point can be clicked.
 */
object SummaryRequests {
    /** The system prompt for a summary about [focus] (see [Summary.focus]), or of the whole session without one. */
    fun systemPrompt(focus: String?): String = if (focus == null) SYSTEM_PROMPT else FOCUSED_PROMPT

    const val SYSTEM_PROMPT =
        "You keep a running summary of a coding agent's session for the developer who started it. You get the previous " +
            "summary (points P1, P2…, possibly none) and the session's new entries (e1, e2…). Return the whole updated " +
            "summary: at most 12 points, oldest first, each one short sentence in plain words saying what was asked, " +
            "decided, changed, found, or is still open (questions waiting for the developer, failing tests). Merge and " +
            "drop points so it stays short. Every point cites the entries it comes from (entries) and/or the previous " +
            "points it continues (previous). Do not invent anything that is not in the entries."

    const val FOCUSED_PROMPT =
        "A developer had a long conversation with a coding agent and wants to know one thing from it, given as the " +
            "developer's question. You get the summary written so far about that subject (points P1, P2…, possibly none) and " +
            "the conversation's new entries (e1, e2…). Return the whole updated summary of what the conversation says about " +
            "the developer's question, and only that: how things work, what was explained, decided or changed about it, and " +
            "what is still open or unclear. Leave out everything unrelated to the question. Write it so the developer " +
            "understands the subject without reading the conversation: at most 12 points, in the order that explains it best, " +
            "each one to three sentences in plain words; where the agent corrected itself, keep only what turned out true. " +
            "Every point cites the entries it comes from (entries) and/or the previous points it continues (previous). If " +
            "nothing so far is about the question, return no points. Do not invent anything that is not in the entries."

    /** The JSON Schema the answer must follow. */
    const val SCHEMA =
        """{"type":"object","properties":{"points":{"type":"array","items":{"type":"object","properties":{"text":{"type":"string"},"entries":{"type":"array","items":{"type":"string"}},"previous":{"type":"array","items":{"type":"string"}}},"required":["text","entries","previous"]}}},"required":["points"]}"""

    /** A request: [prompt] for the summarizer, and how to read its labels back. */
    class Request(val prompt: String, val entryLabels: Map<String, String>, val previous: Map<String, List<String>>, val lastEntry: String)

    /** Requests for [entries], in parts of at most [maxChars] (a long conversation is summarized oldest part first). */
    fun parts(entries: List<TranscriptEntry>, maxChars: Int = 60_000): List<List<TranscriptEntry>> {
        val parts = ArrayList<List<TranscriptEntry>>()
        var part = ArrayList<TranscriptEntry>()
        var size = 0
        for (e in entries) {
            val line = line("e0", e).length
            if (part.isNotEmpty() && size + line > maxChars) {
                parts += part
                part = ArrayList()
                size = 0
            }
            part += e
            size += line
        }
        if (part.isNotEmpty()) parts += part
        return parts
    }

    fun request(previous: Summary?, entries: List<TranscriptEntry>, focus: String? = null): Request {
        val labels = LinkedHashMap<String, String>()
        val points = LinkedHashMap<String, List<String>>()
        val prompt = buildString {
            focus?.let { append("Developer's question: ").append(it.replace('\n', ' ')).append("\n\n") }
            append("Previous summary:\n")
            if (previous == null || previous.points.isEmpty()) append("(none)\n")
            previous?.points?.forEachIndexed { i, p ->
                val label = "P${i + 1}"
                points[label] = p.entries
                append("[").append(label).append("] ").append(p.text).append('\n')
            }
            append("\nNew entries:\n")
            entries.forEachIndexed { i, e ->
                val label = "e${i + 1}"
                labels[label] = e.id
                append(line(label, e)).append('\n')
            }
        }
        return Request(prompt, labels, points, entries.last().id)
    }

    /** The updated summary from the summarizer's [answer] (its JSON), or null when it cannot be read. */
    fun read(answer: String, request: Request, keep: Boolean, now: Long, focus: String? = null): Summary? {
        val root = runCatching { MiniJson.parse(answer) }.getOrNull() as? Map<*, *> ?: return null
        val list = root["points"] as? List<*> ?: return null
        val points = list.mapNotNull { raw ->
            val p = raw as? Map<*, *> ?: return@mapNotNull null
            val text = (p["text"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val cited = LinkedHashSet<String>()
            (p["previous"] as? List<*>).orEmpty().forEach { label -> request.previous[label as? String]?.let(cited::addAll) }
            (p["entries"] as? List<*>).orEmpty().forEach { label -> request.entryLabels[label as? String]?.let(cited::add) }
            if (cited.isEmpty()) null else SummaryPoint(text, cited.toList())
        }
        return Summary(points, request.lastEntry, now, keep, focus)
    }

    /** An entry in the short form the summarizer reads. */
    private fun line(label: String, e: TranscriptEntry): String {
        val body = when (e.kind) {
            EntryKind.Prompt -> "Developer: " + cut(e.text, 1500)
            EntryKind.Answer -> "Agent: " + cut(e.text, 1500)
            EntryKind.Question -> "Agent asks: " + cut(e.text, 600) + (e.outcome?.let { " → answered: " + cut(it.text, 300) } ?: "")
            EntryKind.Interrupted -> "Developer interrupted the agent"
            EntryKind.ToolCall -> buildString {
                append("Tool ").append(e.tool).append(": ").append(cut(e.target ?: e.text, 300))
                e.outcome?.let { o -> append(if (o.failed) " → FAILED: " else " → ").append(cut(o.text, if (o.failed) 400 else 160)) }
            }
        }
        return "[$label] " + body.replace('\n', ' ')
    }

    private fun cut(text: String, max: Int) = if (text.length > max) text.take(max) + "…" else text
}
