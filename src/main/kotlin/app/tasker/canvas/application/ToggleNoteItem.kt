package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user ticks or unticks a checklist item. [project] null means the active project. */
class ToggleNoteItem(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, done: Boolean, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setNoteItemDone(note, item, done) }
    }
}
