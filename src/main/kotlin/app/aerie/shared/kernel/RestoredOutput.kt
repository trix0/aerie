package app.aerie.shared.kernel

/**
 * After a restart a terminal shows what it printed before, ending with the line [MARKER]. Whatever is above that line
 * is old: it says nothing about what the terminal does now (a finished Claude turn, a question long answered).
 */
object RestoredOutput {
    const val MARKER = "── Output before the restart ──"

    /** The lines below the last [MARKER] line; all of them when there is none. */
    fun live(lines: List<String>): List<String> {
        val at = lines.indexOfLast { MARKER in it }
        return if (at < 0) lines else lines.drop(at + 1)
    }
}
