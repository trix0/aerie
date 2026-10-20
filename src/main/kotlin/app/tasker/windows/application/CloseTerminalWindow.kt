package app.tasker.windows.application

import app.tasker.shared.kernel.TerminalId

/** Use case: a terminal's own window closes and the terminal is shown on the canvas again. False when it had none. */
class CloseTerminalWindow(private val windows: TerminalWindows) {
    operator fun invoke(id: TerminalId): Boolean = windows.remove(id)
}
