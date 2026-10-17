package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user clicks empty canvas (or "+ New board" in the sidebar) and gets a new titled board. */
class CreateBoard(private val canvases: Canvases) {
    operator fun invoke(at: WorldPoint, title: String = "New board"): BoardId {
        val id = BoardId.new()
        canvases.active.change { it.createBoard(id, title, at) }
        return id
    }

    /** Creates the board next to the existing ones, where it covers nothing. */
    fun atFreeSpot(title: String = "New board"): BoardId {
        val id = BoardId.new()
        canvases.active.change { it.createBoard(id, title, it.freeSpotForBoard()) }
        return id
    }
}
