package app.tasker.canvas.application

import app.tasker.canvas.domain.Tint
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/** Use cases: colour boards and workspaces, and collapse workspaces to their title bar. [project] null means the active one. */
class StyleBoardItems(private val canvases: Canvases) {
    fun tintBoard(id: BoardId, tint: Tint?, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setBoardTint(id, tint) }
    }

    fun tintWorkspace(id: TerminalId, tint: Tint?, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setWorkspaceTint(id, tint) }
    }

    fun setCollapsed(id: TerminalId, collapsed: Boolean, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setWorkspaceCollapsed(id, collapsed) }
    }
}
