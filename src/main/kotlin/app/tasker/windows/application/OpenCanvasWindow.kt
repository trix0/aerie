package app.tasker.windows.application

import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.ProjectId

/** Use case: "New window": another canvas window opens, showing [project] (e.g. to put a second project on another monitor). */
class OpenCanvasWindow(private val projects: ProjectStore, private val windows: CanvasWindows) {
    operator fun invoke(project: ProjectId): CanvasWindow? {
        if (projects.projects.value.find(project) == null) return null
        return windows.add(project)
    }
}
