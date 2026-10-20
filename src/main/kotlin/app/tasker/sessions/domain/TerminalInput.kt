package app.tasker.sessions.domain

/**
 * Cursor keys in "application" mode (DECCKM, `ESC[?1h`), which some programs turn on: the arrows, Home and End are
 * sent as `ESC O x` instead of `ESC [ x`.
 */
object CursorKeys {
    private val normal = Regex("\u001b\\[([ABCDHF])")

    fun toApplicationMode(input: String): String = normal.replace(input) { "\u001bO" + it.groupValues[1] }
}

/** A mouse action over a terminal whose program asked for the mouse (htop, vim with `mouse=a`, …). */
data class MouseInput(
    val action: Action,
    /** Cell of the screen, from 0 at the top left. */
    val column: Int,
    val row: Int,
    val button: Button = Button.Left,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val ctrl: Boolean = false,
) {
    enum class Action { Press, Release, Drag, Move, WheelUp, WheelDown }
    enum class Button { Left, Middle, Right }
}
