package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user adds a line to a note's checklist, at [index] or at the end. */
class AddNoteItem(private val canvases: Canvases) {
    /** The new item's id; null if the note is not there or the text is blank. */
    operator fun invoke(note: NoteId, text: String, index: Int? = null, project: ProjectId? = null): NoteItemId? {
        val id = NoteItemId.new()
        val change = canvases.of(project)?.change { it.addNoteItem(note, id, text, index) } ?: return null
        return id.takeIf { change.canvas.note(note)?.item(id) != null }
    }
}
