package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import java.util.UUID

/** Use case: the free text between a task board's tasks: add a text block, change one, or remove one. */
class EditTaskText(private val boards: TaskBoards) {
    /** Adds a text block after block [after] (null: at the end) and returns its id. */
    fun add(board: BoardId, text: String, after: String? = null, project: ProjectId? = null): String {
        val ref = boards.ref(board, project)
        val id = "x_" + UUID.randomUUID().toString().take(8)
        boards.update(ref) { it.addText(id, text, after) }
        return id
    }

    fun change(board: BoardId, id: String, text: String, project: ProjectId? = null) {
        boards.update(boards.ref(board, project)) { it.editText(id, text) }
    }

    fun remove(board: BoardId, id: String, project: ProjectId? = null) {
        boards.update(boards.ref(board, project)) { it.removeText(id) }
    }
}
