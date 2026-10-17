package app.tasker.canvas.application

import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldSize

/**
 * Use case: the user drops a workspace. If its center lands on another board it moves there (like moving a
 * ticket to the next column); otherwise it stays in its own board at the new spot. The session keeps running.
 * [project] null means the active project.
 */
class MoveWorkspace(private val canvases: Canvases) {
    operator fun invoke(id: TerminalId, worldTopLeft: WorldPoint, size: WorldSize, project: ProjectId? = null) {
        canvases.of(project)?.change { canvas ->
            val (current, _) = canvas.findWorkspace(id) ?: return@change app.tasker.canvas.domain.CanvasChange.none(canvas)
            val center = WorldPoint(worldTopLeft.x + size.width / 2, worldTopLeft.y + size.height / 2)
            val target = canvas.boardAt(center, except = current.id) ?: current
            canvas.moveWorkspace(id, target.id, worldTopLeft)
        }
    }
}
