package app.aerie.projects.application

import app.aerie.canvas.application.CanvasRepository
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.kernel.ProjectId

/** Port: where the project list and each project's canvas are kept between launches. */
interface ProjectRepository {
    /** The saved projects, or null on a fresh install (or when the file could not be read). */
    fun load(): ProjectList?
    fun save(projects: ProjectList)
    fun canvasOf(id: ProjectId): CanvasRepository
}
