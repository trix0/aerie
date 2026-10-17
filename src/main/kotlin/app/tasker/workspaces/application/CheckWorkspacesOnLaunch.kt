package app.tasker.workspaces.application

import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.projects.application.ProjectStore
import java.io.File

/**
 * Use case: on launch, bring every project's workspaces in line with the disk. A ready workspace whose worktree
 * folder is gone becomes Missing (its terminal does not start); one left Preparing by a crash, or a Missing one whose
 * folder is back, is prepared again in the background.
 */
class CheckWorkspacesOnLaunch(private val projects: ProjectStore, private val setup: WorktreeSetup) {
    /** Marks missing worktrees, then calls [startTerminals] (which only sees ready workspaces), then resumes setups. */
    operator fun invoke(startTerminals: () -> Unit) {
        val resume = projects.all().flatMap { (_, store) ->
            store.canvas.value.allWorkspaces.filter { it.code != null }.mapNotNull { workspace ->
                val present = File(workspace.code!!.worktreePath).isDirectory
                when {
                    workspace.setup == WorkspaceSetup.Ready && !present -> {
                        store.change { it.markWorkspaceMissing(workspace.id) }
                        null
                    }
                    workspace.setup == WorkspaceSetup.Preparing -> store to workspace.id
                    workspace.setup == WorkspaceSetup.Missing && present -> {
                        store.change { it.prepareWorkspaceAgain(workspace.id) }
                        store to workspace.id
                    }
                    else -> null
                }
            }
        }
        startTerminals()
        resume.forEach { (store, id) -> setup.prepareInBackground(store, id) }
    }
}
