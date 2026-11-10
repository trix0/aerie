package app.aerie.projects.domain

/**
 * Turns text in a project's terminals and notes into links, e.g. Jira keys: [detect] `INT-{number}` and [url]
 * `https://jira.example.com/browse/` make `INT-14074` a link to `https://jira.example.com/browse/INT-14074`.
 *
 * [detect] is either a simple pattern, where `{number}` stands for digits, `{word}` for letters, digits, `_` and `-`,
 * and everything else is literal; or a regular expression written between slashes, `/INT-\d+/`. A match counts only as
 * a whole word (`XINT-1` is not `INT-1`).
 *
 * In [url], `{match}` is replaced by the matched text (URL-encoded) wherever it is, e.g.
 * `https://jira.example.com/browse/{match}/select`; `{number}` and `{word}` by just the part the same placeholder matched
 * in [detect] (`#{number}` with `https://github.com/o/r/issues/{number}`), and `{1}`, `{2}`… by a regular expression's
 * groups. A url with none of them gets the match appended.
 */
data class LinkRule(val detect: String, val url: String) {
    private val regex: Regex? by lazy { toRegex(detect) }

    /** Whether [detect] can be used; [problem] says why not. */
    val problem: String?
        get() = when {
            detect.isBlank() -> "Say what to detect, e.g. INT-{number}."
            url.isBlank() -> "Say which link to open, e.g. https://jira.example.com/browse/"
            regex == null -> "“$detect” is not a valid regular expression."
            regex!!.matches("") -> "“$detect” also matches empty text."
            else -> null
        }

    /** Each match in [text]: where it is (character indexes) and the link it opens. */
    fun find(text: String): List<Pair<IntRange, String>> {
        val r = regex ?: return emptyList()
        if (problem != null) return emptyList()
        return r.findAll(text).filter { it.value.isNotEmpty() && isWholeWord(text, it.range) }.map { it.range to linkFor(it) }.toList()
    }

    /** The link [match] (text [detect] matches as a whole, e.g. `INT-14074`) opens. */
    fun linkFor(match: String): String = regex?.matchEntire(match)?.let(::linkFor) ?: fill(mapOf(MATCH to match))

    private fun linkFor(m: MatchResult): String {
        val parts = mutableMapOf(MATCH to m.value)
        val groups = m.groupValues.drop(1)
        if (isRegex(detect)) {
            groups.forEachIndexed { i, v -> parts["{${i + 1}}"] = v }
        } else {
            placeholdersIn(detect).zip(groups).forEach { (name, v) -> parts.putIfAbsent(name, v) }
        }
        return fill(parts)
    }

    private fun fill(parts: Map<String, String>): String {
        val template = url.trim()
        if (PLACEHOLDER.findAll(template).none { it.value in parts }) return template + encode(parts.getValue(MATCH))
        return PLACEHOLDER.replace(template) { p -> parts[p.value]?.let(::encode) ?: p.value }
    }

    private fun encode(s: String) = java.net.URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20")

    private fun isWholeWord(text: String, range: IntRange): Boolean {
        val before = text.getOrNull(range.first - 1)
        val after = text.getOrNull(range.last + 1)
        return (before == null || !isWordChar(before)) && (after == null || !isWordChar(after))
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    companion object {
        private const val MATCH = "{match}"
        private val PLACEHOLDER = Regex("""\{(match|number|word|\d)\}""")
        private val SIMPLE_PLACEHOLDER = Regex("""\{(number|word)\}""")

        private fun isRegex(detect: String) = detect.trim().let { it.length > 2 && it.startsWith("/") && it.endsWith("/") }

        /** The `{number}` and `{word}` placeholders of a simple pattern, in order. */
        private fun placeholdersIn(detect: String) = SIMPLE_PLACEHOLDER.findAll(detect).map { it.value }.toList()

        fun toRegex(detect: String): Regex? {
            val d = detect.trim()
            if (isRegex(d)) return runCatching { Regex(d.substring(1, d.length - 1)) }.getOrNull()
            if (d.isEmpty()) return null
            val pattern = StringBuilder()
            var i = 0
            while (i < d.length) {
                when {
                    d.startsWith("{number}", i) -> { pattern.append("(\\d+)"); i += "{number}".length }
                    d.startsWith("{word}", i) -> { pattern.append("([\\w-]+)"); i += "{word}".length }
                    else -> { pattern.append(Regex.escape(d[i].toString())); i++ }
                }
            }
            return Regex(pattern.toString())
        }
    }
}
