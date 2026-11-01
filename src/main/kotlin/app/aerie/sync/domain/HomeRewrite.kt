package app.aerie.sync.domain

/**
 * Moves paths from one computer's home folder to another's, so a restored project points at the same folder under the
 * new home (`C:\Users\ana\dev\app` becomes `/Users/ana/dev/app`). Every place the old home starts a path is rewritten,
 * also inside commands; the rest of that path gets the new computer's separators. Paths outside the home stay as they are.
 */
class HomeRewrite(private val from: Home, private val to: Home) {
    /** A home folder and the separator its computer uses ('\' on Windows, '/' elsewhere). */
    data class Home(val path: String, val separator: Char) {
        val trimmed: String get() = path.trimEnd('/', '\\')
        val ignoresCase: Boolean get() = separator == '\\'
    }

    val changesAnything: Boolean get() = from.trimmed != to.trimmed || from.separator != to.separator

    fun rewrite(text: String): String {
        val home = from.trimmed
        if (!changesAnything || home.isEmpty()) return text
        // A value that is one path (a repository, a working folder) may hold spaces: all of it is converted.
        if (text.startsWith(home, ignoreCase = from.ignoresCase) && text.none { it in "\"'`;|&<>\n" } &&
            (text.length == home.length || text[home.length] == '/' || text[home.length] == '\\')
        ) {
            return to.trimmed + text.substring(home.length).map { if (it == '/' || it == '\\') to.separator else it }.joinToString("")
        }
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val at = text.indexOf(home, i, ignoreCase = from.ignoresCase)
            if (at < 0) break
            val end = at + home.length
            // Only a whole folder name: "/Users/ana" must not match "/Users/anastasia".
            val wholeFolder = end == text.length || text[end] == '/' || text[end] == '\\' || !isPathChar(text[end])
            val startsPath = at == 0 || !isPathChar(text[at - 1])
            if (!wholeFolder || !startsPath) {
                out.append(text, i, end)
                i = end
                continue
            }
            out.append(text, i, at).append(to.trimmed)
            var j = end
            while (j < text.length && isPathChar(text[j])) {
                val c = text[j]
                out.append(if (c == '/' || c == '\\') to.separator else c)
                j++
            }
            i = j
        }
        out.append(text, i, text.length)
        return out.toString()
    }

    /** Rewrites every string (and map key) in a parsed JSON tree. */
    fun rewriteTree(value: Any?): Any? = when (value) {
        is String -> rewrite(value)
        is Map<*, *> -> value.entries.associate { (k, v) -> (k as? String)?.let(::rewrite) to rewriteTree(v) }
        is List<*> -> value.map(::rewriteTree)
        else -> value
    }

    // Spaces end a path: commands may hold several, and quoted paths with spaces keep their quotes around them.
    private fun isPathChar(c: Char) = !c.isWhitespace() && c !in "\"'`;|&<>(){}=,"
}
