package app.tasker.sessions.application

import app.tasker.sessions.domain.TerminalSize
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: the user clicks a workspace and it maximises. The PTY is resized to fill the window and the
 * screen refreshes at full frame rate; leaving focus returns it to preview size. Terminals docked in a panel (the
 * master) or shown in their own window refresh at full rate too, as long as one of them shows it.
 */
class FocusSession(private val registry: SessionRegistry) {
    private val lock = Any()
    private val inPanel = HashSet<TerminalId>()
    private val inWindow = HashSet<TerminalId>()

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
        synchronized(lock) { inPanel += id; sync() }
        resize(id, size)
    }

    /** The docked terminal was hidden; it keeps its size. */
    fun undock(id: TerminalId) {
        synchronized(lock) { inPanel -= id; sync() }
    }

    /**
     * The terminal opened in its own window at [size]: like a docked one, its PTY gets the window's size and its screen
     * refreshes at full rate.
     */
    fun popOut(id: TerminalId, size: TerminalSize) {
        synchronized(lock) { inWindow += id; sync() }
        resize(id, size)
    }

    /**
     * Its window closed: it goes back to the preview size, unless it is still on screen elsewhere (maximised on the
     * canvas, or docked in a panel, which sets its own size again).
     */
    fun popIn(id: TerminalId) {
        val docked = synchronized(lock) { inWindow -= id; sync(); id in inPanel }
        if (registry.focused != id && !docked) registry[id]?.let { resize(id, it.spec.size) }
    }

    fun unfocus() {
        val id = registry.focused ?: return
        registry.focused = null
        // Still shown in its own window: it keeps that window's size.
        if (id !in registry.docked) registry[id]?.let { resize(id, it.spec.size) }
    }

    private fun sync() {
        registry.docked = inPanel + inWindow
    }
}
