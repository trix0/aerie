package app.tasker.canvas.application

import app.tasker.canvas.domain.CanvasChange
import app.tasker.canvas.domain.Edges
import app.tasker.canvas.domain.Note
import app.tasker.canvas.domain.SnapGuide
import app.tasker.canvas.domain.Snapping
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize

/** Use case: the user drags an edge or corner of a note. Moving edges snap to nearby boards and notes. */
class ResizeNote(private val canvases: Canvases) {

    /**
     * [start] is the note's rectangle when the drag began, (dx, dy) the total pointer movement in canvas units.
     * Returns the guide lines to draw.
     */
    fun drag(id: NoteId, start: WorldRect, edges: Edges, dx: Float, dy: Float, threshold: Float, project: ProjectId? = null): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        canvases.of(project)?.change { canvas ->
            if (canvas.note(id) == null) return@change CanvasChange.none(canvas)
            val min = Note.MIN_SIZE
            val raw = edges.resize(start, dx, dy, min.width, min.height)
            val others = canvas.boards.map { it.bounds } + canvas.notes.filter { it.id != id }.map { it.bounds }
            val snap = Snapping.resize(raw, edges, others, threshold, min.width, min.height)
            guides = snap.guides
            canvas.setNoteBounds(id, snap.rect)
        }
        return guides
    }

    /** Sets the size, keeping the top-left corner; used by the API. */
    operator fun invoke(id: NoteId, size: WorldSize, project: ProjectId? = null) {
        canvases.of(project)?.change { canvas ->
            val note = canvas.note(id) ?: return@change CanvasChange.none(canvas)
            canvas.setNoteBounds(id, note.bounds.resizedTo(size))
        }
    }
}
