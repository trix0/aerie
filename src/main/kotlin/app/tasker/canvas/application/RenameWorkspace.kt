package app.tasker.canvas.application

import app.tasker.shared.kernel.TerminalId

/** Use case: the user edits a workspace's title. */
class RenameWorkspace(private val store: CanvasStore) {
    operator fun invoke(id: TerminalId, title: String) {
        store.change { it.renameWorkspace(id, title) }
    }
}
