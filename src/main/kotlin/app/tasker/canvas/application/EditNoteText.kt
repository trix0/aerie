package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user edits a note's free text. [project] null means the active project. */
class EditNoteText(private val canvases: Canvases) {
    operator fun invoke(id: NoteId, text: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.editNoteText(id, text) }
    }
}
