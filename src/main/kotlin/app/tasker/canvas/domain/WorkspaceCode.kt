package app.tasker.canvas.domain

/** The git side of a workspace: its own branch, checked out in its own worktree folder. */
data class WorkspaceCode(
    /** The main repository the worktree belongs to. */
    val repoPath: String,
    val branch: String,
    /** The branch the workspace's branch was created from. */
    val baseBranch: String,
    val worktreePath: String,
)

/** How far a workspace is in getting its code ready. Only [Ready] workspaces run a terminal. */
sealed interface WorkspaceSetup {
    /** The worktree is being created. */
    data object Preparing : WorkspaceSetup
    data object Ready : WorkspaceSetup
    /** The worktree folder is gone (deleted outside Tasker). It can be recreated or the workspace removed. */
    data object Missing : WorkspaceSetup
    data class Failed(val reason: String) : WorkspaceSetup
}
