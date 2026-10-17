package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user clicks empty canvas and gets a new titled board there. */
class CreateBoard(private val canvases: Canvases) {
    operator fun invoke(at: WorldPoint, title: String = "New board"): BoardId {
        val id = BoardId.new()
        canvases.active.change { it.createBoard(id, title, at) }
        return id
    }
}
