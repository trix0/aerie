package app.tasker.ui.terminal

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

/** The web link (http or https) at [column] of a terminal line; trailing punctuation of the sentence is not part of it. */
fun linkAt(text: String, column: Int): String? =
    LINK.findAll(text).firstOrNull { column in it.range }?.let { match ->
        match.value.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"').let { trimmed ->
            // A closing bracket belongs to the link only if it opened one, as in Wikipedia links.
            if (trimmed.endsWith(")") && trimmed.count { it == '(' } < trimmed.count { it == ')' }) trimmed.dropLast(1) else trimmed
        }.takeIf { column < match.range.first + it.length }
    }

private val LINK = Regex("""https?://[^\s"'<>`]+""")
