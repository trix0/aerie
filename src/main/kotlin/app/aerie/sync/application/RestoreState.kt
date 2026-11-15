package app.aerie.sync.application

import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncPart

/**
 * Use case: bring the state pushed from another computer to this one. The snapshot in the repository at [url] is
 * opened with [password], its paths are moved to this computer's home folder, and its files wait for the next start
 * (the running Aerie would save over them). This computer is then connected to that repository with the same parts.
 */
class RestoreState(
    private val store: SyncStore,
    private val files: StateFiles,
    private val codec: SnapshotCodec,
    private val cipher: SyncCipher,
    private val remote: SyncRemote,
    /** The Claude conversations, when they can be synced here (null: never). */
    private val conversations: ConversationSync? = null,
) {
    /**
     * [branch]: the one the snapshot was pushed to (blank: the repository's default branch); later pushes go there too.
     * [downloaded]: the snapshot already fetched from there (by [OpenSyncRepository]), so it is not fetched again.
     */
    operator fun invoke(url: String, branch: String?, password: CharArray, downloaded: RemoteSnapshot? = null): SyncManifest {
        val repo = url.trim().ifEmpty { throw SyncException("Enter the repository's address.") }
        val onBranch = try {
            SyncBranch.clean(branch)
        } catch (e: IllegalArgumentException) {
            throw SyncException(e.message ?: "Not a valid branch name.")
        }
        val fetched = downloaded ?: remote.fetch(repo, onBranch)
        val sealed = fetched?.sealed
            ?: throw SyncException(if (onBranch == null) "Nothing was pushed to this repository yet." else "Nothing was pushed to the branch $onBranch yet.")
        val key = cipher.keyFor(password, sealed)
        password.fill(' ')
        val snapshot = try {
            codec.decode(cipher.open(key, sealed))
        } catch (e: SyncException) {
            throw e
        } catch (e: Exception) {
            throw SyncException("The snapshot could not be read (${e.message}). It may come from a newer Aerie.")
        }
        if (snapshot.manifest.format > SyncManifest.FORMAT) throw SyncException("The snapshot comes from a newer Aerie: update Aerie first.")
        val home = files.home()
        // The conversations wait in the app-data folder too; at the next start each goes where Claude Code looks for it.
        val restored = if (SyncPart.Conversations in snapshot.manifest.parts && conversations != null) {
            conversations.restored(key, fetched.conversations, HomeRewrite(snapshot.manifest.home, home))
        } else {
            null
        }
        val staged = snapshot.restoredFor(home) + restored?.conversations.orEmpty().mapKeys { (id, _) -> "conversations/$id.jsonl" }
        files.stage(snapshot.manifest.parts, staged)
        store.change {
            it.withRepo(repo).copy(branch = onBranch, key = key, parts = snapshot.manifest.parts, pushedConversations = restored?.pushed.orEmpty())
        }
        return snapshot.manifest
    }
}
