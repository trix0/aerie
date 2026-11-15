package app.aerie.sync.application

import app.aerie.sync.domain.SyncPart

/** Use case: choose the sync repository, its branch and which parts are synced. A new repository needs its password again. */
class UpdateSyncSettings(private val store: SyncStore) {
    fun setRepo(url: String?) = store.change { it.withRepo(url) }

    /** Blank: the repository's default branch. @throws SyncException when [name] is not a valid branch name. */
    fun setBranch(name: String?) = try {
        store.change { it.withBranch(name) }
    } catch (e: IllegalArgumentException) {
        throw SyncException(e.message ?: "Not a valid branch name.")
    }

    fun setPart(part: SyncPart, on: Boolean) = store.change { it.withPart(part, on) }

    /** Forgets the key on this computer (the repository keeps its snapshot). */
    fun disconnect() = store.change { it.copy(key = null, lastPushMillis = null) }
}
