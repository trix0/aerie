package app.tasker.board.application

import app.tasker.shared.kernel.AreaId

/** Use case: the user edits an area's title. */
class RenameArea(private val store: BoardStore) {
    operator fun invoke(id: AreaId, title: String) {
        store.change { it.renameArea(id, title) }
    }
}
