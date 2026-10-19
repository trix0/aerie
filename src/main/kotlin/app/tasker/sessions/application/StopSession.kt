package app.tasker.sessions.application

import app.tasker.shared.kernel.TerminalId

/** Use case: kill a workspace's process: it was closed, so its saved output goes too. [all] is for quitting Tasker. */
class StopSession(private val registry: SessionRegistry, private val transcripts: Transcripts? = null) {
    operator fun invoke(id: TerminalId) {
        registry.terminate(id)
        transcripts?.delete(id)
    }

    fun all() = registry.stopAll()
}
