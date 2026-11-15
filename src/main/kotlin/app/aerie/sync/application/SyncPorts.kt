package app.aerie.sync.application

import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncKey
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import app.aerie.sync.domain.SyncSnapshot

/** Something the user can fix went wrong while syncing (no git, no access to the repository, wrong password…). */
open class SyncException(message: String) : Exception(message)

class WrongPassword : SyncException("Wrong password: this snapshot was encrypted with another one.")

/** Port: where the sync settings are kept on this computer. */
interface SyncSettingsRepository {
    fun load(): SyncSettings
    fun save(settings: SyncSettings)
}

/** Port: password-based encryption of a snapshot. The sealed bytes carry the salt and rounds the key was made with. */
interface SyncCipher {
    fun newKey(password: CharArray): SyncKey

    /** The key [password] gives for [sealed] (with the salt and rounds it was sealed with). */
    fun keyFor(password: CharArray, sealed: ByteArray): SyncKey

    fun seal(key: SyncKey, plain: ByteArray): ByteArray

    /** @throws WrongPassword when [key] does not open [sealed]. */
    fun open(key: SyncKey, sealed: ByteArray): ByteArray
}

/** Port: a snapshot as bytes and back. */
interface SnapshotCodec {
    fun encode(snapshot: SyncSnapshot): ByteArray
    fun decode(bytes: ByteArray): SyncSnapshot

    /** [bytes] compressed (a conversation, before it is encrypted). */
    fun compress(bytes: ByteArray): ByteArray

    /** Back from [compress]. @throws SyncException when it is not that or too big. */
    fun decompress(bytes: ByteArray): ByteArray
}

/**
 * Port: Claude Code's conversation files on this computer (`~/.claude/projects/<folder>/<id>.jsonl`), and the
 * restored ones waiting in the app-data folder until Aerie puts them in place.
 */
interface ConversationFiles {
    /** Conversation [id]'s file as Claude Code keeps it (the largest, if several folders hold one), or null when there is none. */
    fun read(id: String): ByteArray?

    /** The size of that file, without reading it (null: none). */
    fun size(id: String): Long?

    /** Writes conversation [id] where Claude Code looks for it when started in [workingDirectory]. */
    fun place(id: String, workingDirectory: String, bytes: ByteArray)

    /** Restored conversations waiting to be placed (staged as `conversations/<id>.jsonl` in the app-data folder), by id. */
    fun waiting(): Map<String, ByteArray>

    /** Forgets restored conversation [id] once placed. */
    fun done(id: String)
}

/** Port: the git repository the sealed snapshot is pushed to and fetched from. */
interface SyncRemote {
    /**
     * The sealed snapshot on [branch] of the repository at [url] (null branch: its default branch), or null when nothing
     * was pushed there yet (also when the branch does not exist).
     */
    fun fetch(url: String, branch: String?): RemoteSnapshot?

    /** Commits [sealed] on [branch] (null: the default branch) and pushes it; a missing branch is created. */
    fun push(url: String, branch: String?, sealed: ByteArray, message: String) = push(url, branch, sealed, emptyList(), message)

    /**
     * Commits [sealed] and the [conversations] changes on [branch], and pushes it. Conversations not named stay as they
     * are. Only the last few pushes are kept in the branch's history: every piece of a conversation is in the newest
     * commit, so nothing needs the older ones, and the repository does not grow by a snapshot per push.
     */
    fun push(url: String, branch: String?, sealed: ByteArray, conversations: List<ConversationChange>, message: String)

    /** The branches the repository at [url] has, and which one is its default (null when it has none yet). */
    fun branches(url: String): RemoteBranches
}

data class RemoteBranches(val names: List<String>, val default: String?)

/**
 * A conversation in the sync repository is kept as numbered pieces, each sealed: Claude Code only appends to a
 * conversation, so a push adds a piece with what was added since ([Append]), and the pieces in order give it back.
 */
sealed interface ConversationChange {
    val id: String

    /** Adds piece [index] (0 is the first). */
    class Append(override val id: String, val index: Int, val sealed: ByteArray) : ConversationChange

    /** The conversation changed other than at its end: its pieces are replaced by this one. */
    class Replace(override val id: String, val sealed: ByteArray) : ConversationChange

    /** It is no longer in any workspace. */
    class Remove(override val id: String) : ConversationChange
}

/**
 * The sealed snapshot as downloaded, with what its commit says about it (readable without the password): when it was
 * pushed and the commit message ("Aerie state from <computer>").
 */
class RemoteSnapshot(
    val sealed: ByteArray,
    val pushedAtMillis: Long?,
    val message: String?,
    /** The sealed pieces of each conversation next to it, in order, by conversation id. */
    val conversations: Map<String, List<ByteArray>> = emptyMap(),
) {
    /** The computer it was pushed from, read from the message Aerie writes. */
    val machine: String? get() = message?.let { Regex("^Aerie state from (.+?)( \\(new password\\))?$").find(it.trim()) }?.groupValues?.get(1)
}

/** Port: Aerie's saved files in the app-data folder, and restores waiting for the next start. */
interface StateFiles {
    /** Every saved file, by path relative to the app-data folder ('/'-separated). */
    fun readAll(): Map<String, ByteArray>

    /** Keeps [files] to replace the [parts] they belong to when Aerie starts next (the running Aerie would save over them). */
    fun stage(parts: Set<SyncPart>, files: Map<String, ByteArray>)

    /** Whether a staged restore waits for the next start. */
    fun hasStaged(): Boolean

    fun home(): HomeRewrite.Home

    fun machine(): String
}
