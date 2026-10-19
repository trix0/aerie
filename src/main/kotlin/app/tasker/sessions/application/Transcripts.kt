package app.tasker.sessions.application

import app.tasker.shared.kernel.TerminalId

/** Port: the text a terminal showed (history and screen), kept when Tasker quits so it can be shown again after. */
interface Transcripts {
    fun load(id: TerminalId): String?
    fun save(id: TerminalId, text: String)
    fun delete(id: TerminalId)
}
