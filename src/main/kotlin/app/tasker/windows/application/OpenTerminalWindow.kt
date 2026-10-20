package app.tasker.windows.application

import app.tasker.master.domain.MasterTerminal
import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: a workspace's terminal, or a project's master terminal, opens in its own window (e.g. on another monitor).
 * A workspace's card on the canvas says so; closing the window puts it back.
 */
class OpenTerminalWindow(private val projects: ProjectStore, private val windows: TerminalWindows) {
    sealed interface Result {
        data object Opened : Result
        data object AlreadyOpen : Result
        data object NotFound : Result
        /** Its worktree is not in place, so it has no terminal to show. */
        data object CannotRun : Result
    }

    operator fun invoke(id: TerminalId): Result {
        val project = MasterTerminal.projectOf(id)?.let { projects.projects.value.find(it) }?.id
            ?: projects.findWorkspace(id)?.let { (project, workspace) -> if (!workspace.canRun) return Result.CannotRun else project.id }
            ?: return Result.NotFound
        if (windows.isOpen(id)) return Result.AlreadyOpen
        windows.add(TerminalWindow(id, project))
        return Result.Opened
    }
}
