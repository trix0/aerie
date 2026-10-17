package app.tasker.canvas.application

import app.tasker.canvas.domain.Tint
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId

/** Use cases: colour boards and workspaces, and collapse workspaces to their title bar. */
class StyleBoardItems(private val store: CanvasStore) {
    fun tintBoard(id: BoardId, tint: Tint?) {
        store.change { it.setBoardTint(id, tint) }
    }

    fun tintWorkspace(id: TerminalId, tint: Tint?) {
        store.change { it.setWorkspaceTint(id, tint) }
    }

    fun setCollapsed(id: TerminalId, collapsed: Boolean) {
        store.change { it.setWorkspaceCollapsed(id, collapsed) }
    }
}
