package app.tasker.board.application

import app.tasker.shared.kernel.AreaId

/** Use case: delete an area. Its sessions are stopped by the Sessions feature reacting to AreaRemoved. */
class RemoveArea(private val store: BoardStore) {
    operator fun invoke(id: AreaId) {
        store.change { it.removeArea(id) }
    }
}
