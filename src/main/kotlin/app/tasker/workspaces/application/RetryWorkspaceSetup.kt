package app.tasker.workspaces.application

import app.tasker.canvas.domain.Canvas
import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: Retry on a workspace whose worktree could not be created, or Recreate on one whose folder is gone.
 * The worktree is made again (on the same branch if it still exists) and the terminal starts once it is ready.
 */
class RetryWorkspaceSetup(private val projects: ProjectStore, private val setup: WorktreeSetup) {
    operator fun invoke(id: TerminalId): Boolean {
        val (project, _) = projects.findWorkspace(id) ?: return false
        val store = projects.canvasOf(project.id) ?: return false
        var before: Canvas? = null
        val change = store.change { canvas -> before = canvas; canvas.prepareWorkspaceAgain(id) }
        if (change.canvas == before) return false // not Failed or Missing
        setup.prepareInBackground(store, id)
        return true
    }
}
