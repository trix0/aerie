package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user deletes a note with its checklist. Linked workspaces are not touched. */
class DeleteNote(private val canvases: Canvases) {
    operator fun invoke(id: NoteId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.removeNote(id) }
    }
}
