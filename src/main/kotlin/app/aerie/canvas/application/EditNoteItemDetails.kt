package app.aerie.canvas.application

import app.aerie.canvas.domain.TaskDetails
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the user edits a task's details: its title (its line in the note; blank keeps the old one), description,
 * result and link. [project] null means the active project.
 */
class EditNoteItemDetails(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, item: NoteItemId, details: TaskDetails, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setNoteItemDetails(note, item, details) }
    }
}
