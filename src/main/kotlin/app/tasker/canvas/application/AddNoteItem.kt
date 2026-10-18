package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: a checklist item is added to a note. [project] null means the active project. */
class AddNoteItem(private val canvases: Canvases) {
    /** Adds [text] before the [index]th item or at the end. The new item's id; null if the note is not there or the text is blank. */
    operator fun invoke(note: NoteId, text: String, index: Int? = null, project: ProjectId? = null): NoteItemId? {
        val id = NoteItemId.new()
        val change = canvases.of(project)?.change { it.addNoteItem(note, id, text, index) } ?: return null
        return id.takeIf { change.canvas.note(note)?.item(id) != null }
    }

    /** Enter on an item: an empty item right after block [after]. Its id, or null if nothing was added. */
    fun after(note: NoteId, after: NoteItemId, project: ProjectId? = null): NoteItemId? {
        val id = NoteItemId.new()
        val change = canvases.of(project)?.change { it.insertNoteItemAfter(note, after, id) } ?: return null
        return id.takeIf { change.canvas.note(note)?.item(id) != null }
    }
}
