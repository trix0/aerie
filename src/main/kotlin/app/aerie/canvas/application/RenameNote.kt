package app.aerie.canvas.application

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.ProjectId

/** Use case: the user names a note (blank removes the title). [project] null means the active project. */
class RenameNote(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, title: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setNoteTitle(note, title) }
    }
}
