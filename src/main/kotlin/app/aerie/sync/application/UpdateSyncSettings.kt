package app.aerie.sync.application

import app.aerie.sync.domain.SyncPart

/** Use case: choose the sync repository and which parts are synced. A new repository needs its password again. */
class UpdateSyncSettings(private val store: SyncStore) {
    fun setRepo(url: String?) = store.change { it.withRepo(url) }

    fun setPart(part: SyncPart, on: Boolean) = store.change { it.withPart(part, on) }

    /** Forgets the key on this computer (the repository keeps its snapshot). */
    fun disconnect() = store.change { it.copy(key = null, lastPushMillis = null) }
}
