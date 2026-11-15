package app.aerie.sync.application

import app.aerie.sync.domain.ConversationPieces
import app.aerie.sync.domain.ConversationText
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.PiecesThere
import app.aerie.sync.domain.PushedConversation
import app.aerie.sync.domain.SyncKey
import java.security.MessageDigest

/**
 * The Claude conversations of the sync (part [app.aerie.sync.domain.SyncPart.Conversations]): those of the workspaces
 * and master terminals of every project ([ids]). Each is kept in the repository as sealed pieces (see
 * [ConversationChange]); [changes] works out what a push sends, [restored] joins them again for this computer.
 */
class ConversationSync(
    private val files: ConversationFiles,
    private val codec: SnapshotCodec,
    private val cipher: SyncCipher,
    private val ids: () -> Set<String>,
) {
    /** What the conversations would weigh on this computer: how many have a file, and their size together. */
    data class Found(val count: Int, val bytes: Long)

    fun found(): Found {
        val sizes = ids().mapNotNull { files.size(it) }
        return Found(sizes.size, sizes.sum())
    }

    /**
     * [changes] for the repository, [pushed] the new record of what this computer pushed (for the sync settings),
     * [bytes] what the changes weigh sealed.
     */
    class Planned(val changes: List<ConversationChange>, val pushed: Map<String, String>, val bytes: Int)

    /**
     * What to push, sealed with [key], given what the repository holds ([there]: sealed pieces by id, as fetched) and
     * what this computer pushed before ([pushedBefore], from the sync settings). [openKey] opens the pieces there
     * (the stored key; it differs from [key] when the password is being changed, and then every conversation is sent
     * again with the new one). A conversation no workspace has any more is removed; one without a file on this
     * computer is left as the repository holds it.
     */
    fun changes(key: SyncKey, openKey: SyncKey, there: Map<String, List<ByteArray>>, pushedBefore: Map<String, String>): Planned {
        val wanted = ids()
        val changes = ArrayList<ConversationChange>()
        val pushed = HashMap<String, String>()
        var bytes = 0
        val newPassword = key != openKey
        fun record(id: String, current: ByteArray, pieces: Int, last: ByteArray) {
            pushed[id] = PushedConversation(current.size, hashOf(current, current.size), pieces, hash(last)).encode()
        }
        fun replace(id: String, plain: ByteArray): ConversationChange.Replace =
            ConversationChange.Replace(id, seal(key, plain)).also { changes += it; bytes += it.sealed.size }

        for (id in wanted.sorted()) {
            val pieces = there[id].orEmpty()
            val current = files.read(id)?.let(ConversationText::complete)?.takeIf { it.isNotEmpty() }
            if (current == null) {
                // Not on this computer: what the repository holds stays (sealed again with a new password).
                if (newPassword && pieces.isNotEmpty()) runCatching { join(openKey, pieces) }.getOrNull()?.let { replace(id, it) }
                else pushedBefore[id]?.let { pushed[id] = it }
                continue
            }
            // With a new password every piece there is sealed again, so nothing is appended to the old ones.
            val before = if (newPassword) null else PushedConversation.parse(pushedBefore[id])
            val held = pieces.lastOrNull()?.let { PiecesThere(pieces.size, hash(it)) }
            when (val plan = ConversationPieces.plan(current, before, held, ::hashOf)) {
                ConversationPieces.Plan.Unchanged -> pushedBefore[id]?.let { pushed[id] = it }
                is ConversationPieces.Plan.Append -> {
                    val change = ConversationChange.Append(id, plan.index, seal(key, current.copyOfRange(plan.from, current.size)))
                    changes += change
                    bytes += change.sealed.size
                    record(id, current, plan.index + 1, change.sealed)
                }
                ConversationPieces.Plan.Replace -> record(id, current, 1, replace(id, current).sealed)
                ConversationPieces.Plan.Compare -> {
                    val theirs = runCatching { join(openKey, pieces) }.getOrNull()
                    when {
                        theirs == null || ConversationPieces.keepsLocal(ConversationText.entries(current), ConversationText.entries(theirs)) ->
                            record(id, current, 1, replace(id, current).sealed)
                        // Theirs is newer and stays; with a new password it is sealed again. This computer's file is
                        // not what is there, so it keeps no record and compares again next time.
                        newPassword -> replace(id, theirs)
                        else -> Unit
                    }
                }
            }
        }
        there.keys.filter { it !in wanted }.forEach { changes += ConversationChange.Remove(it) }
        return Planned(changes, pushed, bytes)
    }

    /** A restore's conversations for this computer: by id, paths moved to this home, and the record of what is there. */
    class Restored(val conversations: Map<String, ByteArray>, val pushed: Map<String, String>)

    /**
     * Joins the [there] pieces, opened with [key], and moves their paths with [rewrite]. The record says the
     * repository holds what this computer will have, so its next push only appends what is added here. A conversation
     * whose pieces do not open is left out.
     */
    fun restored(key: SyncKey, there: Map<String, List<ByteArray>>, rewrite: HomeRewrite): Restored {
        val conversations = HashMap<String, ByteArray>()
        val pushed = HashMap<String, String>()
        there.forEach { (id, pieces) ->
            if (pieces.isEmpty()) return@forEach
            val joined = runCatching { join(key, pieces) }.getOrNull() ?: return@forEach
            val here = if (rewrite.changesAnything) ConversationText.rewritePaths(joined, rewrite::rewrite) else joined
            conversations[id] = here
            pushed[id] = PushedConversation(here.size, hashOf(here, here.size), pieces.size, hash(pieces.last())).encode()
        }
        return Restored(conversations, pushed)
    }

    private fun join(key: SyncKey, pieces: List<ByteArray>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        pieces.forEach { out.write(codec.decompress(cipher.open(key, it))) }
        return out.toByteArray()
    }

    private fun seal(key: SyncKey, plain: ByteArray): ByteArray = cipher.seal(key, codec.compress(plain))

    companion object {
        fun hash(bytes: ByteArray): String = hashOf(bytes, bytes.size)

        /** SHA-256 of the first [length] bytes, in hex. */
        fun hashOf(bytes: ByteArray, length: Int): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(bytes, 0, length)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
