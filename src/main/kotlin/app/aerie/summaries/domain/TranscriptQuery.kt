package app.aerie.summaries.domain

/** Kinds of entries a search can be narrowed to. */
enum class EntryFilter(val label: String) {
    Prompts("Prompts"), Agent("Agent"), Edits("Edits"), Commands("Commands"), Errors("Errors");

    fun matches(entry: TranscriptEntry): Boolean = when (this) {
        Prompts -> entry.kind == EntryKind.Prompt
        Agent -> entry.kind == EntryKind.Answer || entry.kind == EntryKind.Question
        Edits -> entry.edits
        Commands -> entry.runs
        Errors -> entry.outcome?.failed == true
    }
}

/**
 * A search in a conversation: words that must all appear in an entry (ignoring case), "quoted phrases" that must
 * appear as written, and [filters] (none: every kind). An entry is searched in its text, its tool's target and its
 * output. An empty query with no filters matches nothing (nothing is being searched).
 */
data class TranscriptQuery(val words: List<String>, val filters: Set<EntryFilter> = emptySet()) {
    val isEmpty: Boolean get() = words.isEmpty() && filters.isEmpty()

    fun matches(entry: TranscriptEntry): Boolean {
        if (isEmpty) return false
        if (filters.isNotEmpty() && filters.none { it.matches(entry) }) return false
        if (words.isEmpty()) return true
        val haystack = buildString {
            append(entry.text).append('\n')
            entry.target?.let { append(it).append('\n') }
            entry.outcome?.let { append(it.text) }
        }
        return words.all { haystack.contains(it, ignoreCase = true) }
    }

    companion object {
        fun parse(text: String, filters: Set<EntryFilter> = emptySet()): TranscriptQuery {
            val words = ArrayList<String>()
            var rest = text
            Regex("\"([^\"]+)\"").findAll(text).forEach { m ->
                m.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let(words::add)
                rest = rest.replace(m.value, " ")
            }
            rest.split(' ', '\t', '\n').map { it.trim('"') }.filter { it.isNotEmpty() }.forEach(words::add)
            return TranscriptQuery(words, filters)
        }
    }
}
