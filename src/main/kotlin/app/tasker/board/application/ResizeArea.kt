package app.tasker.board.application

import app.tasker.board.domain.BoardChange
import app.tasker.board.domain.Edges
import app.tasker.board.domain.SnapGuide
import app.tasker.board.domain.Snapping
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.WorldRect

/** Use case: the user drags any edge or corner of an area. Moving edges snap to nearby areas. */
class ResizeArea(private val store: BoardStore) {

    /**
     * [start] is the area's rectangle when the drag began, (dx, dy) the total pointer movement in board units.
     * Returns the guide lines to draw.
     */
    fun drag(id: AreaId, start: WorldRect, edges: Edges, dx: Float, dy: Float, threshold: Float): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        store.change { board ->
            val area = board.area(id) ?: return@change BoardChange.none(board)
            val min = area.minimumSize
            val raw = edges.resize(start, dx, dy, min.width, min.height)
            val others = board.areas.filter { it.id != id }.map { it.bounds }
            val snap = Snapping.resize(raw, edges, others, threshold, min.width, min.height)
            guides = snap.guides
            board.setAreaBounds(id, snap.rect)
        }
        return guides
    }

    operator fun invoke(id: AreaId, dw: Float, dh: Float) {
        store.change { it.resizeAreaBy(id, dw, dh) }
    }
}
