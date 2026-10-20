package app.tasker.workspaces.application

import app.tasker.canvas.application.CanvasStore
import app.tasker.canvas.domain.WorkspaceCode
import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * Puts a Preparing workspace's worktree in place, in the background, then marks the workspace Ready (its terminal
 * starts) or Failed with git's reason. A new worktree also gets the project's untracked files (e.g. `.env`). Shared by
 * creating, retrying, recreating and the check on launch.
 */
class WorktreeSetup(
    private val git: GitWorktrees,
    private val scope: CoroutineScope,
    private val io: CoroutineContext = Dispatchers.IO,
    /** The untracked files a repository's new worktrees get (its project's `copyIntoWorktrees`). */
    private val copiesFor: (repoPath: String) -> List<String> = { emptyList() },
) {
    fun prepareInBackground(store: CanvasStore, id: TerminalId): Job = scope.launch(io) { prepare(store, id) }

    private fun prepare(store: CanvasStore, id: TerminalId) {
        val workspace = store.canvas.value.findWorkspace(id)?.second ?: return
        val code = workspace.code ?: return
        if (workspace.setup != WorkspaceSetup.Preparing) return
        val error = try {
            ensureWorktree(code)
            null
        } catch (e: GitException) {
            e.message ?: "git failed"
        }
        store.change { if (error == null) it.markWorkspaceReady(id) else it.markWorkspaceFailed(id, error) }
    }

    /** Uses the folder if it already is the worktree (e.g. after a crash), else checks the branch out or creates it. */
    private fun ensureWorktree(code: WorkspaceCode) {
        val folder = File(code.worktreePath)
        if (folder.isDirectory) {
            val root = git.repoRoot(folder.path)
            if (root != null && File(root).canonicalPath == folder.canonicalPath) return
            throw GitException("The folder ${folder.path} already exists and is not this workspace's worktree. Move it away and retry.")
        }
        if (code.branch in git.localBranches(code.repoPath)) {
            git.checkoutWorktree(code.repoPath, code.worktreePath, code.branch)
        } else {
            git.addWorktree(code.repoPath, code.worktreePath, code.branch, code.baseBranch)
        }
        val problems = CopyIntoWorktree.run(File(code.repoPath), folder, copiesFor(code.repoPath))
        if (problems.isNotEmpty()) System.err.println("Tasker: could not copy into ${folder.path}: ${problems.joinToString("; ")}")
    }
}
