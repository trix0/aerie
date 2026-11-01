package app.aerie.sync.application

import app.aerie.shared.kernel.Clock
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Use case (Ctrl+S, ⌘S on macOS): save everything, then push an encrypted snapshot of the chosen parts to the sync
 * repository. [saveFirst] writes what is only in memory (canvases waiting to be saved, the terminals' scrollback).
 */
class PushState(
    private val store: SyncStore,
    private val files: StateFiles,
    private val codec: SnapshotCodec,
    private val cipher: SyncCipher,
    private val remote: SyncRemote,
    private val clock: Clock,
    private val saveFirst: () -> Unit,
) {
    private val running = MutableStateFlow(false)

    /** Whether a push is under way. */
    val pushing: StateFlow<Boolean> = running.asStateFlow()

    data class Pushed(val files: Int, val bytes: Int)

    operator fun invoke(): Pushed {
        val settings = store.settings.value
        val url = settings.repoUrl ?: throw SyncException("No sync repository yet: choose one in Settings › Sync.")
        val key = settings.key ?: throw SyncException("Sync is not connected: enter the password in Settings › Sync.")
        if (settings.parts.isEmpty()) throw SyncException("Nothing is ticked to sync in Settings › Sync.")
        // The state on screen is about to be replaced: pushing it now would overwrite what was just restored.
        if (files.hasStaged()) throw SyncException("A restore waits for the next start: quit Aerie and open it again first.")
        synchronized(this) {
            if (running.value) throw SyncException("A push is already under way.")
            running.value = true
        }
        try {
            saveFirst()
            val now = clock.nowMillis()
            val manifest = SyncManifest(SyncManifest.FORMAT, now, files.machine(), files.home(), settings.parts)
            val snapshot = SyncSnapshot(manifest, files.readAll())
            val sealed = cipher.seal(key, codec.encode(snapshot))
            remote.push(url, sealed, "Aerie state from ${manifest.machine}")
            store.change { if (it.repoUrl == url) it.copy(lastPushMillis = now) else it }
            return Pushed(snapshot.files.size, sealed.size)
        } finally {
            running.value = false
        }
    }
}
