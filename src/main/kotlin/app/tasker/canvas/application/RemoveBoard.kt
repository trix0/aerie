package app.tasker.canvas.application

import app.tasker.shared.kernel.BoardId

/** Use case: delete a board. Its sessions are stopped by the Sessions feature reacting to BoardRemoved. */
class RemoveBoard(private val store: CanvasStore) {
    operator fun invoke(id: BoardId) {
        store.change { it.removeBoard(id) }
    }
}
