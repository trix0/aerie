package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.TaskList

/** Port: where each task board's tasks are kept, one place per board (so one board can never touch another's). */
interface TaskListRepository {
    /** Null when the board has no tasks saved yet; throws `TaskException` when they cannot be read. */
    fun load(project: ProjectId, board: BoardId): TaskList?
    fun save(project: ProjectId, board: BoardId, list: TaskList)

    /** The board was deleted: its tasks and briefs are put aside (kept, out of the way), never deleted. */
    fun archive(board: BoardId)
}

/** Port: the tasks' briefs, one markdown document per task, edited by hand too. */
interface TaskBriefs {
    fun read(project: ProjectId, board: BoardId, taskId: String): String?
    fun write(project: ProjectId, board: BoardId, taskId: String, text: String)

    /** The brief's file, so an agent can be pointed at it. */
    fun pathOf(project: ProjectId, board: BoardId, taskId: String): String
}
