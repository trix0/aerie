package app.tasker.shared.files

import java.io.File

/** Where Aerie keeps its files. */
object AppData {
    /** ~/Library/Application Support/Aerie on macOS, %APPDATA%\Aerie on Windows. */
    val dir: File by lazy {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        when {
            os.contains("mac") -> File(home, "Library/Application Support/Aerie")
            os.contains("win") -> File(System.getenv("APPDATA") ?: home, "Aerie")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "aerie")
        }
    }
}
