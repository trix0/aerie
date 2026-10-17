package app.tasker.sessions.application

import app.tasker.shared.kernel.TerminalId

/** Use case: kill a workspace's process. */
class StopSession(private val registry: SessionRegistry) {
    operator fun invoke(id: TerminalId) = registry.terminate(id)
    fun all() = registry.stopAll()
}
