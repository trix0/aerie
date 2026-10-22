package app.aerie.canvas.application

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/** Use case: the user ticks or unticks a checklist item. [project] null means the active project. */
class ToggleNoteItem(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, done: Boolean, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setNoteItemDone(note, item, done) }
    }
}
