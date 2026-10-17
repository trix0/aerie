package app.tasker.agents.application

import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId

/**
 * Use case, run once at launch: each project that still has an old "default command" gets the preset that runs it
 * as its default preset (see [app.tasker.agents.domain.PresetLibrary.forCommand]), and the command is cleared.
 * Projects that already have a default preset are left alone.
 */
class MigrateDefaultCommands(private val projects: ProjectStore, private val presets: PresetStore) {
    operator fun invoke() {
        val pending = projects.projects.value.projects.filter { it.defaultPresetId == null && it.defaultCommand.isNotBlank() }
        if (pending.isEmpty()) return
        val chosen = LinkedHashMap<ProjectId, PresetId>()
        presets.change { start ->
            pending.fold(start) { library, project ->
                val (next, presetId) = library.forCommand(project.defaultCommand)
                chosen[project.id] = presetId
                next
            }
        }
        projects.change(null) { list -> chosen.entries.fold(list) { acc, (id, preset) -> acc.adoptPreset(id, preset) } }
    }
}
