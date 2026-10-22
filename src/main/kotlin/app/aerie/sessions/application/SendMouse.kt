package app.aerie.sessions.application

import app.aerie.sessions.domain.MouseInput
import app.aerie.shared.kernel.TerminalId

/**
 * Use case: the user clicks, drags or scrolls in a terminal whose program asked for the mouse; the program gets it (as
 * it would in any terminal) instead of Aerie selecting text.
 */
class SendMouse(private val registry: SessionRegistry) {
    operator fun invoke(id: TerminalId, input: MouseInput) {
        registry[id]?.terminal?.mouse(input)
    }
}
