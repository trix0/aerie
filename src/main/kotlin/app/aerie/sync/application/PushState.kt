package app.aerie.sync.application

import app.aerie.shared.kernel.Clock
import app.aerie.sync.domain.SyncKey
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncPart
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
    /** The Claude conversations, when they can be synced here (null: never, e.g. in tests of the rest). */
    private val conversations: ConversationSync? = null,
    private val saveFirst: () -> Unit,
) {
    private val running = MutableStateFlow(false)

    /** Whether a push is under way. */
    val pushing: StateFlow<Boolean> = running.asStateFlow()

    /** [files] in the snapshot, [bytes] sent in all; [conversations] changed of them, weighing [conversationBytes]. */
    data class Pushed(val files: Int, val bytes: Int, val conversations: Int = 0, val conversationBytes: Int = 0)

    /**
     * Pushes, sealed with the stored key, or with [newKey] (a new password) which is then kept for the next pushes.
     * The snapshot in the repository must open with the stored key: when the password was changed on another computer,
     * this one must not push over it with the old one, and is disconnected until the new password is entered.
     */
    operator fun invoke(newKey: SyncKey? = null): Pushed {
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
            val fetched = remote.fetch(url, settings.branch)
            val existing = fetched?.sealed
            if (existing != null) {
                try {
                    cipher.open(key, existing)
                } catch (_: WrongPassword) {
                    store.change { if (it.repoUrl == url && it.key == key) it.copy(key = null) else it }
                    throw SyncException(
                        "The sync password was changed on another computer. Enter the new one in Settings › Sync to push again.",
                    )
                }
            }
            saveFirst()
            val now = clock.nowMillis()
            val manifest = SyncManifest(SyncManifest.FORMAT, now, files.machine(), files.home(), settings.parts)
            val snapshot = SyncSnapshot(manifest, files.readAll())
            val sealed = cipher.seal(newKey ?: key, codec.encode(snapshot))
            val there = fetched?.conversations.orEmpty()
            // Unticked, the conversations leave the repository: they may hold work the user no longer wants there.
            val planned = if (SyncPart.Conversations in settings.parts && conversations != null) {
                conversations.changes(newKey ?: key, key, there, settings.pushedConversations)
            } else {
                ConversationSync.Planned(there.keys.map { ConversationChange.Remove(it) }, emptyMap(), 0)
            }
            val message = if (newKey != null) "Aerie state from ${manifest.machine} (new password)" else "Aerie state from ${manifest.machine}"
            remote.push(url, settings.branch, sealed, planned.changes, message)
            store.change {
                if (it.repoUrl != url) it
                else if (it.branch != settings.branch) it.copy(key = newKey ?: it.key)
                else it.copy(lastPushMillis = now, key = newKey ?: it.key, pushedConversations = planned.pushed)
            }
            val sent = planned.changes.count { it !is ConversationChange.Remove }
            return Pushed(snapshot.files.size, sealed.size + planned.bytes, sent, planned.bytes)
        } finally {
            running.value = false
        }
    }
}
