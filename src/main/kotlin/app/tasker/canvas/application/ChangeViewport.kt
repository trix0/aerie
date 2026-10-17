package app.tasker.canvas.application

import app.tasker.canvas.domain.Viewport

/** Use case: pan or zoom the canvas. Saved so the canvas reopens where the user left it. */
class ChangeViewport(private val canvases: Canvases) {
    operator fun invoke(viewport: Viewport) = canvases.active.update { it.withViewport(viewport) }
}
