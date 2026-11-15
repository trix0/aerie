package app.aerie.summaries.application

import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.domain.TranscriptEntry
import app.aerie.summaries.domain.TranscriptQuery

/**
 * Use case: search the conversations of several terminals (a workspace, a project's, every project's) for [query].
 * Reads the files (only what is new since the last read), so call it off the UI thread.
 */
class SearchConversations(private val transcripts: ConversationTranscripts) {
    /** A terminal to search, with how to show it ([title], and the [project] it is in, by name). */
    data class Target(val terminal: TerminalId, val title: String, val project: String)

    data class Hit(val target: Target, val entry: TranscriptEntry)

    /** The hits (at most [limit]) and how many there are in all. */
    class Found(val hits: List<Hit>, val total: Int)

    operator fun invoke(targets: List<Target>, query: TranscriptQuery, limit: Int = 200): Found {
        if (query.isEmpty) return Found(emptyList(), 0)
        val hits = ArrayList<Hit>()
        var total = 0
        for (target in targets) {
            val transcript = transcripts.refresh(target.terminal) ?: continue
            for (entry in transcript.entries) {
                if (entry.subAgent || !query.matches(entry)) continue
                total++
                if (hits.size < limit) hits += Hit(target, entry)
            }
        }
        return Found(hits, total)
    }
}
