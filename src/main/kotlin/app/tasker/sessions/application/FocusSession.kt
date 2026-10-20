package app.tasker.sessions.application

import app.tasker.sessions.domain.TerminalSize
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: the user clicks a workspace and it maximises. The PTY is resized to fill the window and the
 * screen refreshes at full frame rate; leaving focus returns it to preview size.
 */
class FocusSession(private val registry: SessionRegistry) {
    fun focus(id: TerminalId, size: TerminalSize) {
        registry.focused = id
        resize(id, size)
    }

    fun resize(id: TerminalId, size: TerminalSize) {
        val handle = registry[id] ?: return
        handle.terminal?.resize(size)
        handle.dirty.set(true)
    }

    /** A docked terminal (the master) is shown at [size]: its PTY gets that size and its screen refreshes at full rate. */
    fun dock(id: TerminalId, size: TerminalSize) {
        registry.docked += id
        resize(id, size)
    }

    /** The docked terminal was hidden; it keeps its size. */
    fun undock(id: TerminalId) {
        registry.docked -= id
    }

    /**
     * The terminal opened in its own window at [size]: like a docked one, its PTY gets the window's size and its screen
     * refreshes at full rate.
     */
    fun popOut(id: TerminalId, size: TerminalSize) = dock(id, size)

    /** Its window closed: it goes back to the preview size, unless it is maximised on the canvas at the same time. */
    fun popIn(id: TerminalId) {
        registry.docked -= id
        if (registry.focused != id) registry[id]?.let { resize(id, it.spec.size) }
    }

    fun unfocus() {
        val id = registry.focused ?: return
        registry.focused = null
        // Still shown in its own window: it keeps that window's size.
        if (id !in registry.docked) registry[id]?.let { resize(id, it.spec.size) }
    }
}
