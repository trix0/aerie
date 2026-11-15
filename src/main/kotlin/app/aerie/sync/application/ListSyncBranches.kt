package app.aerie.sync.application

/** Use case: the branches of a sync repository, to pick the one snapshots are pushed to. */
class ListSyncBranches(private val remote: SyncRemote) {
    operator fun invoke(url: String): RemoteBranches {
        val repo = url.trim().ifEmpty { throw SyncException("Enter the repository's address first.") }
        return remote.branches(repo)
    }
}
