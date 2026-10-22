package app.aerie.canvas.application

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.ProjectId

/** Use case: the user deletes a note with its checklist. Linked workspaces are not touched. */
class DeleteNote(private val canvases: Canvases) {
    operator fun invoke(id: NoteId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.removeNote(id) }
    }
}
