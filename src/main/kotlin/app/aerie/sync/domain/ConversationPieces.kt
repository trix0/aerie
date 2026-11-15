package app.aerie.sync.domain

/**
 * What this computer pushed of one Claude conversation: its first [length] bytes (whose hash is [hash]) in [pieces]
 * pieces, the last of which hashes (sealed, as it is in the repository) to [lastPiece]. Saved as one line in the sync
 * settings ([encode]).
 */
data class PushedConversation(val length: Int, val hash: String, val pieces: Int, val lastPiece: String) {
    fun encode(): String = "$length:$hash:$pieces:$lastPiece"

    companion object {
        fun parse(text: String?): PushedConversation? {
            val parts = text?.split(':')?.takeIf { it.size == 4 } ?: return null
            val length = parts[0].toIntOrNull() ?: return null
            val pieces = parts[2].toIntOrNull() ?: return null
            if (length < 0 || pieces <= 0 || parts[1].isEmpty() || parts[3].isEmpty()) return null
            return PushedConversation(length, parts[1], pieces, parts[3])
        }
    }
}

/** What the repository holds of a conversation: [count] pieces, the last one hashing to [lastPiece]. */
data class PiecesThere(val count: Int, val lastPiece: String)

/**
 * Claude Code only appends to a conversation file, so a push sends what was added since the last one as a new piece.
 * That is only safe while the repository holds exactly what this computer pushed and the file still starts with it;
 * otherwise the two versions are compared ([Plan.Compare]) and the one with more entries wins ([keepsLocal]).
 */
object ConversationPieces {
    sealed interface Plan {
        data object Unchanged : Plan

        /** Send the bytes from [from] on as piece [index]. */
        data class Append(val from: Int, val index: Int) : Plan

        /** Nothing of it in the repository yet: send it whole. */
        data object Replace : Plan

        /**
         * The repository holds a version this computer did not push (another computer's), or this computer's file no
         * longer starts with what it pushed: open the repository's version and keep the newer one.
         */
        data object Compare : Plan
    }

    /**
     * [current]: the conversation on this computer; [pushed]: what this computer pushed of it (null: nothing, or not
     * known); [there]: what the repository holds of it (null: nothing); [hashOf]: the hash of the first n bytes.
     */
    fun plan(current: ByteArray, pushed: PushedConversation?, there: PiecesThere?, hashOf: (ByteArray, Int) -> String): Plan {
        if (there == null || there.count == 0) return Plan.Replace
        if (pushed == null || pushed.pieces != there.count || pushed.lastPiece != there.lastPiece) return Plan.Compare
        if (current.size < pushed.length || hashOf(current, pushed.length) != pushed.hash) return Plan.Compare
        if (current.size == pushed.length) return Plan.Unchanged
        return Plan.Append(pushed.length, pushed.pieces)
    }

    /**
     * Whether this computer's version replaces the repository's after [Plan.Compare]. Entries (lines) are compared, not
     * bytes: the two may hold the same conversation with each computer's paths, which differ in length. A tie keeps the
     * repository's, so two computers holding the same conversation do not push it back and forth.
     */
    fun keepsLocal(localEntries: Int, repositoryEntries: Int): Boolean = localEntries > repositoryEntries
}
