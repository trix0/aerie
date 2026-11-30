package app.aerie.tasks.application

import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.TaskException

/**
 * Use case: change a task board's prefix (only before it issued any number: ids already handed out never change) or
 * the board its tasks' workspaces go to ([workspaceBoard]; [clearWorkspaceBoard] to ask each time).
 */
class ChangeTaskBoard(private val boards: TaskBoards) {
    operator fun invoke(
        board: BoardId,
        prefix: String? = null,
        workspaceBoard: BoardId? = null,
        clearWorkspaceBoard: Boolean = false,
        project: ProjectId? = null,
    ) {
        val ref = boards.ref(board, project)
        val newPrefix = prefix?.let {
            TaskBoardSpec.cleanPrefix(it) ?: throw TaskException("“${it.trim()}” cannot be an id prefix: use letters and digits, starting with a letter.")
        }
        if (newPrefix != null && newPrefix != ref.prefix && boards.list(ref).hasIssued) {
            throw TaskException("“${ref.board.title}” has issued ${ref.prefix} numbers already; its prefix stays ${ref.prefix} so those ids stay valid.")
        }
        val store = boards.projects.canvasOf(ref.project.id) ?: throw TaskException("That project no longer exists.")
        workspaceBoard?.let { wb ->
            val target = store.canvas.value.board(wb) ?: throw TaskException("That board no longer exists.")
            if (target.isTaskBoard) throw TaskException("Workspaces cannot go to a task board; pick an ordinary board.")
        }
        val spec = ref.spec.copy(
            prefix = newPrefix ?: ref.prefix,
            workspaceBoard = if (clearWorkspaceBoard) null else workspaceBoard ?: ref.spec.workspaceBoard,
        )
        val change = store.change { it.setTaskBoardSpec(board, spec) }
        if (change.canvas.board(board)?.tasks != spec) throw TaskException("Another task board uses the prefix ${spec.prefix}.")
    }
}
