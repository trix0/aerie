package app.tasker.sessions.domain

/**
 * A terminal colour scheme as ARGB ints: the default text and background colours and the 16 basic ANSI colours
 * (black, red, green, yellow, blue, magenta, cyan, white, then their bright versions). Colours 16–255 are xterm's.
 */
data class TerminalPalette(val foreground: Int, val background: Int, val base16: List<Int>) {
    init {
        require(base16.size == 16) { "A palette has 16 basic colours" }
    }

    /** The colour of xterm colour [index] (0–255). */
    fun indexed(index: Int): Int {
        val i = index.coerceIn(0, 255)
        return when {
            i < 16 -> base16[i]
            i < 232 -> {
                val c = i - 16
                argb(LEVELS[c / 36], LEVELS[(c / 6) % 6], LEVELS[c % 6])
            }
            else -> (8 + (i - 232) * 10).let { argb(it, it, it) }
        }
    }

    companion object {
        private val LEVELS = intArrayOf(0, 95, 135, 175, 215, 255)

        fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        private fun colors(vararg rgb: Long) = rgb.map { (0xFF000000 or it).toInt() }

        val Dark = TerminalPalette(
            foreground = 0xFFD8DEE4.toInt(),
            background = 0xFF16181D.toInt(),
            base16 = colors(
                0x1D2026, 0xE06C75, 0x98C379, 0xE5C07B, 0x61AFEF, 0xC678DD, 0x56B6C2, 0xD8DEE4,
                0x5C6370, 0xFF7B86, 0xB5E890, 0xFFD68A, 0x82C4FF, 0xDE9BF0, 0x7FD4DE, 0xFFFFFF,
            ),
        )

        /** Dark enough colours on a light background; "white" is a light grey so it still shows. */
        val Light = TerminalPalette(
            foreground = 0xFF24292F.toInt(),
            background = 0xFFFAFAFB.toInt(),
            base16 = colors(
                0x24292F, 0xCF222E, 0x116329, 0x7D4E00, 0x0550AE, 0x8250DF, 0x1B7C83, 0x6E7781,
                0x57606A, 0xA40E26, 0x1A7F37, 0x633C01, 0x218BFF, 0xA475F9, 0x3192AA, 0x8C959F,
            ),
        )
    }
}
