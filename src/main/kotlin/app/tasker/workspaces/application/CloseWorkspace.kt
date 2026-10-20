package app.tasker.workspaces.application

import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.git.domain.WorkAtRisk
import app.tasker.projects.application.ProjectStore
import app.tasker.sessions.application.StopSession
import app.tasker.shared.kernel.TerminalId
import java.io.File

/**
 * Use case: close a workspace (in any project). The UI first shows [workAtRisk] and asks; on confirm the terminal
 * stops and the worktree and branch are deleted, uncommitted files included. Plain workspaces are just removed.
 * Runs git, so call it off the UI thread.
 */
class CloseWorkspace(
    private val projects: ProjectStore,
    private val git: GitWorktrees,
    private val stopSession: StopSession,
) {
    sealed interface Result {
        /** [warning] says what could not be cleaned up (e.g. the branch is checked out elsewhere and was kept). */
        data class Closed(val warning: String? = null) : Result
        data object NotFound : Result
        /** Nothing was removed; the workspace stays. */
        data class Failed(val reason: String) : Result
    }

    /** What closing would delete. Empty for plain workspaces. Throws [GitException]. */
    fun workAtRisk(id: TerminalId): WorkAtRisk {
        val code = projects.findWorkspace(id)?.second?.code ?: return WorkAtRisk()
        val work = git.workAtRisk(code.repoPath, code.worktreePath, code.branch)
        return work.copy(uncommittedFiles = work.uncommittedFiles.filterNot { isCopyOfRepo(it, code.repoPath, code.worktreePath) })
    }

    /**
     * Whether a `git status` line is an untracked file that is the same as the repository's own copy, e.g. a `.env`
     * Tasker copied into the worktree (project setting "Copy into new worktrees"): deleting it loses nothing.
     */
    private fun isCopyOfRepo(statusLine: String, repo: String, worktree: String): Boolean {
        if (!statusLine.startsWith("?? ") || statusLine.endsWith("\"")) return false // quoted: unusual name, keep it
        val path = statusLine.removePrefix("?? ")
        val copy = File(worktree, path)
        val original = File(repo, path)
        return try {
            copy.isFile && original.isFile && copy.length() == original.length() && copy.readBytes().contentEquals(original.readBytes())
        } catch (_: Exception) {
            false
        }
    }

    operator fun invoke(id: TerminalId): Result {
        val (project, workspace) = projects.findWorkspace(id) ?: return Result.NotFound
        val store = projects.canvasOf(project.id) ?: return Result.NotFound
        val code = workspace.code
        var warning: String? = null
        if (code != null) {
            if (workspace.setup == WorkspaceSetup.Preparing) return Result.Failed("The worktree is still being created. Try again in a moment.")
            stopSession(id) // its process must let go of the folder first
            try {
                git.removeWorktree(code.repoPath, code.worktreePath)
            } catch (e: GitException) {
                return Result.Failed(e.message ?: "git failed")
            }
            try {
                git.deleteBranch(code.repoPath, code.branch)
            } catch (e: GitException) {
                warning = "Branch ${code.branch} was kept: ${e.message}"
            }
        }
        store.change { it.removeWorkspace(id) }
        return Result.Closed(warning)
    }
}
