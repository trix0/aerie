package app.aerie.canvas.application

import app.aerie.shared.kernel.TerminalId

/** Use case: close a workspace. Sessions stops its process when it sees WorkspaceRemoved. */
class RemoveWorkspace(private val canvases: Canvases) {
    operator fun invoke(id: TerminalId) {
        canvases.active.change { it.removeWorkspace(id) }
    }
}
