package app.aerie.canvas.application

import app.aerie.canvas.domain.Viewport
import app.aerie.shared.kernel.ProjectId

/** Use case: pan or zoom the canvas. Saved so the canvas reopens where the user left it. */
class ChangeViewport(private val canvases: Canvases) {
    operator fun invoke(viewport: Viewport, project: ProjectId? = null) = canvases.of(project)?.update { it.withViewport(viewport) }
}
