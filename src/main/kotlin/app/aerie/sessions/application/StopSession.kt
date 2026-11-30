package app.aerie.sessions.application

import app.aerie.shared.kernel.TerminalId

/** Use case: kill a workspace's process: it was closed, so its saved output goes too. [all] is for quitting Aerie. */
class StopSession(private val registry: SessionRegistry, private val transcripts: Transcripts? = null) {
    operator fun invoke(id: TerminalId) {
        registry.terminate(id)
        transcripts?.delete(id)
    }

    /**
     * Stops [id] for a close that may still fail, and returns what its terminal showed (null: it was not running),
     * so that [StartSession] can show it again if the workspace stays.
     */
    fun forClosing(id: TerminalId): String? {
        val handle = registry[id] ?: return null
        val output = handle.terminal?.transcript(KEPT_LINES).orEmpty()
        invoke(id)
        return output
    }

    fun all() = registry.stopAll()

    private companion object {
        const val KEPT_LINES = 3_000
    }
}
