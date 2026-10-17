package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId

/** Use case: the user edits a board's title. */
class RenameBoard(private val canvases: Canvases) {
    operator fun invoke(id: BoardId, title: String) {
        canvases.active.change { it.renameBoard(id, title) }
    }
}
