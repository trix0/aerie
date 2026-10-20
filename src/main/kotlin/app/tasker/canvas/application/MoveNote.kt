package app.tasker.canvas.application

import app.tasker.canvas.domain.CanvasChange
import app.tasker.canvas.domain.SnapGuide
import app.tasker.canvas.domain.Snapping
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user drags a note. Its edges snap to nearby boards and notes. */
class MoveNote(private val canvases: Canvases) {

    /**
     * Moves the note so its unsnapped top-left would be [rawOrigin] (drag start + total pointer movement),
     * snapping within [threshold] canvas units. Returns the guide lines to draw.
     */
    fun dragTo(id: NoteId, rawOrigin: WorldPoint, threshold: Float, project: ProjectId? = null): List<SnapGuide> {
        var guides = emptyList<SnapGuide>()
        canvases.of(project)?.change { canvas ->
            val note = canvas.note(id) ?: return@change CanvasChange.none(canvas)
            val others = canvas.boards.map { it.bounds } + canvas.notes.filter { it.id != id }.map { it.bounds }
            val snap = Snapping.move(note.bounds.movedTo(rawOrigin), others, threshold)
            guides = snap.guides
            canvas.moveNote(id, snap.rect.origin)
        }
        return guides
    }

    /** Moves to an exact spot (no snapping); used by the API. */
    operator fun invoke(id: NoteId, to: WorldPoint, project: ProjectId? = null) {
        canvases.of(project)?.change { it.moveNote(id, to) }
    }

    fun bringToFront(id: NoteId, project: ProjectId? = null) = canvases.of(project)?.update { it.bringNoteToFront(id) }
}
