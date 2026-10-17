package app.tasker.canvas.application

import app.tasker.canvas.domain.Canvas

/** Port: where the canvas is kept between launches. */
interface CanvasRepository {
    fun load(): Canvas?
    fun save(canvas: Canvas)
}
