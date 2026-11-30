package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId

/** Use case: move a task (key `#<number>`) or a text block to position [index] on its task board (0 = top). */
class MoveTaskBlock(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, key: String, index: Int, project: ProjectId? = null) {
        boards.update(boards.ref(board, project)) { it.move(key, index) }
    }
}
