package app.aerie.tasks.application

import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskList

/** A task board found on a project's canvas. */
data class TaskBoardRef(val project: Project, val board: Board) {
    val spec: TaskBoardSpec get() = board.tasks!!
    val prefix: String get() = spec.prefix

    fun idOf(task: Task) = task.id(prefix)
    fun idOf(number: Int) = "$prefix-$number"
}

/**
 * What the task use cases share: finding a task board (in [ProjectStore]'s canvases) and its tasks (in [TaskStores]).
 * [project] null means the active project.
 */
class TaskBoards(val projects: ProjectStore, val stores: TaskStores, val clock: Clock = Clock.System) {

    fun ref(board: BoardId, project: ProjectId? = null): TaskBoardRef {
        val list = projects.projects.value
        val p = list.find(project ?: list.activeId) ?: throw TaskException("That project no longer exists.")
        val b = projects.canvasOf(p.id)?.canvas?.value?.board(board) ?: throw TaskException("That board no longer exists.")
        if (!b.isTaskBoard) throw TaskException("“${b.title}” is not a task board.")
        return TaskBoardRef(p, b)
    }

    fun list(ref: TaskBoardRef): TaskList = stores.get(ref.project.id, ref.board.id)

    fun task(ref: TaskBoardRef, number: Int): Task =
        list(ref).task(number) ?: throw TaskException("There is no ${ref.idOf(number)} on “${ref.board.title}”.")

    fun <R> change(ref: TaskBoardRef, block: (TaskList) -> Pair<TaskList, R>): R = stores.change(ref.project.id, ref.board.id, block)

    fun update(ref: TaskBoardRef, block: (TaskList) -> TaskList) = stores.update(ref.project.id, ref.board.id, block)

    fun now(): Long = clock.nowMillis()
}
