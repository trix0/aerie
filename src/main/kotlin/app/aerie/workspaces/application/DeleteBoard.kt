package app.aerie.workspaces.application

import app.aerie.canvas.domain.Workspace
import app.aerie.git.application.GitException
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.application.ProjectStore
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: delete a board together with its workspaces. Git workspaces are closed one by one like [CloseWorkspace]
 * (worktree and branch deleted), so the UI first shows [workAtRisk] for all of them and asks once. Plain terminals
 * and external workspaces (folder and branch made outside Aerie, which stay as they are) stop when the board is removed.
 * Runs git, so call it off the UI thread.
 */
class DeleteBoard(private val projects: ProjectStore, private val closeWorkspace: CloseWorkspace) {
    sealed interface Result {
        /** [warnings] say what could not be cleaned up (e.g. branches that were kept). */
        data class Deleted(val warnings: List<String> = emptyList()) : Result
        data object NotFound : Result
        /** The board stays, without the workspaces closed before [workspace] failed. */
        data class Failed(val workspace: String, val reason: String) : Result
    }

    /** One git workspace on the board and what closing it would delete, or why that could not be checked. */
    data class Risk(val workspace: Workspace, val work: WorkAtRisk?, val error: String? = null)

    /** What deleting the board would delete, for each of its git workspaces Aerie made (external ones are kept). */
    fun workAtRisk(id: BoardId, project: ProjectId? = null): List<Risk> {
        val board = projects.of(project)?.canvas?.value?.board(id) ?: return emptyList()
        return board.workspaces.filter { it.code?.ownedByAerie == true }.map { workspace ->
            try {
                Risk(workspace, closeWorkspace.workAtRisk(workspace.id))
            } catch (e: GitException) {
                Risk(workspace, null, e.message ?: "git failed")
            }
        }
    }

    operator fun invoke(id: BoardId, project: ProjectId? = null): Result {
        val store = projects.of(project) ?: return Result.NotFound
        val board = store.canvas.value.board(id) ?: return Result.NotFound
        val warnings = mutableListOf<String>()
        for (workspace in board.workspaces.filter { it.code?.ownedByAerie == true }) {
            when (val result = closeWorkspace(workspace.id)) {
                is CloseWorkspace.Result.Closed -> result.warning?.let(warnings::add)
                CloseWorkspace.Result.NotFound -> Unit
                is CloseWorkspace.Result.Failed -> return Result.Failed(workspace.title, result.reason)
            }
        }
        store.change { it.removeBoard(id) }
        return Result.Deleted(warnings)
    }
}
