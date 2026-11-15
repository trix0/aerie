package app.aerie.sync.application

import app.aerie.sync.domain.ConversationPieces
import app.aerie.sync.domain.ConversationText

/**
 * Use case, at start-up before any terminal starts: puts each restored Claude conversation where Claude Code looks
 * for it, the folder it ran in (its `cwd`, already moved to this computer's home), so `claude --resume` continues it.
 * A conversation this computer already holds with at least as many entries is kept: it is as new or newer.
 */
class PlaceConversations(private val files: ConversationFiles) {
    /** How many were written. */
    operator fun invoke(): Int {
        var placed = 0
        files.waiting().forEach { (id, bytes) ->
            val folder = ConversationText.workingDirectory(bytes)
            val here = files.read(id)
            val newer = here == null || ConversationPieces.keepsLocal(ConversationText.entries(bytes), ConversationText.entries(here))
            if (folder != null && newer) {
                files.place(id, folder, bytes)
                placed++
            }
            files.done(id)
        }
        return placed
    }
}
