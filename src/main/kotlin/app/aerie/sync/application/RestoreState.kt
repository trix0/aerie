package app.aerie.sync.application

import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncManifest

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
        val sealed = (downloaded ?: remote.fetch(repo, onBranch))?.sealed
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
        files.stage(snapshot.manifest.parts, snapshot.restoredFor(files.home()))
        store.change { it.withRepo(repo).copy(branch = onBranch, key = key, parts = snapshot.manifest.parts) }
        return snapshot.manifest
    }
}
