package app.aerie.ui.terminal

import app.aerie.projects.domain.LinkRule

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

/**
 * The links on a terminal line: web links (http or https; trailing punctuation of the sentence is not part of them),
 * then what the project's [rules] detect (e.g. `INT-14074`) where it is not inside a web link already.
 */
fun linksIn(text: String, rules: List<LinkRule> = emptyList()): List<TerminalLink> {
    val web = webLinksIn(text)
    if (rules.isEmpty()) return web
    val found = web.toMutableList()
    for (rule in rules) {
        for ((range, url) in rule.find(text)) {
            if (found.none { it.columns.first <= range.last && range.first <= it.columns.last }) found += TerminalLink(range, url)
        }
    }
    return found.sortedBy { it.columns.first }
}

private fun webLinksIn(text: String): List<TerminalLink> =
    if ("http" !in text) emptyList() else LINK.findAll(text).map { match ->
        val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"').let { trimmed ->
            // A closing bracket belongs to the link only if it opened one, as in Wikipedia links.
            if (trimmed.endsWith(")") && trimmed.count { it == '(' } < trimmed.count { it == ')' }) trimmed.dropLast(1) else trimmed
        }
        TerminalLink(match.range.first until match.range.first + url.length, url)
    }.toList()

/** The web link at [column] of a terminal line, if any. */
fun linkAt(text: String, column: Int, rules: List<LinkRule> = emptyList()): String? =
    linksIn(text, rules).firstOrNull { column in it.columns }?.url

/** The link rules of the project whose terminal is drawn below. */
val LocalLinkRules = androidx.compose.runtime.staticCompositionLocalOf<List<LinkRule>> { emptyList() }

private val LINK = Regex("""https?://[^\s"'<>`]+""")
