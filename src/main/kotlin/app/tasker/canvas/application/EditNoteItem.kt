package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user changes a checklist item's text. [project] null means the active project. */
class EditNoteItem(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, text: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.editNoteItem(note, item, text) }
    }
}
