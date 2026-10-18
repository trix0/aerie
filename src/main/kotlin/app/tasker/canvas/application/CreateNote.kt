package app.tasker.canvas.application

import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.WorldPoint

/** Use case: the user puts a sticky note on the canvas. [project] null means the active one. */
class CreateNote(private val canvases: Canvases) {
    /** Creates the note at [at], or next to everything else when [at] is null. Null if there is no such project. */
    operator fun invoke(at: WorldPoint? = null, text: String = "", project: ProjectId? = null): NoteId? {
        val store = canvases.of(project) ?: return null
        val id = NoteId.new()
        store.change { it.createNote(id, at ?: it.freeSpotForNote(), text) }
        return id
    }
}
