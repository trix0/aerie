package app.tasker.sessions.domain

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
