package app.aerie.workspaces.application

import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.projects.application.ProjectStore
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the branches a new workspace can start from, and which one is picked by default (the project's base
 * branch, else the one detected from the repo). Runs git, so call it off the UI thread.
 */
class ListBranches(private val projects: ProjectStore, private val git: GitWorktrees) {
    sealed interface Result {
        data class Branches(val branches: List<String>, val default: String?) : Result
        /** The project has no repository: its workspaces are plain terminals. */
        data object PlainProject : Result
        data object ProjectNotFound : Result
        data class Failed(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId = projects.projects.value.activeId): Result {
        val project = projects.projects.value.find(id) ?: return Result.ProjectNotFound
        val repo = project.repoPath ?: return Result.PlainProject
        return try {
            val branches = git.localBranches(repo)
            Result.Branches(branches, project.baseBranch ?: git.defaultBranch(repo))
        } catch (e: GitException) {
            Result.Failed(e.message ?: "git failed")
        }
    }
}
