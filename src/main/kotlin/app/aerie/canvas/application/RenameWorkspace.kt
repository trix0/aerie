package app.aerie.canvas.application

import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId

/** Use case: the user edits a workspace's title. [project] null means the active project. */
class RenameWorkspace(private val canvases: Canvases) {
    operator fun invoke(id: TerminalId, title: String, project: ProjectId? = null) {
        canvases.of(project)?.change { it.renameWorkspace(id, title) }
    }
}
