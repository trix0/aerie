package app.tasker.projects.application

import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId

/**
 * Use case: project settings (name, base branch and default agent preset for new workspaces, whether agents get
 * Tasker's own MCP server, the master terminal's preset). Null leaves a value as is.
 */
class UpdateProjectSettings(private val store: ProjectStore) {
    operator fun invoke(
        id: ProjectId,
        name: String? = null,
        baseBranch: String? = null,
        defaultPreset: PresetId? = null,
        shareTasker: Boolean? = null,
        masterPreset: PresetId? = null,
    ): Boolean {
        if (store.projects.value.find(id) == null) return false
        store.change(null) { it.update(id, name, baseBranch, defaultPreset, shareTasker, masterPreset) }
        return true
    }
}
