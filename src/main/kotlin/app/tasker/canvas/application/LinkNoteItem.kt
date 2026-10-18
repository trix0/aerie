package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: a checklist item is linked to a workspace (e.g. after "Start" made one from it) and then shows that
 * workspace's live status, or the link is removed again. [project] null means the active project.
 */
class LinkNoteItem(private val canvases: Canvases) {
    /** False if the note, the item or the workspace is not on that canvas. */
    fun link(note: NoteId, item: NoteItemId, workspace: TerminalId, project: ProjectId? = null): Boolean {
        val change = canvases.of(project)?.change { it.linkNoteItem(note, item, workspace) } ?: return false
        return change.canvas.note(note)?.item(item)?.workspace == workspace
    }

    fun unlink(note: NoteId, item: NoteItemId, project: ProjectId? = null) {
        canvases.of(project)?.change { it.unlinkNoteItem(note, item) }
    }
}
