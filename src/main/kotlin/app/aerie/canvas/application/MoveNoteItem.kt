package app.aerie.canvas.application

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/** Use case: the user drags a task to another place in its note's checklist. [project] null means the active project. */
class MoveNoteItem(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, toIndex: Int, project: ProjectId? = null) {
        canvases.of(project)?.change { it.moveNoteItem(note, item, toIndex) }
    }
}
