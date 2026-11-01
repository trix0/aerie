package app.aerie.sync.application

/**
 * Use case: a new password for the next copies, on a connected computer; the old one is not needed (this computer
 * holds the key). It pushes at once, sealed with the new password, so the repository never holds a copy that only the
 * old one opens after this. Older copies in the repository's history keep their old password.
 */
class ChangeSyncPassword(private val store: SyncStore, private val cipher: SyncCipher, private val push: PushState) {
    operator fun invoke(newPassword: CharArray): PushState.Pushed {
        if (newPassword.isEmpty()) throw SyncException("Choose a password.")
        if (!store.settings.value.connected) throw SyncException("Connect first: the password is changed from a connected computer.")
        val key = cipher.newKey(newPassword)
        newPassword.fill(' ')
        return push(newKey = key)
    }
}
