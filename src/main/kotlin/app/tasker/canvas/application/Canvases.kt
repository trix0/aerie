package app.tasker.canvas.application

/** Port: the canvases of all open projects (one each). Canvas use cases act on the [active] one, the one on screen. */
interface Canvases {
    val active: CanvasStore
}
