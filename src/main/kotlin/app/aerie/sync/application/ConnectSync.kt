package app.aerie.sync.application

/**
 * Use case: connect this computer to the chosen repository with a password. When the repository already holds a
 * snapshot, the password must be the one it was made with (it is checked by opening it); otherwise a new key is made.
 */
class ConnectSync(private val store: SyncStore, private val remote: SyncRemote, private val cipher: SyncCipher) {
    /** @return whether the repository already held a snapshot. */
    operator fun invoke(password: CharArray): Boolean {
        if (password.isEmpty()) throw SyncException("Choose a password.")
        val settings = store.settings.value
        val url = settings.repoUrl ?: throw SyncException("Choose a repository first.")
        val existing = remote.fetch(url, settings.branch)?.sealed
        val key = if (existing != null) cipher.keyFor(password, existing).also { cipher.open(it, existing) } else cipher.newKey(password)
        password.fill(' ')
        store.change { if (it.repoUrl == url) it.copy(key = key) else it }
        return existing != null
    }
}
