package app.aerie.git.domain

/** A git checkout on disk: a repository's main folder or one of its worktrees. Paths are absolute. */
data class Checkout(
    /** The checkout's top folder. */
    val root: String,
    /** The branch checked out there; null when HEAD is detached. */
    val branch: String?,
    /** The repository's main folder (the same as [root] unless this is a worktree). */
    val mainRepo: String,
)
