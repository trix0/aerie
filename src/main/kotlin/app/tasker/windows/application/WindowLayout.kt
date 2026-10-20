package app.tasker.windows.application

import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/** Where a window is on the desktop, in the window system's units (dp); [maximized] wins over the rest. */
data class WindowBounds(val x: Int, val y: Int, val width: Int, val height: Int, val maximized: Boolean = false)

/** Tasker's windows when it quit, opened again at the next launch. */
data class WindowLayout(val canvases: List<SavedCanvasWindow>, val terminals: List<SavedTerminalWindow>) {
    data class SavedCanvasWindow(val project: ProjectId, val bounds: WindowBounds?)
    data class SavedTerminalWindow(val terminal: TerminalId, val bounds: WindowBounds?)
}

/** Port: where the window layout is kept between launches. */
interface WindowLayoutRepository {
    fun load(): WindowLayout?
    fun save(layout: WindowLayout)
}
