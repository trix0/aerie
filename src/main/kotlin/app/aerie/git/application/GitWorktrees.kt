package app.aerie.git.application

import app.aerie.git.domain.Checkout
import app.aerie.git.domain.WorkAtRisk

/** A git command failed; [message] is git's own explanation. */
class GitException(message: String) : RuntimeException(message)

/**
 * Port: the git operations workspaces need. All paths are absolute. Calls block (they run git), so call them
 * off the UI thread. Failures throw [GitException].
 */
interface GitWorktrees {
    /** Top folder of the repository containing [path], or null if [path] is not inside a git repository. */
    fun repoRoot(path: String): String?

    /**
     * The branch new work usually starts from: the remote's default branch (whatever it is called), else the
     * branch currently checked out, else the first local branch. Null for a repository without commits.
     */
    fun defaultBranch(repo: String): String?

    fun localBranches(repo: String): List<String>

    /** What is checked out in the folder containing [path], or null if [path] is not inside a git checkout. */
    fun checkout(path: String): Checkout?

    /** Creates [branch] from [base] and checks it out in a new worktree at [worktreePath]. */
    fun addWorktree(repo: String, worktreePath: String, branch: String, base: String)

    /** Checks out the existing [branch] in a new worktree at [worktreePath] (e.g. after its folder was deleted). */
    fun checkoutWorktree(repo: String, worktreePath: String, branch: String)

    /** What deleting [worktreePath] and [branch] would lose. A missing folder or branch counts as nothing. */
    fun workAtRisk(repo: String, worktreePath: String, branch: String): WorkAtRisk

    /** Removes the worktree, uncommitted files included. Fine if the folder is already gone. */
    fun removeWorktree(repo: String, worktreePath: String)

    /** Deletes the local branch, merged or not. Fine if it does not exist. */
    fun deleteBranch(repo: String, branch: String)
}
