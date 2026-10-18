package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user removes a line from a note's checklist. A linked workspace is not touched. */
class RemoveNoteItem(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.removeNoteItem(note, item) }
    }
}
