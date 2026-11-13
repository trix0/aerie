package app.aerie.canvas.application

import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.NoteCursor
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the user turns the line they are on (or the lines they selected) into checklist items (toolbar ☐,
 * Ctrl/Cmd+Shift+L, typing `[] `), or an item back into plain text (toolbar ☐), or into a bulleted line (toolbar • List).
 * Each returns where the text cursor goes; null if nothing changed.
 */
class ConvertNoteLine(private val canvases: Canvases) {
    /** Line [line] of text block [block], whose current text is [text] (it may not be saved yet). */
    fun toItem(note: NoteId, block: NoteItemId, text: String, line: Int, project: ProjectId? = null): NoteCursor? =
        toItems(note, block, text, line, line, project)

    /** Lines [first] to [last] of text block [block], one item each; the cursor goes to the end of the last one. */
    fun toItems(note: NoteId, block: NoteItemId, text: String, first: Int, last: Int, project: ProjectId? = null): NoteCursor? {
        val ids = List((last - first + 1).coerceAtLeast(1)) { NoteItemId.new() }
        val change = canvases.of(project)?.change { it.noteLinesToItems(note, block, text, first, last, ids) } ?: return null
        val made = change.canvas.note(note) ?: return null
        val item = ids.mapNotNull { made.item(it) }.lastOrNull() ?: return null
        return NoteCursor(item.id, item.text.length)
    }

    fun toText(note: NoteId, item: NoteItemId, project: ProjectId? = null, bullet: Boolean = false): NoteCursor? =
        toText(note, listOf(item), project, bullet)

    /** Several items (e.g. the selected tasks) at once; the cursor goes to the start of the first one's line. */
    fun toText(note: NoteId, items: List<NoteItemId>, project: ProjectId? = null, bullet: Boolean = false): NoteCursor? {
        val store = canvases.of(project) ?: return null
        val current = store.canvas.value.note(note) ?: return null
        val first = current.items.firstOrNull { it.id in items } ?: return null
        val cursor = current.cursorForItemAsText(first.id) ?: return null
        store.change { it.noteItemsToText(note, items.toSet(), bullet) }
        return if (bullet) cursor.copy(offset = cursor.offset + Note.BULLET.length) else cursor
    }
}
