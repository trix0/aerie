package app.tasker.projects.application

import app.tasker.projects.domain.ProjectEvent
import app.tasker.shared.kernel.ProjectId

/** Use case: the user picks another project; its canvas comes on screen, the others keep running. */
class SwitchProject(private val store: ProjectStore) {
    operator fun invoke(id: ProjectId): Boolean {
        if (store.projects.value.find(id) == null) return false
        if (store.projects.value.activeId != id) store.change(ProjectEvent.ProjectSwitched(id)) { it.switchTo(id) }
        return true
    }
}
