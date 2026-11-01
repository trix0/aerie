package app.aerie.sync.application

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
    operator fun invoke(url: String, password: CharArray): SyncManifest {
        val repo = url.trim().ifEmpty { throw SyncException("Enter the repository's address.") }
        val sealed = remote.fetch(repo) ?: throw SyncException("Nothing was pushed to this repository yet.")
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
        store.change { it.withRepo(repo).copy(key = key, parts = snapshot.manifest.parts) }
        return snapshot.manifest
    }
}
