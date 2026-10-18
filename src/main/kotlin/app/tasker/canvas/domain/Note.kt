package app.tasker.canvas.domain

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize

/**
 * One line of a note's checklist. A linked item ([workspace] set) only shows that workspace's live status;
 * it never ticks itself.
 */
data class ChecklistItem(
    val id: NoteItemId,
    val text: String,
    val done: Boolean = false,
    val workspace: TerminalId? = null,
)

/** A sticky note lying freely on the canvas (not inside a board): some text and a checklist. */
data class Note(
    val id: NoteId,
    val bounds: WorldRect,
    val text: String = "",
    val items: List<ChecklistItem> = emptyList(),
) {
    fun item(id: NoteItemId): ChecklistItem? = items.firstOrNull { it.id == id }

    companion object {
        val DEFAULT_SIZE = WorldSize(280f, 220f)
        val MIN_SIZE = WorldSize(160f, 100f)
        const val MAX_TEXT = 10_000
        const val MAX_ITEM_TEXT = 500
    }
}
