package app.tasker.board.application

import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user clicks empty canvas and gets a new titled area there. */
class CreateArea(private val store: BoardStore) {
    operator fun invoke(at: WorldPoint, title: String = "New board"): AreaId {
        val id = AreaId.new()
        store.change { it.createArea(id, title, at) }
        return id
    }
}
