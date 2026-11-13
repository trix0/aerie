package app.aerie.projects.domain

import app.aerie.agents.domain.ShellQuoting
import app.aerie.agents.domain.ShellSyntax

/**
 * A button on every terminal of a project, e.g. "Open in Android Studio": it either [Kind.Type]s [text] into the
 * terminal (then presses Enter if [enter]), [Kind.Run]s it as a command in the workspace's folder in the background
 * (the terminal is left alone), or runs a [Kind.Script] the user chose inside the terminal, with [text] as its
 * arguments, so its output shows there. In [text], `{folder}` is the workspace's folder (quoted when run). [icon] and
 * [script] name files Aerie keeps a copy of (in its app-data folder, synced with the projects).
 */
data class TerminalAction(
    val name: String,
    /** The button's picture: an image file Aerie keeps, by name; blank: the first letter of [name]. */
    val icon: String = "",
    val kind: Kind = Kind.Type,
    /** [Kind.Type]: the text; [Kind.Run]: the command; [Kind.Script]: its arguments (may be blank). */
    val text: String = "",
    /** [Kind.Type] only: press Enter after the text. */
    val enter: Boolean = true,
    /** [Kind.Script] only: the script file Aerie keeps, by name. */
    val script: String = "",
    /**
     * [Kind.Script] only, in a Claude Code workspace: send the line as a `!` shell command (Claude runs it at once);
     * false: as a message in Claude's prompt (Claude decides how to run it).
     */
    val shellInClaude: Boolean = true,
) {
    enum class Kind {
        /** Write the text into the terminal, as if typed. */
        Type,
        /** Run the text as a command in the workspace's folder with the user's shell; the terminal is left alone. */
        Run,
        /** Run the chosen script inside the terminal (its command is typed there), so its output shows there. */
        Script,
    }

    /** What the button shows when it has no picture. */
    val letter: String get() = name.trim().take(1).uppercase()

    /** The script's own file name, as the user chose it (without the prefix Aerie adds when keeping it). */
    val scriptName: String get() = script.replace(KEPT_PREFIX, "")

    /** Why it cannot be saved; null if it can. */
    val problem: String?
        get() = when {
            name.isBlank() -> "Give the button a name, e.g. Open in Android Studio."
            kind == Kind.Script && script.isBlank() -> "Choose the script “${name.trim()}” runs."
            kind != Kind.Script && text.isBlank() -> "Say what “${name.trim()}” types or runs."
            else -> null
        }

    /** The text to type into a terminal running in [folder]. */
    fun typed(folder: String): String = text.replace(FOLDER, folder) + if (enter) "\r" else ""

    /** The command line to run for a workspace in [folder]. */
    fun commandLine(folder: String, syntax: ShellSyntax): String = text.trim().replace(FOLDER, ShellQuoting.quote(folder, syntax))

    /**
     * The command line that runs the kept script at [scriptPath] for a workspace in [folder]: through the program its
     * kind of file needs (PowerShell, cmd, bash, Python, Node…), or directly, then its arguments. [syntax] is the
     * shell it is typed into; [windows] picks the programs' names (`powershell`/`python` there, `pwsh`/`python3` else).
     */
    fun scriptCommandLine(scriptPath: String, folder: String, syntax: ShellSyntax, windows: Boolean = syntax == ShellSyntax.PowerShell): String {
        val path = ShellQuoting.quote(scriptPath, syntax)
        val powerShell = syntax == ShellSyntax.PowerShell
        val run = when (scriptPath.substringAfterLast('.', "").lowercase()) {
            "ps1" -> (if (windows) "powershell" else "pwsh") + " -NoProfile -ExecutionPolicy Bypass -File $path"
            "bat", "cmd" -> "cmd /c $path"
            "sh" -> "sh $path"
            "bash" -> "bash $path"
            "zsh" -> "zsh $path"
            "py" -> (if (windows) "python" else "python3") + " $path"
            "js", "mjs", "cjs" -> "node $path"
            "rb" -> "ruby $path"
            // Anything else runs by itself (PowerShell needs & before a quoted program).
            else -> if (powerShell) "& $path" else path
        }
        val arguments = text.trim().replace(FOLDER, ShellQuoting.quote(folder, syntax))
        return if (arguments.isEmpty()) run else "$run $arguments"
    }

    fun cleaned(): TerminalAction = copy(
        name = name.trim(), icon = icon.trim(), script = script.trim(),
        text = if (kind == Kind.Type) text else text.trim(),
    )

    /** The kept files it uses: its picture and its script. */
    val files: Set<String> get() = setOfNotNull(icon.takeIf { it.isNotBlank() }, script.takeIf { it.isNotBlank() && kind == Kind.Script })

    companion object {
        const val FOLDER = "{folder}"
        private val KEPT_PREFIX = Regex("^script_[0-9a-f]{8}_")
    }
}
