package app.tasker.board.application

import app.tasker.board.domain.AreaLayout
import app.tasker.shared.kernel.AreaId

/** Use case: tidy an area's terminals into rows, once or permanently (auto-arrange). */
class ArrangeArea(private val store: BoardStore) {
    fun now(id: AreaId) {
        store.change { it.arrangeArea(id) }
    }

    fun setAutoArrange(id: AreaId, enabled: Boolean) {
        store.change { it.setAreaLayout(id, if (enabled) AreaLayout.Grid else AreaLayout.Free) }
    }
}
