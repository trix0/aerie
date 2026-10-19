package app.tasker.workspaces.application

import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.git.domain.Leftover
import app.tasker.git.domain.WorkAtRisk
import app.tasker.shared.kernel.ProjectId
import java.io.File

/**
 * Use case: delete one of a project's leftovers (see [ListLeftovers]): its worktree folder and its branch. Refuses
 * while that would lose work, unless `discardWork`. A folder that is not a git worktree is never deleted (it may hold
 * anything). Runs git, so call it off the UI thread.
 */
class RemoveLeftover(private val list: ListLeftovers, private val git: GitWorktrees) {
    sealed interface Result {
        data class Removed(val leftover: Leftover) : Result
        data class WouldLoseWork(val leftover: Leftover, val work: WorkAtRisk) : Result
        data class NotALeftover(val name: String, val leftovers: List<Leftover>) : Result
        data class NotAWorktree(val folder: String) : Result
        data class Failed(val reason: String) : Result
        /** The project is missing or has no repository. */
        data class NoRepository(val listing: ListLeftovers.Result) : Result
    }

    operator fun invoke(project: ProjectId, name: String, discardWork: Boolean): Result {
        val found = when (val listing = list(project)) {
            is ListLeftovers.Result.Found -> listing
            is ListLeftovers.Result.Failed -> return Result.Failed(listing.reason)
            else -> return Result.NoRepository(listing)
        }
        val leftover = found.leftovers.firstOrNull { it.name == name.trim().removePrefix("tasker/") }
            ?: return Result.NotALeftover(name, found.leftovers)
        val folder = leftover.folder?.let { File(found.worktreesFolder, it) }
        return try {
            if (folder != null && folder.walk().any { it.isFile } && git.repoRoot(folder.path)?.let { File(it) == folder.canonicalFile } != true) {
                return Result.NotAWorktree(folder.path)
            }
            if (!discardWork) {
                val work = git.workAtRisk(found.repo, folder?.path ?: File(found.worktreesFolder, leftover.name).path, leftover.branch.orEmpty())
                if (!work.isEmpty) return Result.WouldLoseWork(leftover, work)
            }
            if (folder != null) git.removeWorktree(found.repo, folder.path)
            if (leftover.branch != null) git.deleteBranch(found.repo, leftover.branch)
            Result.Removed(leftover)
        } catch (e: GitException) {
            Result.Failed(e.message ?: "git failed")
        }
    }
}
