package app.tasker.sessions.infrastructure

/** Dark theme plus the standard xterm 256-color table, as ARGB ints. */
internal object XtermPalette {
    const val DEFAULT_FOREGROUND = 0xFFD8DEE4.toInt()
    const val DEFAULT_BACKGROUND = 0xFF16181D.toInt()

    private val base16 = longArrayOf(
        0xFF1D2026, 0xFFE06C75, 0xFF98C379, 0xFFE5C07B, 0xFF61AFEF, 0xFFC678DD, 0xFF56B6C2, 0xFFD8DEE4,
        0xFF5C6370, 0xFFFF7B86, 0xFFB5E890, 0xFFFFD68A, 0xFF82C4FF, 0xFFDE9BF0, 0xFF7FD4DE, 0xFFFFFFFF,
    ).map { it.toInt() }.toIntArray()

    private val table: IntArray = IntArray(256) { index ->
        when {
            index < 16 -> base16[index]
            index < 232 -> {
                val i = index - 16
                val levels = intArrayOf(0, 95, 135, 175, 215, 255)
                argb(levels[i / 36], levels[(i / 6) % 6], levels[i % 6])
            }
            else -> {
                val level = 8 + (index - 232) * 10
                argb(level, level, level)
            }
        }
    }

    fun indexed(index: Int): Int = table[index.coerceIn(0, 255)]

    fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
