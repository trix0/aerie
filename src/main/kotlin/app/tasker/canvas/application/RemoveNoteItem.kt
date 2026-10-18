package app.tasker.canvas.application

import app.tasker.canvas.domain.NoteCursor
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId

/** Use case: the user removes a line from a note's checklist. A linked workspace is not touched. */
class RemoveNoteItem(private val canvases: Canvases) {
    /** Returns where the text cursor goes (the end of what came before), or null if there was no such item. */
    operator fun invoke(note: NoteId, item: NoteItemId, project: ProjectId? = null): NoteCursor? {
        val store = canvases.of(project) ?: return null
        val cursor = store.canvas.value.note(note)?.takeIf { it.item(item) != null }?.cursorBefore(item) ?: return null
        store.change { it.removeNoteBlock(note, item) }
        return cursor
    }
}
