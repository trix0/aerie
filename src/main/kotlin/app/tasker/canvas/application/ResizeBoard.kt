package app.tasker.canvas.application

import app.tasker.canvas.domain.CanvasChange
import app.tasker.canvas.domain.Edges
import app.tasker.canvas.domain.SnapGuide
import app.tasker.canvas.domain.Snapping
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.WorldRect

/** Use case: the user drags any edge or corner of a board. Moving edges snap to nearby boards. */
class ResizeBoard(private val canvases: Canvases) {

    /**
     * [start] is the board's rectangle when the drag began, (dx, dy) the total pointer movement in canvas units.
     * Returns the guide lines to draw.
     */
    fun drag(id: BoardId, start: WorldRect, edges: Edges, dx: Float, dy: Float, threshold: Float, project: ProjectId? = null): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        canvases.of(project)?.change { canvas ->
            val board = canvas.board(id) ?: return@change CanvasChange.none(canvas)
            val min = board.minimumSize
            val raw = edges.resize(start, dx, dy, min.width, min.height)
            val others = canvas.boards.filter { it.id != id }.map { it.bounds }
            val snap = Snapping.resize(raw, edges, others, threshold, min.width, min.height)
            guides = snap.guides
            canvas.setBoardBounds(id, snap.rect)
        }
        return guides
    }

    operator fun invoke(id: BoardId, dw: Float, dh: Float) {
        canvases.active.change { it.resizeBoardBy(id, dw, dh) }
    }
}
