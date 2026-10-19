package app.tasker.sessions.application

import app.tasker.shared.kernel.TerminalId

/**
 * Use case: the user scrolls the open terminal's history (mouse wheel). Up shows older lines; typing or scrolling
 * back down returns to the live screen. In programs on the alternate screen (vim, less), which keep no history,
 * the wheel is sent to the program as arrow keys, as terminals do.
 */
class ScrollSession(private val registry: SessionRegistry) {
    /** Scrolls [lines] up (positive) or down (negative). */
    fun by(id: TerminalId, lines: Int) {
        val handle = registry[id] ?: return
        val view = handle.view.value
        if (view.alternateScreen) {
            val key = if (lines > 0) "\u001b[A" else "\u001b[B"
            handle.terminal?.write(key.repeat(kotlin.math.abs(lines)))
            return
        }
        handle.scrollback.set((handle.scrollback.get() + lines).coerceAtLeast(0)) // the next refresh clamps it to the history
        handle.dirty.set(true)
    }

    /** Back to the live screen. */
    fun toLive(id: TerminalId) {
        val handle = registry[id] ?: return
        if (handle.scrollback.getAndSet(0) != 0) handle.dirty.set(true)
    }
}
