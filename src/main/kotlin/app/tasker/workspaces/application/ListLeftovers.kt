package app.tasker.workspaces.application

import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.git.domain.Leftover
import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.ProjectId
import java.io.File

/**
 * Use case: the branches named `tasker/<name>` and worktree folders of a project's repository that no workspace uses (in any
 * project on the same repository), so they can be cleaned up. Runs git, so call it off the UI thread.
 */
class ListLeftovers(private val projects: ProjectStore, private val git: GitWorktrees) {
    sealed interface Result {
        data class Found(val repo: String, val worktreesFolder: String, val leftovers: List<Leftover>) : Result
        data object PlainProject : Result
        data object ProjectNotFound : Result
        data class Failed(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId): Result {
        val project = projects.projects.value.find(id) ?: return Result.ProjectNotFound
        val repo = project.repoPath ?: return Result.PlainProject
        val folder = CreateWorkspace.worktreesFolder(repo)
        val used = projects.all().flatMap { (_, store) -> store.canvas.value.allWorkspaces }.mapNotNull { it.code }
            .filter { File(it.repoPath).absoluteFile == File(repo).absoluteFile }
        return try {
            Result.Found(
                repo,
                folder.path,
                Leftover.find(
                    branches = git.localBranches(repo),
                    folders = folder.listFiles().orEmpty().filter { it.isDirectory }.map { it.name },
                    usedBranches = used.map { it.branch }.toSet(),
                    usedFolders = used.map { File(it.worktreePath).name }.toSet(),
                ),
            )
        } catch (e: GitException) {
            Result.Failed(e.message ?: "git failed")
        }
    }
}
