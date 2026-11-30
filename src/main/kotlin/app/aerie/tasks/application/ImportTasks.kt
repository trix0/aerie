package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task

/**
 * Use case: bring tasks over from the old task store, keeping their numbers, into a task board that never issued a
 * number. [reserve]: numbers issued there whose tasks are not brought now (they can come back later under them);
 * [nextAtLeast]: that store's own counter. Briefs come separately ([SetTaskBrief]).
 */
class ImportTasks(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, tasks: List<Task>, reserve: Set<Int>, nextAtLeast: Int, project: ProjectId? = null): TaskBoardRef {
        val ref = boards.ref(board, project)
        boards.update(ref) { it.imported(tasks, reserve, nextAtLeast) }
        return ref
    }
}
