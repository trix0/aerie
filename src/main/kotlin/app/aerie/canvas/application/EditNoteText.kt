package app.aerie.canvas.application

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/** Use case: the user types in a note: in a text block or a checklist item. [project] null means the active project. */
class EditNoteText(private val canvases: Canvases) {
    operator fun invoke(note: NoteId, block: NoteItemId, text: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.editNoteBlock(note, block, text) }
    }

    /** Replaces the whole note, written like `Note.content` (`- [ ] ` lines are items); used by the API. */
    fun replaceAll(note: NoteId, content: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setNoteContent(note, content) }
    }
}
