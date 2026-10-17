package app.tasker.canvas.application

import app.tasker.shared.kernel.TerminalId

/** Use case: close a workspace. Sessions stops its process when it sees WorkspaceRemoved. */
class RemoveWorkspace(private val store: CanvasStore) {
    operator fun invoke(id: TerminalId) {
        store.change { it.removeWorkspace(id) }
    }
}
