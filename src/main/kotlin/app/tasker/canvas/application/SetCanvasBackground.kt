package app.tasker.canvas.application

import app.tasker.canvas.domain.CanvasBackground
import app.tasker.shared.kernel.ProjectId

/** Use case: change what is drawn behind a project's boards. [project] null means the active one. */
class SetCanvasBackground(private val canvases: Canvases) {
    operator fun invoke(background: CanvasBackground, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setBackground(background) }
    }
}
