package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task

/** Use case: open a closed task again. Its closing note is kept in its history. */
class ReopenTask(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, number: Int, project: ProjectId? = null): Task {
        val ref = boards.ref(board, project)
        boards.update(ref) { it.reopen(number) }
        return boards.task(ref, number)
    }
}
