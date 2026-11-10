package app.aerie.projects.domain

import app.aerie.agents.domain.ShellQuoting
import app.aerie.agents.domain.ShellSyntax

/**
 * A button on every terminal of a project, e.g. "Open in Android Studio": it either [Kind.Type]s [text] into the
 * terminal (then presses Enter if [enter]) or [Kind.Run]s it as a command in the workspace's folder, in the background,
 * without touching the terminal. In [text], `{folder}` is the workspace's folder (quoted for [Kind.Run]).
 */
data class TerminalAction(
    val name: String,
    /** A short symbol or emoji shown on the button, e.g. 🤖; blank: the first letter of [name]. */
    val icon: String = "",
    val kind: Kind = Kind.Type,
    val text: String = "",
    /** [Kind.Type] only: press Enter after the text. */
    val enter: Boolean = true,
) {
    enum class Kind {
        /** Write the text into the terminal, as if typed. */
        Type,
        /** Run the text as a command in the workspace's folder with the user's shell; the terminal is left alone. */
        Run,
    }

    /** What the button shows. */
    val badge: String get() = icon.trim().ifEmpty { name.trim().take(1).uppercase() }

    /** Why it cannot be saved; null if it can. */
    val problem: String?
        get() = when {
            name.isBlank() -> "Give the action a name, e.g. Open in Android Studio."
            text.isBlank() -> "Say what “${name.trim()}” types or runs."
            icon.trim().length > MAX_ICON -> "The icon of “${name.trim()}” is a symbol or emoji, at most $MAX_ICON characters."
            else -> null
        }

    /** The text to type into a terminal running in [folder]. */
    fun typed(folder: String): String = text.replace(FOLDER, folder) + if (enter) "\r" else ""

    /** The command line to run for a workspace in [folder]. */
    fun commandLine(folder: String, syntax: ShellSyntax): String = text.trim().replace(FOLDER, ShellQuoting.quote(folder, syntax))

    fun cleaned(): TerminalAction = copy(name = name.trim(), icon = icon.trim(), text = if (kind == Kind.Run) text.trim() else text)

    companion object {
        const val FOLDER = "{folder}"
        const val MAX_ICON = 4
    }
}
