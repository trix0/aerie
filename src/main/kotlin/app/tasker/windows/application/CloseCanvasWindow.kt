package app.tasker.windows.application

/**
 * Use case: a canvas window closes. False when it is the last one: closing that quits Tasker, which the caller does.
 * Everything in the window's project keeps running.
 */
class CloseCanvasWindow(private val windows: CanvasWindows) {
    operator fun invoke(id: Int): Boolean = windows.remove(id)
}
