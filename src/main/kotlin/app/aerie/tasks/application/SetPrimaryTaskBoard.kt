package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.TaskException

/**
 * Use case: mark task board [board] as its canvas's primary one, the main task list used when no task board is named
 * ([primary] false: unmark it). A canvas has at most one: marking one unmarks the one marked before.
 */
class SetPrimaryTaskBoard(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, primary: Boolean = true, project: ProjectId? = null) {
        val ref = boards.ref(board, project)
        val store = boards.projects.canvasOf(ref.project.id) ?: throw TaskException("That project no longer exists.")
        if (primary) {
            store.change { it.setPrimaryTaskBoard(board) }
        } else if (ref.spec.primary) {
            store.change { it.setPrimaryTaskBoard(null) }
        }
    }
}
