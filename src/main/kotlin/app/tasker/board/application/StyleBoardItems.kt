package app.tasker.board.application

import app.tasker.board.domain.Tint
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId

/** Use cases: colour boards and workspaces, and collapse workspaces to their title bar. */
class StyleBoardItems(private val store: BoardStore) {
    fun tintArea(id: AreaId, tint: Tint?) {
        store.change { it.setAreaTint(id, tint) }
    }

    fun tintTerminal(id: TerminalId, tint: Tint?) {
        store.change { it.setTerminalTint(id, tint) }
    }

    fun setCollapsed(id: TerminalId, collapsed: Boolean) {
        store.change { it.setTerminalCollapsed(id, collapsed) }
    }
}
