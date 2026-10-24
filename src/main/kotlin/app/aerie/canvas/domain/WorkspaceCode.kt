package app.aerie.canvas.domain

/** The git side of a workspace: its own branch, checked out in its own worktree folder. */
data class WorkspaceCode(
    /** The main repository the worktree belongs to. */
    val repoPath: String,
    /** Blank while the project's script is still making the workspace (see [slug]). */
    val branch: String,
    /** The branch the workspace's branch was created from. */
    val baseBranch: String,
    val worktreePath: String,
    /** Who made the folder and branch, and so who may delete them. */
    val owner: CodeOwner = CodeOwner.Aerie,
    /**
     * The name the project's own script made this workspace under (always [CodeOwner.External]): the script makes it
     * again when its folder is missing and may remove it when it is closed. Null for every other workspace.
     */
    val slug: String? = null,
) {
    val ownedByAerie: Boolean get() = owner == CodeOwner.Aerie
}

/**
 * Who a workspace's folder and branch belong to. Aerie deletes only what it created: closing an [External]
 * workspace removes it from the canvas and leaves its folder and branch as they are.
 */
enum class CodeOwner {
    /** Aerie created the worktree and branch; closing deletes them (after showing what would be lost). */
    Aerie,
    /** Made outside Aerie (e.g. by a repository's own setup script) and adopted; Aerie never deletes or recreates it. */
    External,
}

/** How far a workspace is in getting its code ready. Only [Ready] workspaces run a terminal. */
sealed interface WorkspaceSetup {
    /** The worktree is being created. */
    data object Preparing : WorkspaceSetup
    data object Ready : WorkspaceSetup
    /** The worktree folder is gone (deleted outside Aerie). It can be recreated or the workspace removed. */
    data object Missing : WorkspaceSetup
    data class Failed(val reason: String) : WorkspaceSetup
}
