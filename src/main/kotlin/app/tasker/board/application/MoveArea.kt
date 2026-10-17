package app.tasker.board.application

import app.tasker.board.domain.SnapGuide
import app.tasker.board.domain.Snapping
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user drags an area by its header. Its cards move with it; edges snap to nearby areas. */
class MoveArea(private val store: BoardStore) {

    /**
     * Moves the area so its unsnapped top-left would be [rawOrigin] (drag start + total pointer movement),
     * snapping within [threshold] board units. Returns the guide lines to draw.
     */
    fun dragTo(id: AreaId, rawOrigin: WorldPoint, threshold: Float): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        store.change { board ->
            val area = board.area(id) ?: return@change app.tasker.board.domain.BoardChange.none(board)
            val others = board.areas.filter { it.id != id }.map { it.bounds }
            val snap = Snapping.move(area.bounds.movedTo(rawOrigin), others, threshold)
            guides = snap.guides
            board.moveArea(id, snap.rect.origin)
        }
        return guides
    }

    /** Moves by a delta (no snapping); used by the API. */
    operator fun invoke(id: AreaId, dx: Float, dy: Float) {
        store.change { it.moveAreaBy(id, dx, dy) }
    }

    fun bringToFront(id: AreaId) = store.update { it.bringToFront(id) }
}
