package app.tasker.projects.application

import app.tasker.projects.domain.ProjectEvent
import app.tasker.shared.kernel.ProjectId

/**
 * Use case: forget a project. Its terminals stop; its repository, worktrees and branches are left untouched.
 * The last project cannot be removed.
 */
class RemoveProject(private val store: ProjectStore) {
    operator fun invoke(id: ProjectId): Boolean {
        if (!store.projects.value.canRemove(id)) return false
        val terminals = store.canvasOf(id)?.canvas?.value?.allWorkspaces?.map { it.id } ?: emptyList()
        store.change(ProjectEvent.ProjectRemoved(id, terminals)) { it.remove(id) }
        return true
    }
}
