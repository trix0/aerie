package app.aerie.sync.application

import app.aerie.sync.domain.SyncBranch

/**
 * Use case, the first step of connecting: reach the repository at [url], list its branches and download the snapshot
 * on [branch] (blank: the default branch), if there is one. Needs no password: what it shows comes from git.
 */
class OpenSyncRepository(private val remote: SyncRemote) {
    /** What was found. [branch] is the one used (the default branch's name when none was chosen; null in an empty repository). */
    class Opened(val url: String, val chosenBranch: String?, val branch: String?, val branches: RemoteBranches, val snapshot: RemoteSnapshot?)

    operator fun invoke(url: String, branch: String?): Opened {
        val repo = url.trim().ifEmpty { throw SyncException("Enter the repository's address.") }
        val chosen = try {
            SyncBranch.clean(branch)
        } catch (e: IllegalArgumentException) {
            throw SyncException(e.message ?: "Not a valid branch name.")
        }
        val branches = remote.branches(repo)
        val snapshot = remote.fetch(repo, chosen)
        return Opened(repo, chosen, chosen ?: branches.default, branches, snapshot)
    }
}
