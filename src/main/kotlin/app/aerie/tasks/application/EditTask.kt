package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskEdit

/** Use case: change a task's title, verdict, links, assignee or investigated, add aliases, or mark it seen again. */
class EditTask(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, number: Int, edit: TaskEdit, seen: Boolean = false, project: ProjectId? = null): Task {
        val ref = boards.ref(board, project)
        boards.update(ref) { list -> list.edit(number, edit).let { if (seen) it.markSeen(number, boards.now()) else it } }
        return boards.task(ref, number)
    }
}
