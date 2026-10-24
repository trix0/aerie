package app.aerie.workspaces.application

import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.projects.application.ProjectStore
import app.aerie.shared.kernel.ProjectId
import java.io.File

/**
 * Use case: the workspaces made outside Aerie in a project's workspaces folder (see `ExternalWorkspaces`), each with
 * the checkout its terminal would start in and whether it already is a workspace (in any project), so they can be
 * imported with [ImportExternalWorkspaces]. Runs git, so call it off the UI thread.
 */
class FindExternalWorkspaces(private val projects: ProjectStore, private val git: GitWorktrees) {
    /** One folder that holds the marker. */
    data class Found(
        /** The workspace folder's name, e.g. the slug a setup script gave it. */
        val name: String,
        val folder: String,
        /** The checkout the terminal starts in. */
        val checkout: String,
        val branch: String?,
        /** Title of the workspace already using [checkout], if any. */
        val onCanvas: String? = null,
        /** Why it cannot be imported (e.g. [checkout] is no git checkout); null if it can. */
        val problem: String? = null,
    ) {
        val importable: Boolean get() = onCanvas == null && problem == null
    }

    sealed interface Result {
        data class Listed(val folder: String, val workspaces: List<Found>) : Result
        /** The project does not say where its external workspaces are. */
        data object NotSet : Result
        data object ProjectNotFound : Result
        data class Failed(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId): Result {
        val project = projects.projects.value.find(id) ?: return Result.ProjectNotFound
        val settings = project.externalWorkspaces ?: return Result.NotSet
        val folder = resolve(settings.folder, project.repoPath)
            ?: return Result.Failed("“${settings.folder}” is relative, but ${project.name} has no repository: give a full path.")
        if (!folder.isDirectory) return Result.Failed("There is no folder ${folder.path}.")
        val used = projects.all().flatMap { (_, store) -> store.canvas.value.allWorkspaces }
            .mapNotNull { w -> w.code?.let { File(it.worktreePath).canonicalPath to w.title } }.toMap()
        val found = folder.listFiles().orEmpty()
            .filter { it.isDirectory && (settings.marker.isEmpty() || File(it, settings.marker).isFile) }
            .sortedBy { it.name.lowercase() }
            .map { dir ->
                val start = if (settings.startIn.isEmpty()) dir else File(dir, settings.startIn)
                if (!start.isDirectory) return@map Found(dir.name, dir.path, start.path, null, problem = "It has no folder ${settings.startIn}.")
                val checkout = try {
                    git.checkout(start.path)
                } catch (e: GitException) {
                    return@map Found(dir.name, dir.path, start.path, null, problem = e.message ?: "git failed")
                }
                if (checkout == null) Found(dir.name, dir.path, start.path, null, problem = "${start.path} is not a git checkout.")
                else Found(dir.name, dir.path, checkout.root, checkout.branch, onCanvas = used[File(checkout.root).canonicalPath])
            }
        return Result.Listed(folder.path, found)
    }

    companion object {
        /** [path] as a folder: `~` is the home folder, a relative path is relative to [repo] (null if there is none). */
        fun resolve(path: String, repo: String?): File? {
            val file = when {
                path == "~" || path.startsWith("~/") -> File(System.getProperty("user.home"), path.drop(1).trimStart('/'))
                File(path).isAbsolute -> File(path)
                repo == null -> return null
                else -> File(repo, path)
            }
            return file.toPath().normalize().toFile()
        }
    }
}
