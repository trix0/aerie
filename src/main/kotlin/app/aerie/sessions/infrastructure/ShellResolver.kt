package app.aerie.sessions.infrastructure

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

    /**
     * Git Bash's `bash.exe` on Windows (next to git, or where Git for Windows installs), for scripts written in bash;
     * null elsewhere or when Git for Windows is not installed. Never WSL's `bash.exe` in System32.
     */
    fun gitBash(git: String): String? {
        if (!isWindows) return null
        val nearGit = File(git).absoluteFile.parentFile?.parentFile?.let { File(it, "bin\\bash.exe") }
        return listOfNotNull(
            nearGit,
            File("C:\\Program Files\\Git\\bin\\bash.exe"),
            File("C:\\Program Files (x86)\\Git\\bin\\bash.exe"),
            System.getenv("LOCALAPPDATA")?.let { File(it, "Programs\\Git\\bin\\bash.exe") },
        ).firstOrNull { it.isFile }?.path
    }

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
