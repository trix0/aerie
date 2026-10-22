package app.aerie.canvas.application

import app.aerie.canvas.domain.BoardRule
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId

/** Use case: make a board automatic (it collects workspaces by status, see [BoardRule]) or ordinary again (null). */
class SetBoardRule(private val canvases: Canvases) {
    operator fun invoke(id: BoardId, rule: BoardRule?, project: ProjectId? = null) {
        canvases.of(project)?.change { it.setBoardRule(id, rule) }
    }
}
