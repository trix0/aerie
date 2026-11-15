package app.aerie.projects.domain

import app.aerie.agents.domain.ScriptLanguage
import app.aerie.agents.domain.ShellQuoting
import app.aerie.agents.domain.ShellSyntax

/**
 * Where a project's workspaces made outside Aerie live (e.g. by the repository's own setup script), so they can be
 * found and imported as external workspaces: every folder in [folder] that holds the [marker] file is one workspace,
 * and its terminal starts in the checkout [startIn] inside it.
 *
 * Example: folder `.intempus-workspaces`, marker `.intempus-workspace`, start in `native-app-agent-context` finds
 * `.intempus-workspaces/<slug>/` and starts in `.intempus-workspaces/<slug>/native-app-agent-context`.
 *
 * With a [create] command the script also makes new ones (the script provider): "New workspace" runs it in the
 * repository with the workspace's slug, expects `<folder>/<slug>/<startIn>` afterwards, starts the agent through
 * [launch] and may run [remove] when the workspace is closed. Commands may use `{slug}`, `{repo}` (the repository
 * folder, quoted) and, in [launch], `{command}` (the agent's command line).
 */
data class ExternalWorkspaces(
    /** Relative to the project's repository folder (`..` allowed), or a full path. */
    val folder: String,
    /** A file name; blank means every folder in [folder] is a workspace. */
    val marker: String = "",
    /** Path inside each workspace folder of the checkout to start in; blank means the workspace folder itself. */
    val startIn: String = "",
    /** Makes workspace `{slug}` without starting anything, e.g. `./session new {slug} --no-launch`; blank: none. */
    val create: String = "",
    /** Runs `{command}` inside workspace `{slug}`, e.g. `{repo}/session launch {slug} -- {command}`; blank: runs it directly. */
    val launch: String = "",
    /** Deletes workspace `{slug}`, e.g. `./session remove {slug}`; blank: none. */
    val remove: String = "",
) {
    /** Whether "New workspace" can make one with the script. */
    val canCreate: Boolean get() = create.isNotBlank()

    /** Where workspace [slug]'s terminal starts: relative to the repository unless [folder] is a full path. */
    fun checkoutOf(slug: String): String = listOf(folder, slug, startIn).filter { it.isNotEmpty() }.joinToString("/")

    fun createLine(slug: String, repo: String, syntax: ShellSyntax): String = fill(create, slug, repo, syntax)

    /** The remove command for [slug], or null when there is none. */
    fun removeLine(slug: String, repo: String, syntax: ShellSyntax): String? = remove.takeIf { it.isNotBlank() }?.let { fill(it, slug, repo, syntax) }

    /** [command] run through [launch] for workspace [slug]; unchanged without a launch command or for a plain shell. */
    fun launchLine(command: String, slug: String, repo: String, syntax: ShellSyntax): String =
        if (launch.isBlank() || command.isBlank()) command else fill(launch, slug, repo, syntax).replace(COMMAND, command)

    // Bash (Git Bash on Windows too) reads C:/Users/… reliably; backslashes would be escapes in some places.
    private fun fill(template: String, slug: String, repo: String, syntax: ShellSyntax) =
        template.trim().replace(SLUG, slug)
            .replace(REPO, ShellQuoting.quote(if (syntax == ShellSyntax.Posix) repo.replace('\\', '/') else repo, syntax))

    /** The shell [create], [launch] and [remove] are written for (read from them; bash unless they read like PowerShell). */
    val language: ShellSyntax get() = ScriptLanguage.of(listOf(create, launch, remove).joinToString("\n"))

    companion object {
        const val SLUG = "{slug}"
        const val REPO = "{repo}"
        const val COMMAND = "{command}"

        /** [settings] trimmed, with `\` written as `/`, or the reason it is refused. */
        fun clean(settings: ExternalWorkspaces): Result {
            val folder = settings.folder.trim().replace('\\', '/').trimEnd('/')
            val marker = settings.marker.trim()
            val startIn = settings.startIn.trim().replace('\\', '/').trim('/')
            val create = settings.create.trim()
            val launch = settings.launch.trim()
            val remove = settings.remove.trim()
            if (folder.isEmpty()) return Result.Refused("Say which folder the workspaces are in.")
            if ('/' in marker || '\\' in marker) return Result.Refused("The marker is a file name, not a path: “$marker”.")
            val parts = startIn.split('/').filter { it.isNotEmpty() && it != "." }
            if (startIn.startsWith("/") || DRIVE.containsMatchIn(startIn) || parts.any { it == ".." }) {
                return Result.Refused("“$startIn” must be a folder inside each workspace folder.")
            }
            if (create.isNotEmpty() && SLUG !in create) return Result.Refused("The create command needs $SLUG, the new workspace's name.")
            if (remove.isNotEmpty() && SLUG !in remove) return Result.Refused("The remove command needs $SLUG, the workspace's name.")
            if (launch.isNotEmpty() && COMMAND !in launch) return Result.Refused("The launch command needs $COMMAND, the agent's command line.")
            return Result.Cleaned(ExternalWorkspaces(folder, marker, parts.joinToString("/"), create, launch, remove))
        }

        private val DRIVE = Regex("^[A-Za-z]:")
    }

    sealed interface Result {
        data class Cleaned(val settings: ExternalWorkspaces) : Result
        data class Refused(val reason: String) : Result
    }
}
