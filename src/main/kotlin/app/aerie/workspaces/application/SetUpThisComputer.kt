package app.aerie.workspaces.application

import app.aerie.agents.domain.ShellSyntax
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.ProjectId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Use case: makes the shared state work on this computer, at every start (after a restore from another computer above
 * all). It is safe on every computer: it only changes what is wrong here, and never anything another computer needs.
 *
 * - Terminal commands are made for this computer's shell ([adaptCommands], before terminals start).
 * - A project whose repository folder is not here is cloned from where it was cloned from ([Project.remoteUrl]);
 *   without one, it waits for the user to give the address ([clone]).
 * - Then that project's missing workspaces are made again: by the project's own script, or as worktrees on their
 *   branches. After a restore, every missing workspace is.
 * - What it cannot fix (no address, no Git Bash for bash scripts on Windows, a failed clone) is listed in [findings].
 */
class SetUpThisComputer(
    private val projects: ProjectStore,
    private val git: GitWorktrees,
    private val commands: TerminalCommands,
    private val retry: RetryWorkspaceSetup,
    private val shell: ShellSyntax,
    /** Git Bash on Windows; null when not installed (or not Windows). */
    private val bash: String?,
    /** Repository addresses this user has (the sync repository's, other projects'), to suggest a missing one from. */
    private val knownRemotes: () -> List<String> = { emptyList() },
) {
    sealed interface Finding {
        val project: ProjectId?
        val name: String

        /** The repository folder is not on this computer and Aerie does not know where to clone it from. */
        data class NeedsAddress(override val project: ProjectId, override val name: String, val path: String, val suggestion: String?) : Finding

        data class Cloning(override val project: ProjectId, override val name: String, val url: String, val path: String) : Finding

        data class CloneFailed(override val project: ProjectId, override val name: String, val url: String, val path: String, val reason: String) : Finding

        data class Cloned(override val project: ProjectId, override val name: String, val path: String, val recreating: Int) : Finding

        /** The project's scripts are written for bash, and this Windows computer has no Git Bash. */
        data class NeedsGitBash(override val project: ProjectId, override val name: String) : Finding

        /** Terminal commands that were made for another computer's shell, made again for this one. */
        data class CommandsAdapted(val count: Int) : Finding {
            override val project: ProjectId? = null
            override val name: String = ""
        }
    }

    private val state = MutableStateFlow<List<Finding>>(emptyList())

    /** What the last check found and did; empty when everything is fine. */
    val findings: StateFlow<List<Finding>> = state.asStateFlow()

    /** Makes every workspace's commands for this computer. Call before terminals start. Returns how many changed. */
    fun adaptCommands(): Int {
        var count = 0
        projects.all().forEach { (project, store) ->
            store.canvas.value.allWorkspaces.forEach { workspace ->
                val lines = commands.adapted(project, workspace) ?: return@forEach
                store.change { it.setTerminalCommands(workspace.id, lines.command, lines.recipe) }
                count++
            }
        }
        state.update { list -> list.filterNot { it is Finding.CommandsAdapted } + listOfNotNull(Finding.CommandsAdapted(count).takeIf { count > 0 }) }
        return count
    }

    /**
     * Clones the repositories that are missing here (those with a known address), makes their workspaces again, and
     * lists what needs the user. [afterRestore]: also make missing workspaces again where the repository is here.
     * Blocks (git, scripts): call it in the background.
     */
    fun run(afterRestore: Boolean) {
        val list = projects.projects.value.projects
        val keep = state.value.filter { it is Finding.CommandsAdapted || it is Finding.Cloned }
        state.value = keep + list.mapNotNull { needsFor(it) }
        list.forEach { project ->
            val repo = project.repoPath ?: return@forEach
            when {
                File(repo).isDirectory -> if (afterRestore) recreate(project.id)
                project.remoteUrl != null -> cloneNow(project, project.remoteUrl)
            }
        }
    }

    /** The user gave the address of project [id]'s repository: it is noted, cloned and its workspaces are made again. */
    fun clone(id: ProjectId, url: String) {
        val clean = url.trim().ifEmpty { return }
        projects.change(null) { it.setRemoteUrl(id, clean) }
        val project = projects.projects.value.find(id) ?: return
        cloneNow(project, clean)
    }

    private fun cloneNow(project: Project, url: String) {
        val repo = project.repoPath ?: return
        if (File(repo).isDirectory) return
        replace(project.id, Finding.Cloning(project.id, project.name, url, repo))
        val failure = try {
            git.clone(url, repo)
            null
        } catch (e: GitException) {
            e.message ?: "git clone failed"
        }
        if (failure != null) {
            replace(project.id, Finding.CloneFailed(project.id, project.name, url, repo, failure))
            return
        }
        val recreating = recreate(project.id)
        replace(project.id, needsFor(project) ?: Finding.Cloned(project.id, project.name, repo, recreating))
    }

    /** Makes project [id]'s missing (or failed) workspaces again. Returns how many. */
    private fun recreate(id: ProjectId): Int {
        val store = projects.canvasOf(id) ?: return 0
        val waiting = store.canvas.value.allWorkspaces.filter { it.code != null && (it.setup == WorkspaceSetup.Missing || it.setup is WorkspaceSetup.Failed) }
        return waiting.count { retry(it.id) }
    }

    private fun needsFor(project: Project): Finding? {
        val repo = project.repoPath ?: return null
        if (!File(repo).isDirectory && project.remoteUrl == null) {
            return Finding.NeedsAddress(project.id, project.name, repo, suggestionFor(project))
        }
        if (shell == ShellSyntax.PowerShell && bash == null && project.externalWorkspaces?.language == ShellSyntax.Posix) {
            return Finding.NeedsGitBash(project.id, project.name)
        }
        return null
    }

    private fun replace(id: ProjectId, finding: Finding) = state.update { list -> list.filterNot { it.project == id } + finding }

    /** The same host and owner as an address this user already has, with the folder's name: a likely guess. */
    private fun suggestionFor(project: Project): String? {
        val name = project.repoPath?.let { File(it).name } ?: return null
        val prefix = knownRemotes().firstNotNullOfOrNull { OWNER.find(it.trim())?.value } ?: return null
        return "$prefix$name.git"
    }

    private companion object {
        /** "https://github.com/me/" or "git@github.com:me/". */
        val OWNER = Regex("^(https://[^/]+/[^/]+/|git@[^:]+:[^/]+/)")
    }
}
