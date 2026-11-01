package app.aerie.projects.domain

/**
 * Turns text in a project's terminals into links, e.g. Jira keys: [detect] `INT-{number}` and [url]
 * `https://jira.example.com/browse/` make `INT-14074` a link to `https://jira.example.com/browse/INT-14074`.
 *
 * [detect] is either a simple pattern, where `{number}` stands for digits, `{word}` for letters, digits, `_` and `-`,
 * and everything else is literal; or a regular expression written between slashes, `/INT-\d+/`. A match counts only as
 * a whole word (`XINT-1` is not `INT-1`). In [url], `{match}` is replaced by the matched text (URL-encoded); a url
 * without `{match}` gets it appended.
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
        return r.findAll(text).filter { it.value.isNotEmpty() && isWholeWord(text, it.range) }.map { it.range to linkFor(it.value) }.toList()
    }

    fun linkFor(match: String): String {
        val encoded = java.net.URLEncoder.encode(match, Charsets.UTF_8).replace("+", "%20")
        val template = url.trim()
        return if ("{match}" in template) template.replace("{match}", encoded) else template + encoded
    }

    private fun isWholeWord(text: String, range: IntRange): Boolean {
        val before = text.getOrNull(range.first - 1)
        val after = text.getOrNull(range.last + 1)
        return (before == null || !isWordChar(before)) && (after == null || !isWordChar(after))
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    companion object {
        fun toRegex(detect: String): Regex? {
            val d = detect.trim()
            if (d.length > 2 && d.startsWith("/") && d.endsWith("/")) return runCatching { Regex(d.substring(1, d.length - 1)) }.getOrNull()
            if (d.isEmpty()) return null
            val pattern = StringBuilder()
            var i = 0
            while (i < d.length) {
                when {
                    d.startsWith("{number}", i) -> { pattern.append("\\d+"); i += "{number}".length }
                    d.startsWith("{word}", i) -> { pattern.append("[\\w-]+"); i += "{word}".length }
                    else -> { pattern.append(Regex.escape(d[i].toString())); i++ }
                }
            }
            return Regex(pattern.toString())
        }
    }
}
