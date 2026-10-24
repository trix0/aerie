package app.aerie.canvas.application

import app.aerie.canvas.domain.SnapGuide
import app.aerie.canvas.domain.Snapping
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.WorldPoint

/** Use case: the user drags a board by its header. Its workspaces move with it; edges snap to nearby boards and notes. */
class MoveBoard(private val canvases: Canvases) {

    /**
     * Moves the board so its unsnapped top-left would be [rawOrigin] (drag start + total pointer movement),
     * snapping within [threshold] canvas units. Returns the guide lines to draw.
     */
    fun dragTo(id: BoardId, rawOrigin: WorldPoint, threshold: Float, project: ProjectId? = null): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        canvases.of(project)?.change { canvas ->
            val board = canvas.board(id) ?: return@change app.aerie.canvas.domain.CanvasChange.none(canvas)
            val others = canvas.boards.filter { it.id != id }.map { it.bounds } + canvas.notes.map { it.bounds }
            val snap = Snapping.move(board.bounds.movedTo(rawOrigin), others, threshold)
            guides = snap.guides
            canvas.moveBoard(id, snap.rect.origin)
        }
        return guides
    }

    /** Moves by a delta (no snapping); used by the API. */
    operator fun invoke(id: BoardId, dx: Float, dy: Float) {
        canvases.active.change { it.moveBoardBy(id, dx, dy) }
    }

    fun bringToFront(id: BoardId, project: ProjectId? = null) = canvases.of(project)?.update { it.bringToFront(id) }
}
