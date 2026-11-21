package app.aerie.sessions.domain

/** Immutable picture of a terminal screen, safe to hand to the UI thread. Colors are ARGB ints. */
data class ScreenSnapshot(
    val size: TerminalSize,
    val lines: List<ScreenLine>,
    val cursorColumn: Int,
    val cursorRow: Int,
    val cursorVisible: Boolean,
    val version: Long,
    /** How many lines above the live screen this view starts (0: the live screen). */
    val scrolledBack: Int = 0,
    /** How many lines of history there are above the live screen. */
    val history: Int = 0,
    /** The program uses the alternate screen (vim, less, full-screen TUIs): it has no history of its own. */
    val alternateScreen: Boolean = false,
    /** The program asked for mouse clicks and drags (mouse reporting): they go to it instead of selecting text. */
    val mouseReporting: Boolean = false,
) {
    /** Absolute number of the first row shown, counted from the oldest history line; stable while output arrives. */
    val firstLine: Int get() = history - scrolledBack

    /** The last [count] non-blank lines, used by status detection. */
    fun tail(count: Int): List<String> =
        lines.map { it.text.trimEnd() }.dropLastWhile { it.isBlank() }.takeLast(count)

    companion object {
        fun empty(size: TerminalSize = TerminalSize.PREVIEW) =
            ScreenSnapshot(size, List(size.rows) { ScreenLine(emptyList()) }, 0, 0, true, 0)
    }
}

/**
 * One row of a terminal. A wide character (CJK, most emoji) takes two cells; in [runs] it is followed by [WIDE_FILLER],
 * which stands for its second cell, so renderers can keep the columns aligned. [text] leaves the filler out.
 */
data class ScreenLine(val runs: List<StyledRun>) {
    val text: String by lazy { runs.joinToString("") { it.text }.replace(WIDE_FILLER.toString(), "") }
    val hasWideCharacters: Boolean by lazy { runs.any { WIDE_FILLER in it.text } }

    /**
     * The cell column of each character of [text] (one more entry at the end: the column after the last one). Differs
     * from the index once a wide character comes before it, e.g. Claude Code's `⏺`, which JediTerm puts in two cells.
     */
    private val cellOf: IntArray by lazy {
        val raw = runs.joinToString("") { it.text }
        val columns = IntArray(text.length + 1)
        var index = 0
        var column = 0
        var i = 0
        while (i < raw.length) {
            if (raw[i] == WIDE_FILLER) { i++; continue }
            val end = i + Character.charCount(raw.codePointAt(i))
            for (k in i until minOf(end, raw.length)) columns[index++] = column
            column += if (end < raw.length && raw[end] == WIDE_FILLER) 2 else 1
            i = end
        }
        columns[index] = column
        columns
    }

    /** The cell column where the character at [index] of [text] is drawn. */
    fun columnOf(index: Int): Int = cellOf[index.coerceIn(0, text.length)]

    /** The index in [text] of the character drawn at cell [column] (both cells of a wide character give it). */
    fun indexAt(column: Int): Int {
        if (column >= cellOf[text.length]) return text.length + (column - cellOf[text.length])
        var index = 0
        while (index + 1 < text.length && cellOf[index + 1] <= column) index++
        return index
    }

    /** A range of [text] indices as the cell columns it covers. */
    fun columnsOf(indices: IntRange): IntRange {
        val last = indices.last.coerceIn(0, text.length - 1)
        val lastEnd = if (last + 1 < text.length) columnOf(last + 1) - 1 else cellOf[text.length] - 1
        return columnOf(indices.first)..maxOf(lastEnd, columnOf(indices.first))
    }

    companion object {
        /** JediTerm's marker for the second cell of a wide character. */
        const val WIDE_FILLER = ''
    }
}

data class StyledRun(
    val text: String,
    val foreground: Int,
    val background: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
)
