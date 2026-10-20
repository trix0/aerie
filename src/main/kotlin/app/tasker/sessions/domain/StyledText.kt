package app.tasker.sessions.domain

/**
 * A terminal's output as text that keeps its colours: runs with colours or bold / italic / underline get SGR codes
 * (`ESC[...m`, 24-bit colours), the rest stays plain. Used to save output over a restart.
 */
object StyledText {
    private const val ESC = "\u001b"
    private const val RESET = "$ESC[0m"

    /** [lines] as text, one per line, without trailing blanks; colours equal to the defaults are left out. */
    fun encode(lines: List<ScreenLine>, defaultForeground: Int, defaultBackground: Int): String =
        lines.joinToString("\n") { line -> encode(line, defaultForeground, defaultBackground) }

    private fun encode(line: ScreenLine, defaultForeground: Int, defaultBackground: Int): String {
        val parts = line.runs.map { run ->
            val text = run.text.replace(ScreenLine.WIDE_FILLER.toString(), "")
            val codes = buildList {
                if (run.bold) add("1")
                if (run.italic) add("3")
                if (run.underline) add("4")
                if (run.foreground != defaultForeground) add("38;2;" + rgb(run.foreground))
                if (run.background != defaultBackground) add("48;2;" + rgb(run.background))
            }
            text to codes
        }
        // Trailing blanks in plain runs are not worth keeping.
        val kept = parts.dropLastWhile { (text, codes) -> codes.isEmpty() && text.isBlank() }
        return kept.mapIndexed { i, (text, codes) ->
            val t = if (i == kept.lastIndex && codes.isEmpty()) text.trimEnd() else text
            if (codes.isEmpty()) t else "$ESC[0;${codes.joinToString(";")}m$t$RESET"
        }.joinToString("")
    }

    private fun rgb(argb: Int) = "${argb shr 16 and 0xFF};${argb shr 8 and 0xFF};${argb and 0xFF}"

    private val sgr = Regex("^$ESC\\[[0-9;]*m")
    private val otherSequence = Regex("^$ESC(\\[[0-9;?]*[ -/]*[@-~]|\\][^\u0007$ESC]*(\u0007|$ESC\\\\)?|.)?")

    /**
     * Text read back from a saved file: colour codes (SGR) are kept; every other escape sequence and control character
     * (anything that could move the cursor or change a mode) is dropped. Tabs and line breaks stay.
     */
    fun sanitize(text: String): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == ESC[0] -> {
                    val rest = text.substring(i, minOf(text.length, i + 64))
                    val keep = sgr.find(rest)
                    if (keep != null) {
                        append(keep.value)
                        i += keep.value.length
                    } else {
                        i += otherSequence.find(rest)?.value?.length?.coerceAtLeast(1) ?: 1
                    }
                }
                c == '\n' || c == '\t' || c >= ' ' && c != '\u007f' && c !in '\u0080'..'\u009f' -> { append(c); i++ }
                else -> i++
            }
        }
    }
}
