package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskEdit
import app.aerie.tasks.domain.TaskOrigin

/**
 * Use case: add a task to a task board, after block [after] (null: at the end). It gets the board's next number, or
 * [number] when that is reserved (a task issued before, brought back). Returns the board and the new task.
 */
class AddTask(private val boards: TaskBoards) {
    operator fun invoke(
        board: BoardId,
        title: String,
        after: String? = null,
        edit: TaskEdit = TaskEdit(),
        origin: TaskOrigin = TaskOrigin.MANUAL,
        aliases: List<String> = emptyList(),
        number: Int? = null,
        project: ProjectId? = null,
    ): Pair<TaskBoardRef, Task> {
        val ref = boards.ref(board, project)
        val task = boards.change(ref) { it.add(title, boards.now(), after, number, origin, aliases, edit) }
        return ref to task
    }
}
