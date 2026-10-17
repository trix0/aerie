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

    fun unfocus() {
        val id = registry.focused ?: return
        registry.focused = null
        registry[id]?.let { resize(id, it.spec.size) }
    }
}
