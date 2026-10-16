package app.tasker.board.application

import app.tasker.shared.kernel.AreaId

/** Use case: the user drags an area by its header. Its cards move with it. */
class MoveArea(private val store: BoardStore) {
    /** Applies the drag delta to the current position, so no movement is lost during fast drags. */
    operator fun invoke(id: AreaId, dx: Float, dy: Float) {
        store.change { it.moveAreaBy(id, dx, dy) }
    }

    fun bringToFront(id: AreaId) = store.update { it.bringToFront(id) }
}
