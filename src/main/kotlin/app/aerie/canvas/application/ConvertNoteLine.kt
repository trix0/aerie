package app.aerie.canvas.application

import app.aerie.canvas.domain.NoteCursor
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the user turns the line they are on into a checklist item (toolbar ☐, Ctrl/Cmd+Shift+L, typing `[] `),
 * or an item back into plain text. Both return where the text cursor goes; null if nothing changed.
 */
class ConvertNoteLine(private val canvases: Canvases) {
    /** Line [line] of text block [block], whose current text is [text] (it may not be saved yet). */
    fun toItem(note: NoteId, block: NoteItemId, text: String, line: Int, project: ProjectId? = null): NoteCursor? {
        val id = NoteItemId.new()
        val change = canvases.of(project)?.change { it.noteLineToItem(note, block, text, line, id) } ?: return null
        val item = change.canvas.note(note)?.item(id) ?: return null
        return NoteCursor(id, item.text.length)
    }

    fun toText(note: NoteId, item: NoteItemId, project: ProjectId? = null): NoteCursor? {
        val store = canvases.of(project) ?: return null
        val cursor = store.canvas.value.note(note)?.takeIf { it.item(item) != null }?.cursorForItemAsText(item) ?: return null
        store.change { it.noteItemToText(note, item) }
        return cursor
    }
}
