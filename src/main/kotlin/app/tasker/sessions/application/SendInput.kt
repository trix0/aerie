package app.tasker.sessions.application

import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.TerminalId

/** Use case: keystrokes or pasted text go to a session. Recording the time lets monitoring clear Needs input. */
class SendInput(private val registry: SessionRegistry, private val clock: Clock) {
    operator fun invoke(id: TerminalId, text: String) {
        if (text.isEmpty()) return
        val handle = registry[id] ?: return
        handle.lastInputAt.set(clock.nowMillis())
        if (handle.scrollback.getAndSet(0) != 0) handle.dirty.set(true) // typing returns to the live screen
        handle.terminal?.write(text)
    }

    /** Text from the clipboard; see [RunningTerminal.paste]. */
    fun paste(id: TerminalId, text: String) {
        if (text.isEmpty()) return
        val handle = registry[id] ?: return
        handle.lastInputAt.set(clock.nowMillis())
        if (handle.scrollback.getAndSet(0) != 0) handle.dirty.set(true) // typing returns to the live screen
        handle.terminal?.paste(text)
    }
}
