package app.tasker.canvas.application

import app.tasker.canvas.domain.BoardLayout
import app.tasker.shared.kernel.BoardId

/** Use case: tidy a board's terminals into rows, once or permanently (auto-arrange). */
class ArrangeBoard(private val canvases: Canvases) {
    fun now(id: BoardId) {
        canvases.active.change { it.arrangeBoard(id) }
    }

    fun setAutoArrange(id: BoardId, enabled: Boolean) {
        canvases.active.change { it.setBoardLayout(id, if (enabled) BoardLayout.Grid else BoardLayout.Free) }
    }
}
