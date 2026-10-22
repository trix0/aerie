package app.aerie.canvas.application

import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId

/** Port: the canvases of all open projects (one each). Canvas use cases act on the [active] one, the one on screen. */
interface Canvases {
    val active: CanvasStore

    /** The canvas of [project], or the [active] one when [project] is null; null if there is no such project. */
    fun of(project: ProjectId?): CanvasStore?

    /** The canvas holding workspace [id], in any project. */
    fun holding(id: TerminalId): CanvasStore?
}
