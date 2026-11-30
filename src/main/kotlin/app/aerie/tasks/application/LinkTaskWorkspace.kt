package app.aerie.tasks.application

import app.aerie.canvas.domain.Workspace
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import java.io.File

/**
 * Use case: link a task to a workspace (like a note's task: it then shows the workspace's live status), e.g. the one
 * just started from it, or one the user says is the task's; or unlink it ([workspace] null). Any workspace of the
 * task board's project can be linked, with or without a branch of its own.
 */
class LinkTaskWorkspace(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, number: Int, workspace: TerminalId?, project: ProjectId? = null): Task {
        val ref = boards.ref(board, project)
        boards.task(ref, number)
        if (workspace == null) {
            boards.update(ref) { it.link(number, null, null, null) }
        } else {
            val (_, w) = boards.projects.canvasOf(ref.project.id)?.canvas?.value?.findWorkspace(workspace)
                ?: throw TaskException("That workspace is not in ${ref.project.name}.")
            val slug = nameOf(w)
            boards.update(ref) { it.link(number, w.id, slug, slug ?: w.title) }
        }
        return boards.task(ref, number)
    }

    companion object {
        /** The name a workspace's branch and folder go by (its script slug, else its branch); null when it has none. */
        fun nameOf(w: Workspace): String? {
            val code = w.code ?: return null
            return code.slug
                ?: code.branch.substringAfterLast('/').takeIf { it.isNotBlank() && code.branch != "HEAD" }
                ?: File(code.worktreePath).name
        }
    }
}
