package app.tasker.canvas.application

import app.tasker.shared.kernel.TerminalId

/** Use case: the user edits a workspace's title. */
class RenameWorkspace(private val canvases: Canvases) {
    operator fun invoke(id: TerminalId, title: String) {
        canvases.active.change { it.renameWorkspace(id, title) }
    }
}
