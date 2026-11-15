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
 * Sync to a git repository: where to push ([repoUrl], on [branch], or the repository's default branch when null), what
 * ([parts]) and the [key] once connected with a password. [lastPushMillis] is when this computer last pushed successfully.
 */
data class SyncSettings(
    val repoUrl: String? = null,
    val branch: String? = null,
    val parts: Set<SyncPart> = DEFAULT_PARTS,
    val key: SyncKey? = null,
    val lastPushMillis: Long? = null,
    /**
     * The conversations in the repository and the hash of what was pushed of each (by conversation id), so a push
     * uploads only those that changed. Belongs to the repository and branch: a new one starts empty.
     */
    val pushedConversations: Map<String, String> = emptyMap(),
) {
    companion object {
        /** Everything but the conversations, which can be large and hold work context: those the user ticks. */
        val DEFAULT_PARTS: Set<SyncPart> = SyncPart.entries.toSet() - SyncPart.Conversations
    }

    val connected: Boolean get() = !repoUrl.isNullOrBlank() && key != null

    /** A new repository needs a new password: the old key belongs to the old one. */
    fun withRepo(url: String?): SyncSettings {
        val clean = url?.trim()?.ifEmpty { null }
        return if (clean == repoUrl) this else copy(repoUrl = clean, branch = null, key = null, lastPushMillis = null, pushedConversations = emptyMap())
    }

    /**
     * Pushes go to [name] from now on (blank: the repository's default branch). The key stays: it is the same repository.
     * @throws IllegalArgumentException when [name] is not a usable branch name.
     */
    fun withBranch(name: String?): SyncSettings {
        val clean = SyncBranch.clean(name)
        return if (clean == branch) this else copy(branch = clean, lastPushMillis = null, pushedConversations = emptyMap())
    }

    fun withPart(part: SyncPart, on: Boolean): SyncSettings = copy(parts = if (on) parts + part else parts - part)
}

/** Branch names the sync repository accepts (a safe subset of git's rules). */
object SyncBranch {
    private val allowed = Regex("[A-Za-z0-9._/-]+")

    /** [name] trimmed, or null when blank. @throws IllegalArgumentException when git would refuse it. */
    fun clean(name: String?): String? {
        val n = name?.trim()?.ifEmpty { null } ?: return null
        require(isValid(n)) { "'$n' is not a valid branch name: use letters, digits, '.', '_', '-' and '/'." }
        return n
    }

    fun isValid(name: String): Boolean =
        allowed.matches(name) && !name.startsWith("-") && !name.startsWith(".") && !name.startsWith("/") &&
            !name.endsWith("/") && !name.endsWith(".") && !name.endsWith(".lock") &&
            ".." !in name && "//" !in name && "/." !in name
}
