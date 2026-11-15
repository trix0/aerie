package app.aerie.sync.domain

/**
 * Moves paths from one computer's folders to another's, so a restored project points at the same folder under the
 * new home (`C:\Users\ana\dev\app` becomes `/Users/ana/dev/app`). Aerie's own app-data folder moves to the other
 * computer's app-data folder first (`~/Library/Application Support/Aerie` on macOS is `%APPDATA%\Aerie` on Windows,
 * not a folder under the Windows home). Every place such a folder starts a path is rewritten, also inside commands; the
 * rest of that path gets the new computer's separators. Paths outside them stay as they are.
 */
class HomeRewrite(private val from: Home, private val to: Home) {
    /**
     * A home folder and the separator its computer uses ('\' on Windows, '/' elsewhere), and Aerie's app-data folder
     * there ([appData]; null: the usual one for that system, see [aerieFolder]).
     */
    data class Home(val path: String, val separator: Char, val appData: String? = null) {
        val trimmed: String get() = path.trimEnd('/', '\\')
        val ignoresCase: Boolean get() = separator == '\\'

        /** Aerie's app-data folder: [appData], else where Aerie keeps it on that system by default. */
        val aerieFolder: String
            get() = appData?.trimEnd('/', '\\')
                ?: if (separator == '\\') "$trimmed\\AppData\\Roaming\\Aerie" else "$trimmed/Library/Application Support/Aerie"
    }

    /** Old folder → new folder, the longer (more specific) first. */
    private val moves: List<Pair<String, String>> =
        listOf(from.aerieFolder to to.aerieFolder, from.trimmed to to.trimmed)
            .filter { it.first.isNotEmpty() }
            .sortedByDescending { it.first.length }

    val changesAnything: Boolean get() = from.trimmed != to.trimmed || from.separator != to.separator || from.aerieFolder != to.aerieFolder

    fun rewrite(text: String): String {
        if (!changesAnything || moves.isEmpty()) return text
        // A value that is one path (a repository, a working folder) may hold spaces: all of it is converted.
        if (text.none { it in "\"'`;|&<>\n" }) {
            for ((old, new) in moves) {
                if (text.startsWith(old, ignoreCase = from.ignoresCase) && endsFolder(text, old.length)) {
                    return new + text.substring(old.length).map { if (it == '/' || it == '\\') to.separator else it }.joinToString("")
                }
            }
        }
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            // The earliest place one of the folders starts; at equal places the longer one.
            val (at, move) = moves.mapNotNull { m -> text.indexOf(m.first, i, ignoreCase = from.ignoresCase).takeIf { it >= 0 }?.let { it to m } }
                .minWithOrNull(compareBy<Pair<Int, Pair<String, String>>> { it.first }.thenByDescending { it.second.first.length })
                ?: break
            val end = at + move.first.length
            // Only a whole folder name: "/Users/ana" must not match "/Users/anastasia".
            val startsPath = at == 0 || !isPathChar(text[at - 1])
            if (!endsFolder(text, end) || !startsPath) {
                out.append(text, i, at + 1)
                i = at + 1
                continue
            }
            out.append(text, i, at).append(move.second)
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

    private fun endsFolder(text: String, end: Int) =
        end == text.length || text[end] == '/' || text[end] == '\\' || !isPathChar(text[end])

    // Spaces end a path: commands may hold several, and quoted paths with spaces keep their quotes around them.
    private fun isPathChar(c: Char) = !c.isWhitespace() && c !in "\"'`;|&<>(){}=,"
}
