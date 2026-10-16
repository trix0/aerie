package app.tasker.board.application

import app.tasker.shared.kernel.AreaId

/** Use case: the user drags an area's corner. Grid areas reflow their cards; free areas never cut through them. */
class ResizeArea(private val store: BoardStore) {
    operator fun invoke(id: AreaId, dw: Float, dh: Float) {
        store.change { it.resizeAreaBy(id, dw, dh) }
    }
}
