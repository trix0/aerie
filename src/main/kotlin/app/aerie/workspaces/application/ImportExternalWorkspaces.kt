package app.aerie.workspaces.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId

/**
 * Use case: add workspaces made outside Aerie (found by [FindExternalWorkspaces]) to a board as external workspaces,
 * titled by their folder's name, each running [preset] (the project's default if null). Runs git, so call it off the
 * UI thread.
 */
class ImportExternalWorkspaces(private val find: FindExternalWorkspaces, private val create: CreateWorkspace) {
    sealed interface Result {
        /** [skipped] maps names that were asked for but not imported to why. */
        data class Imported(val workspaces: List<Pair<String, TerminalId>>, val skipped: Map<String, String>) : Result
        data class NotListed(val listing: FindExternalWorkspaces.Result) : Result
    }

    /** Imports the workspaces named in [names], or with null every one that can be. */
    operator fun invoke(project: ProjectId, board: BoardId, names: List<String>? = null, preset: PresetId? = null): Result {
        val listing = when (val result = find(project)) {
            is FindExternalWorkspaces.Result.Listed -> result
            else -> return Result.NotListed(result)
        }
        val wanted = names?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val imported = mutableListOf<Pair<String, TerminalId>>()
        val skipped = linkedMapOf<String, String>()
        for (found in listing.workspaces) {
            if (wanted != null && wanted.none { it.equals(found.name, ignoreCase = true) }) continue
            when {
                found.onCanvas != null -> skipped[found.name] = "already the workspace “${found.onCanvas}”"
                found.problem != null -> skipped[found.name] = found.problem
                else -> when (val result = create(CreateWorkspace.Input(board, found.name, preset, existingFolder = found.checkout, project = project))) {
                    is CreateWorkspace.Result.Created -> imported += found.name to result.id
                    is CreateWorkspace.Result.Failed -> skipped[found.name] = result.reason
                    CreateWorkspace.Result.BoardNotFound -> return Result.Imported(imported, skipped + (found.name to "the board no longer exists"))
                    CreateWorkspace.Result.ProjectNotFound -> return Result.NotListed(FindExternalWorkspaces.Result.ProjectNotFound)
                    CreateWorkspace.Result.NoBaseBranch -> skipped[found.name] = "no base branch" // not returned for existing folders
                }
            }
        }
        wanted?.filter { name -> listing.workspaces.none { it.name.equals(name, ignoreCase = true) } }
            ?.forEach { skipped[it] = "no such workspace in ${listing.folder}" }
        return Result.Imported(imported, skipped)
    }
}
