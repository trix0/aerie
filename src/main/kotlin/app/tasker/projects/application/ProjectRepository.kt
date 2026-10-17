package app.tasker.projects.application

import app.tasker.canvas.application.CanvasRepository
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.kernel.ProjectId

/** Port: where the project list and each project's canvas are kept between launches. */
interface ProjectRepository {
    /** The saved projects, after moving an older save into the current layout. Null on a fresh install. */
    fun load(): ProjectList?
    fun save(projects: ProjectList)
    fun canvasOf(id: ProjectId): CanvasRepository
}
