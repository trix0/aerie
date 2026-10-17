package app.tasker.projects.application

import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectEvent
import app.tasker.shared.kernel.ProjectId
import java.io.File

/**
 * Use case: "Add project…" with a folder inside a git repository. The project is named after the repository
 * and starts from its detected default branch. Adding a repository that is already a project just opens it.
 * Runs git, so call it off the UI thread.
 */
class AddProject(private val store: ProjectStore, private val git: GitWorktrees) {
    sealed interface Result {
        data class Added(val id: ProjectId) : Result
        data class AlreadyAdded(val id: ProjectId) : Result
        data object NotARepository : Result
    }

    operator fun invoke(folder: String): Result {
        val root = git.repoRoot(folder) ?: return Result.NotARepository
        store.projects.value.projects.firstOrNull { it.repoPath != null && samePath(it.repoPath, root) }?.let { existing ->
            store.change(ProjectEvent.ProjectSwitched(existing.id)) { it.switchTo(existing.id) }
            return Result.AlreadyAdded(existing.id)
        }
        val base = try { git.defaultBranch(root) } catch (e: GitException) { null }
        val id = ProjectId.new()
        store.change(ProjectEvent.ProjectAdded(id)) { it.add(Project(id, File(root).name, root, base)) }
        return Result.Added(id)
    }

    private fun samePath(a: String, b: String) = File(a).canonicalPath == File(b).canonicalPath
}
