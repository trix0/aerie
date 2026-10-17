package app.tasker.canvas.application

import app.tasker.canvas.domain.Viewport

/** Use case: pan or zoom the canvas. Saved so the canvas reopens where the user left it. */
class ChangeViewport(private val store: CanvasStore) {
    operator fun invoke(viewport: Viewport) = store.update { it.withViewport(viewport) }
}
