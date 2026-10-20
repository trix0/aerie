package app.tasker.windows.infrastructure

import app.tasker.shared.files.AppData
import app.tasker.shared.json.MiniJson
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import app.tasker.windows.application.WindowBounds
import app.tasker.windows.application.WindowLayout
import app.tasker.windows.application.WindowLayoutRepository
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Adapter: `windows.json` in the app-data folder. A file that cannot be read is ignored: Tasker opens one window. */
class JsonWindowLayoutRepository(dir: File = AppData.dir) : WindowLayoutRepository {
    private val file = File(dir, "windows.json")

    override fun load(): WindowLayout? {
        if (!file.isFile) return null
        return try {
            fromMap(MiniJson.parse(file.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Tasker: could not read ${file.path}: ${e.message}. Opening one window.")
            null
        }
    }

    override fun save(layout: WindowLayout) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(MiniJson.write(toMap(layout)))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun toMap(layout: WindowLayout): Map<String, Any?> = mapOf(
        "canvasWindows" to layout.canvases.map { mapOf("project" to it.project.value, "bounds" to it.bounds?.let(::boundsMap)) },
        "terminalWindows" to layout.terminals.map { mapOf("workspace" to it.terminal.value, "bounds" to it.bounds?.let(::boundsMap)) },
    )

    private fun boundsMap(b: WindowBounds) = mapOf("x" to b.x, "y" to b.y, "width" to b.width, "height" to b.height, "maximized" to b.maximized)

    private fun fromMap(m: Map<*, *>) = WindowLayout(
        canvases = (m["canvasWindows"] as? List<*>).orEmpty().map { it as Map<*, *> }.map {
            WindowLayout.SavedCanvasWindow(ProjectId(it["project"] as String), bounds(it["bounds"]))
        },
        terminals = (m["terminalWindows"] as? List<*>).orEmpty().map { it as Map<*, *> }.map {
            WindowLayout.SavedTerminalWindow(TerminalId(it["workspace"] as String), bounds(it["bounds"]))
        },
    )

    private fun bounds(value: Any?): WindowBounds? {
        val b = value as? Map<*, *> ?: return null
        fun int(key: String) = (b[key] as Number).toInt()
        return WindowBounds(int("x"), int("y"), int("width"), int("height"), b["maximized"] == true)
    }
}
