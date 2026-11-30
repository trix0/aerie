package app.aerie.workspaces.application

import app.aerie.agents.domain.ShellSyntax
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.DeletionLog
import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.application.ProjectStore
import app.aerie.sessions.application.StartSession
import app.aerie.sessions.application.StopSession
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Use case: close a workspace (in any project). The UI first shows [workAtRisk] and asks; on confirm the terminal
 * stops and the worktree and branch are deleted, uncommitted files included, each deletion recorded in the
 * [DeletionLog]. Plain and external workspaces (folder and branch not made by Aerie) are only removed from the canvas,
 * unless the project's own script made the workspace and the user asks to run the script's remove command too.
 * Runs git, so call it off the UI thread.
 */
class CloseWorkspace(
    private val projects: ProjectStore,
    private val git: GitWorktrees,
    private val stopSession: StopSession,
    private val deletions: DeletionLog = DeletionLog.None,
    private val script: WorkspaceScript = WorkspaceScript.None,
    private val syntax: ShellSyntax = ShellSyntax.Posix,
    /** Starts the terminal again, with the output it had, when a close fails after stopping it; null: it stays stopped. */
    private val startSession: StartSession? = null,
) {
    sealed interface Result {
        /** [warning] says what could not be cleaned up (e.g. the branch is checked out elsewhere and was kept). */
        data class Closed(val warning: String? = null) : Result
        data object NotFound : Result
        /** Nothing was removed; the workspace stays. */
        data class Failed(val reason: String) : Result
    }

    /** What closing would delete. Empty for plain and external workspaces. Throws [GitException]. */
    fun workAtRisk(id: TerminalId): WorkAtRisk {
        val code = projects.findWorkspace(id)?.second?.code?.takeIf { it.ownedByAerie } ?: return WorkAtRisk()
        val work = git.workAtRisk(code.repoPath, code.worktreePath, code.branch)
        return work.copy(uncommittedFiles = work.uncommittedFiles.filterNot { isCopyOfRepo(it, code.repoPath, code.worktreePath) })
    }

    /**
     * Whether a `git status` line is an untracked file that is the same as the repository's own copy, e.g. a `.env`
     * Aerie copied into the worktree (project setting "Copy into new worktrees"): deleting it loses nothing.
     */
    private fun isCopyOfRepo(statusLine: String, repo: String, worktree: String): Boolean {
        if (!statusLine.startsWith("?? ") || statusLine.endsWith("\"")) return false // quoted: unusual name, keep it
        val path = statusLine.removePrefix("?? ")
        val copy = File(worktree, path)
        val original = File(repo, path)
        return try {
            copy.isFile && original.isFile && copy.length() == original.length() && copy.readBytes().contentEquals(original.readBytes())
        } catch (_: Exception) {
            false
        }
    }

    /**
     * The project's remove command for a workspace its script made (e.g. `./session remove refund-api`), which
     * closing may run; null when there is none.
     */
    fun removeCommand(id: TerminalId): String? {
        val (project, workspace) = projects.findWorkspace(id) ?: return null
        val code = workspace.code ?: return null
        return code.slug?.let { slug -> project.externalWorkspaces?.let { it.removeLine(slug, code.repoPath, it.language) } }
    }

    private val deletingNow = MutableStateFlow(emptySet<TerminalId>())

    /** Workspaces being closed right now (their terminal stopping, worktree or script removal running), for the UI. */
    val deleting: StateFlow<Set<TerminalId>> = deletingNow.asStateFlow()

    private val failuresNow = MutableStateFlow(emptyMap<TerminalId, String>())

    /** Why the last close of a workspace failed (it stays, its terminal running again), until dismissed or tried again. */
    val failures: StateFlow<Map<TerminalId, String>> = failuresNow.asStateFlow()

    fun dismissFailure(id: TerminalId) = failuresNow.update { it - id }

    /** Closes [id]; with [removeWithScript] a workspace the project's script made is removed by its remove command first. */
    operator fun invoke(id: TerminalId, removeWithScript: Boolean = false): Result {
        deletingNow.update { it + id }
        failuresNow.update { it - id }
        try {
            return close(id, removeWithScript).also { result ->
                if (result is Result.Failed) failuresNow.update { it + (id to result.reason) }
            }
        } finally {
            deletingNow.update { it - id }
        }
    }

    private fun close(id: TerminalId, removeWithScript: Boolean): Result {
        val (project, workspace) = projects.findWorkspace(id) ?: return Result.NotFound
        val store = projects.canvasOf(project.id) ?: return Result.NotFound
        // Its process must let go of the folders first; if closing then fails, it starts again as it was.
        var shown: String? = null
        fun stop() { shown = stopSession.forClosing(id) ?: shown }
        fun failed(reason: String): Result {
            val output = shown
            if (output != null && startSession != null) {
                val config = workspace.config
                startSession(id, config.commandFor(false), config.workingDirectory, config.environment, !config.resumesConversation, restored = output)
            }
            return Result.Failed(reason)
        }
        if (removeWithScript) {
            val line = removeCommand(id) ?: return Result.Failed("“${workspace.title}” was not made by the project's script, or the project has no remove command.")
            if (workspace.setup == WorkspaceSetup.Preparing) return Result.Failed("The script is still making it. Try again once it is done.")
            stop()
            val outcome = script.run(line, workspace.code!!.repoPath, project.externalWorkspaces?.language)
            if (!outcome.ok) return failed(outcome.failure(line))
            // Scripts may refuse (e.g. unshipped work) and still exit 0: only a folder that is really gone counts.
            if (File(workspace.code.worktreePath).exists()) return failed(outcome.stillThere(line, workspace.code.worktreePath))
            deletions.deleted("workspace ${workspace.code.slug} (${workspace.code.worktreePath}) by running “$line”", "closed workspace “${workspace.title}”")
        }
        val code = workspace.code?.takeIf { it.ownedByAerie }
        var warning: String? = null
        if (code != null) {
            if (workspace.setup == WorkspaceSetup.Preparing) return Result.Failed("The worktree is still being created. Try again in a moment.")
            stop()
            val reason = "closed workspace “${workspace.title}”"
            try {
                git.removeWorktree(code.repoPath, code.worktreePath)
                deletions.deleted("worktree ${code.worktreePath} of ${code.repoPath}", reason)
            } catch (e: GitException) {
                return failed(e.message ?: "git failed")
            }
            try {
                git.deleteBranch(code.repoPath, code.branch)
                deletions.deleted("branch ${code.branch} in ${code.repoPath}", reason)
            } catch (e: GitException) {
                warning = "Branch ${code.branch} was kept: ${e.message}"
            }
        }
        store.change { it.removeWorkspace(id) }
        return Result.Closed(warning)
    }
}
