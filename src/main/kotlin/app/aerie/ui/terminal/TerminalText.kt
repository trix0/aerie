package app.aerie.ui.terminal

/**
 * The word at [column] of a terminal line, as a column range: what a double-click selects. Paths, URLs and branch
 * names count as one word (`/`, `.`, `-`, `:` and the like belong to it); spaces, quotes and brackets end it. Null on a
 * space.
 */
fun wordAt(text: String, column: Int): IntRange? {
    if (column !in text.indices || !isWordChar(text[column])) return null
    var start = column
    while (start > 0 && isWordChar(text[start - 1])) start--
    var end = column
    while (end < text.length - 1 && isWordChar(text[end + 1])) end++
    return start..end
}

private fun isWordChar(c: Char) = !c.isWhitespace() && c !in "\"'`()[]{}<>|,;"

/** A web link on a terminal line: its columns and its address. */
data class TerminalLink(val columns: IntRange, val url: String)

/** The web links (http or https) on a terminal line; trailing punctuation of the sentence is not part of them. */
fun linksIn(text: String): List<TerminalLink> =
    if ("http" !in text) emptyList() else LINK.findAll(text).map { match ->
        val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"').let { trimmed ->
            // A closing bracket belongs to the link only if it opened one, as in Wikipedia links.
            if (trimmed.endsWith(")") && trimmed.count { it == '(' } < trimmed.count { it == ')' }) trimmed.dropLast(1) else trimmed
        }
        TerminalLink(match.range.first until match.range.first + url.length, url)
    }.toList()

/** The web link at [column] of a terminal line, if any. */
fun linkAt(text: String, column: Int): String? = linksIn(text).firstOrNull { column in it.columns }?.url

private val LINK = Regex("""https?://[^\s"'<>`]+""")
