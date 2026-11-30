package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import java.io.File

/**
 * Use case: the user says yes, this workspace is the task's (adopting one made before the task was linked), or
 * unlinks it ([workspace] null). The task keeps the workspace's name, so it finds it again live; every name it was
 * worked under stays in its history.
 */
class LinkTaskWorkspace(private val boards: TaskBoards) {
    operator fun invoke(board: BoardId, number: Int, workspace: TerminalId?, project: ProjectId? = null): Task {
        val ref = boards.ref(board, project)
        boards.task(ref, number)
        val slug = workspace?.let { id ->
            val (_, w) = boards.projects.canvasOf(ref.project.id)?.canvas?.value?.findWorkspace(id)
                ?: throw TaskException("That workspace is not in ${ref.project.name}.")
            val code = w.code ?: throw TaskException("“${w.title}” has no branch or folder of its own, so a task cannot find it by name.")
            code.slug ?: code.branch.substringAfterLast('/').takeIf { it.isNotBlank() && code.branch != "HEAD" } ?: File(code.worktreePath).name
        }
        boards.update(ref) { it.setSlug(number, slug) }
        return boards.task(ref, number)
    }
}
