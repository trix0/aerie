package app.tasker.canvas.application

import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/** Use case: the user edits a workspace's title. [project] null means the active project. */
class RenameWorkspace(private val canvases: Canvases) {
    operator fun invoke(id: TerminalId, title: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.renameWorkspace(id, title) }
    }
}
