package app.aerie.projects.domain

/**
 * Where a project's workspaces made outside Aerie live (e.g. by the repository's own setup script), so they can be
 * found and imported as external workspaces: every folder in [folder] that holds the [marker] file is one workspace,
 * and its terminal starts in the checkout [startIn] inside it.
 *
 * Example: folder `.intempus-workspaces`, marker `.intempus-workspace`, start in `native-app-agent-context` finds
 * `.intempus-workspaces/<slug>/` and starts in `.intempus-workspaces/<slug>/native-app-agent-context`.
 */
data class ExternalWorkspaces(
    /** Relative to the project's repository folder (`..` allowed), or a full path. */
    val folder: String,
    /** A file name; blank means every folder in [folder] is a workspace. */
    val marker: String = "",
    /** Path inside each workspace folder of the checkout to start in; blank means the workspace folder itself. */
    val startIn: String = "",
) {
    companion object {
        /** [settings] trimmed, with `\` written as `/`, or the reason it is refused. */
        fun clean(settings: ExternalWorkspaces): Result {
            val folder = settings.folder.trim().replace('\\', '/').trimEnd('/')
            val marker = settings.marker.trim()
            val startIn = settings.startIn.trim().replace('\\', '/').trim('/')
            if (folder.isEmpty()) return Result.Refused("Say which folder the workspaces are in.")
            if ('/' in marker || '\\' in marker) return Result.Refused("The marker is a file name, not a path: “$marker”.")
            val parts = startIn.split('/').filter { it.isNotEmpty() && it != "." }
            if (startIn.startsWith("/") || DRIVE.containsMatchIn(startIn) || parts.any { it == ".." }) {
                return Result.Refused("“$startIn” must be a folder inside each workspace folder.")
            }
            return Result.Cleaned(ExternalWorkspaces(folder, marker, parts.joinToString("/")))
        }

        private val DRIVE = Regex("^[A-Za-z]:")
    }

    sealed interface Result {
        data class Cleaned(val settings: ExternalWorkspaces) : Result
        data class Refused(val reason: String) : Result
    }
}
