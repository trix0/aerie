package app.tasker.sessions.application

import app.tasker.sessions.domain.MouseInput
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: the user clicks, drags or scrolls in a terminal whose program asked for the mouse; the program gets it (as
 * it would in any terminal) instead of Tasker selecting text.
 */
class SendMouse(private val registry: SessionRegistry) {
    operator fun invoke(id: TerminalId, input: MouseInput) {
        registry[id]?.terminal?.mouse(input)
    }
}
