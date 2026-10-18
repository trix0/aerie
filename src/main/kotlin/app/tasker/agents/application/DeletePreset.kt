package app.tasker.agents.application

import app.tasker.shared.kernel.PresetId

/**
 * Use case: delete an agent preset. Shell cannot be deleted. Projects that used it as their default start Shell
 * instead; running workspaces keep their command.
 */
class DeletePreset(private val store: PresetStore) {
    operator fun invoke(id: PresetId): Boolean {
        if (!store.library.value.canRemove(id)) return false
        store.change { it.remove(id) }
        return true
    }
}
