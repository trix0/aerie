package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the red ✕ on a task. It leaves the board (kept hidden in the board's file); its number is never issued
 * again. A task that came from another system cannot be deleted, only parked.
 */
class DeleteTask(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, number: Int, project: ProjectId? = null) {
        val ref = boards.ref(board, project)
        boards.update(ref) { it.delete(number, boards.now()) }
    }
}
