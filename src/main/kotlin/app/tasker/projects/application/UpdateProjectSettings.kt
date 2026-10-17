package app.tasker.projects.application

import app.tasker.shared.kernel.ProjectId

/** Use case: project settings (name, base branch for new workspaces, default command). Null leaves a value as is. */
class UpdateProjectSettings(private val store: ProjectStore) {
    operator fun invoke(id: ProjectId, name: String? = null, baseBranch: String? = null, defaultCommand: String? = null): Boolean {
        if (store.projects.value.find(id) == null) return false
        store.change(null) { it.update(id, name, baseBranch, defaultCommand) }
        return true
    }
}
