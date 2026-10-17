package app.tasker.canvas.application

import app.tasker.canvas.domain.BoardLayout
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.ProjectId

/** Use case: tidy a board's terminals into rows, once or permanently (auto-arrange). [project] null means the active one. */
class ArrangeBoard(private val canvases: Canvases) {
    fun now(id: BoardId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.arrangeBoard(id) }
    }

    fun setAutoArrange(id: BoardId, enabled: Boolean, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setBoardLayout(id, if (enabled) BoardLayout.Grid else BoardLayout.Free) }
    }
}
