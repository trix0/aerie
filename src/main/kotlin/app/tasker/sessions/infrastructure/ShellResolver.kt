package app.tasker.sessions.infrastructure

import java.io.File

/** Picks the user's default shell per OS, the way a native terminal would. */
object ShellResolver {
    val isWindows: Boolean = System.getProperty("os.name").lowercase().contains("win")

    fun shellCommand(): Array<String> =
        if (isWindows) {
            if (onPath("pwsh.exe")) arrayOf("pwsh.exe", "-NoLogo") else arrayOf("powershell.exe", "-NoLogo")
        } else {
            val shell = System.getenv("SHELL")?.takeIf { File(it).canExecute() }
                ?: listOf("/bin/zsh", "/bin/bash", "/bin/sh").first { File(it).canExecute() }
            arrayOf(shell, "-l") // login shell, so PATH from ~/.zprofile etc. is loaded
        }

    fun homeDirectory(): String = System.getProperty("user.home")

    fun resolveDirectory(path: String): String {
        val expanded = when {
            path.isBlank() -> homeDirectory()
            path == "~" -> homeDirectory()
            path.startsWith("~/") || path.startsWith("~\\") -> homeDirectory() + path.substring(1)
            else -> path
        }
        return expanded.takeIf { File(it).isDirectory } ?: homeDirectory()
    }

    private fun onPath(executable: String): Boolean =
        System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
            .any { File(it, executable).canExecute() }
}
