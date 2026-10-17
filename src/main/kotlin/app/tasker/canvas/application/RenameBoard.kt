package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user edits a board's title. [project] null means the active project. */
class RenameBoard(private val canvases: Canvases) {
    operator fun invoke(id: BoardId, title: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.renameBoard(id, title) }
    }
}
