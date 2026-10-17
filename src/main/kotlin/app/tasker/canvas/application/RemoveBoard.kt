package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.ProjectId

/** Use case: delete a board. Its sessions are stopped by the Sessions feature reacting to BoardRemoved. */
class RemoveBoard(private val canvases: Canvases) {
    operator fun invoke(id: BoardId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.removeBoard(id) }
    }
}
