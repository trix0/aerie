package app.aerie.sync.domain

/**
 * The key snapshots are encrypted with, derived from the user's password and [salt] ([iterations] rounds). The
 * password itself is never kept. The key stays on this computer only, next to the very files it protects in the
 * repository, so keeping it adds no exposure: whoever can read it can read Aerie's own files already.
 */
class SyncKey(val salt: ByteArray, val iterations: Int, val secret: ByteArray) {
    override fun equals(other: Any?) =
        other is SyncKey && salt.contentEquals(other.salt) && iterations == other.iterations && secret.contentEquals(other.secret)

    override fun hashCode() = salt.contentHashCode() * 31 + iterations

    override fun toString() = "SyncKey(…)"
}

/**
 * Sync to a git repository: where to push ([repoUrl]), what ([parts]) and the [key] once connected with a password.
 * [lastPushMillis] is when this computer last pushed successfully.
 */
data class SyncSettings(
    val repoUrl: String? = null,
    val parts: Set<SyncPart> = SyncPart.entries.toSet(),
    val key: SyncKey? = null,
    val lastPushMillis: Long? = null,
) {
    val connected: Boolean get() = !repoUrl.isNullOrBlank() && key != null

    /** A new repository needs a new password: the old key belongs to the old one. */
    fun withRepo(url: String?): SyncSettings {
        val clean = url?.trim()?.ifEmpty { null }
        return if (clean == repoUrl) this else copy(repoUrl = clean, key = null, lastPushMillis = null)
    }

    fun withPart(part: SyncPart, on: Boolean): SyncSettings = copy(parts = if (on) parts + part else parts - part)
}
