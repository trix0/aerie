package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskState

/**
 * Use case: close a task as done or parked, with a note (what was done and what is left; why it was parked). Closing
 * a closed task again updates its note; the old one is kept in its history. Closing never opens or closes a workspace.
 */
class CloseTask(private val boards: TaskBoards) {
    data class Result(val task: Task, val warning: String?)

    operator fun invoke(board: BoardId, number: Int, state: TaskState, note: String, project: ProjectId? = null): Result {
        val ref = boards.ref(board, project)
        boards.update(ref) { it.close(number, state, note, boards.now()) }
        val task = boards.task(ref, number)
        return Result(task, if (task.note.isBlank()) NO_NOTE else null)
    }

    companion object {
        const val NO_NOTE = "Closed without a note. The note is what makes a closed task worth keeping: what was done, " +
            "what is left, what was decided not to do. Close it again with a note to add one."
    }
}
