package app.tasker.board.application

import app.tasker.board.domain.Viewport

/** Use case: pan or zoom the canvas. Saved so the board reopens where the user left it. */
class ChangeViewport(private val store: BoardStore) {
    operator fun invoke(viewport: Viewport) = store.update { it.withViewport(viewport) }
}
