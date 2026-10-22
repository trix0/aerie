package app.aerie.canvas.application

import app.aerie.canvas.domain.Canvas

/** Port: where the canvas is kept between launches. */
interface CanvasRepository {
    fun load(): Canvas?
    fun save(canvas: Canvas)
}
