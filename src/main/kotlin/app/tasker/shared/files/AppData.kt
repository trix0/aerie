package app.tasker.shared.files

import java.io.File

/** Where Tasker keeps its files. */
object AppData {
    /** ~/Library/Application Support/Tasker on macOS, %APPDATA%\Tasker on Windows. */
    val dir: File by lazy {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        when {
            os.contains("mac") -> File(home, "Library/Application Support/Tasker")
            os.contains("win") -> File(System.getenv("APPDATA") ?: home, "Tasker")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "tasker")
        }
    }
}
