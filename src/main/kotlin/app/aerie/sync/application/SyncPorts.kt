package app.aerie.sync.application

import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncKey
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import app.aerie.sync.domain.SyncSnapshot

/** Something the user can fix went wrong while syncing (no git, no access to the repository, wrong password…). */
open class SyncException(message: String) : Exception(message)

class WrongPassword : SyncException("Wrong password: this snapshot was encrypted with another one.")

/** Port: where the sync settings are kept on this computer. */
interface SyncSettingsRepository {
    fun load(): SyncSettings
    fun save(settings: SyncSettings)
}

/** Port: password-based encryption of a snapshot. The sealed bytes carry the salt and rounds the key was made with. */
interface SyncCipher {
    fun newKey(password: CharArray): SyncKey

    /** The key [password] gives for [sealed] (with the salt and rounds it was sealed with). */
    fun keyFor(password: CharArray, sealed: ByteArray): SyncKey

    fun seal(key: SyncKey, plain: ByteArray): ByteArray

    /** @throws WrongPassword when [key] does not open [sealed]. */
    fun open(key: SyncKey, sealed: ByteArray): ByteArray
}

/** Port: a snapshot as bytes and back. */
interface SnapshotCodec {
    fun encode(snapshot: SyncSnapshot): ByteArray
    fun decode(bytes: ByteArray): SyncSnapshot
}

/** Port: the git repository the sealed snapshot is pushed to and fetched from. */
interface SyncRemote {
    /**
     * The sealed snapshot on [branch] of the repository at [url] (null branch: its default branch), or null when nothing
     * was pushed there yet (also when the branch does not exist).
     */
    fun fetch(url: String, branch: String?): ByteArray?

    /** Commits [sealed] on [branch] (null: the default branch) and pushes it; a missing branch is created. */
    fun push(url: String, branch: String?, sealed: ByteArray, message: String)

    /** The branches the repository at [url] has, and which one is its default (null when it has none yet). */
    fun branches(url: String): RemoteBranches
}

data class RemoteBranches(val names: List<String>, val default: String?)

/** Port: Aerie's saved files in the app-data folder, and restores waiting for the next start. */
interface StateFiles {
    /** Every saved file, by path relative to the app-data folder ('/'-separated). */
    fun readAll(): Map<String, ByteArray>

    /** Keeps [files] to replace the [parts] they belong to when Aerie starts next (the running Aerie would save over them). */
    fun stage(parts: Set<SyncPart>, files: Map<String, ByteArray>)

    /** Whether a staged restore waits for the next start. */
    fun hasStaged(): Boolean

    fun home(): HomeRewrite.Home

    fun machine(): String
}
