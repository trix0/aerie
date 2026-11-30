package app.aerie.tasks.application

import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.projects.application.ProjectStore
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.tasks.domain.TaskException

/**
 * Use case: the user makes a task board: a board with a title whose tasks are numbered with [prefix] (`T` gives T-1,
 * T-2, …). The prefix must not be used by another task board of the project. [at] null: next to the other boards.
 */
class CreateTaskBoard(private val projects: ProjectStore) {
    operator fun invoke(title: String, prefix: String, at: WorldPoint? = null, project: ProjectId? = null): BoardId {
        val clean = TaskBoardSpec.cleanPrefix(prefix)
            ?: throw TaskException("“${prefix.trim()}” cannot be an id prefix: use letters and digits, starting with a letter (e.g. T, B, INT).")
        val store = projects.of(project) ?: throw TaskException("That project no longer exists.")
        store.canvas.value.taskBoardWithPrefix(clean)?.let {
            throw TaskException("“${it.title}” already numbers its tasks $clean-1, $clean-2, …: pick another prefix.")
        }
        val id = BoardId.new()
        val change = store.change { it.createTaskBoard(id, title, TaskBoardSpec(clean), at ?: it.freeSpotForBoard()) }
        if (change.canvas.board(id) == null) throw TaskException("The prefix $clean is taken.")
        return id
    }
}
