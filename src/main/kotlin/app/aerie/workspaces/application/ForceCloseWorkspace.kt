package app.aerie.workspaces.application

import app.aerie.agents.domain.ScriptLanguage
import app.aerie.canvas.domain.Workspace
import app.aerie.git.application.DeletionLog
import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ForceDeleteCommand
import app.aerie.projects.domain.Project
import app.aerie.sessions.application.StopSession
import app.aerie.shared.kernel.TerminalId
import java.io.File

/**
 * Use case: force-delete a workspace that will not close (a worktree still being created, a git error, a close that
 * hangs). Its terminal stops and it is removed from the canvas whatever happens. Then the project's force delete
 * command runs, if it has one ([Project.forceDeleteCommand]), and the worktree and branch Aerie made are deleted as
 * far as possible, uncommitted work included. What failed or was left on disk is returned as a warning. Runs git and
 * scripts, so call it off the UI thread.
 */
class ForceCloseWorkspace(
    private val projects: ProjectStore,
    private val git: GitWorktrees,
    private val stopSession: StopSession,
    private val deletions: DeletionLog = DeletionLog.None,
    private val script: WorkspaceScript = WorkspaceScript.None,
) {
    sealed interface Result {
        /** [warning] says what failed or was left on disk. */
        data class Closed(val warning: String? = null) : Result
        data object NotFound : Result
    }

    /** The project's force delete command for [id], filled in, or null when it has none. */
    fun command(id: TerminalId): String? {
        val (project, workspace) = projects.findWorkspace(id) ?: return null
        return lineFor(project, workspace)
    }

    operator fun invoke(id: TerminalId): Result {
        val (project, workspace) = projects.findWorkspace(id) ?: return Result.NotFound
        val store = projects.canvasOf(project.id) ?: return Result.NotFound
        stopSession(id)
        store.change { it.removeWorkspace(id) }
        val reason = "force-deleted workspace “${workspace.title}”"
        val problems = mutableListOf<String>()
        lineFor(project, workspace)?.let { line ->
            val dir = project.repoPath ?: workspace.config.workingDirectory
            val outcome = script.run(line, dir, ScriptLanguage.of(line))
            if (outcome.ok) deletions.deleted("workspace ${workspace.title} by running “$line”", reason) else problems += outcome.failure(line)
        }
        val code = workspace.code?.takeIf { it.ownedByAerie }
        if (code != null) {
            // The command may have deleted them already: then there is nothing left to do here.
            try {
                if (File(code.worktreePath).exists()) {
                    git.removeWorktree(code.repoPath, code.worktreePath)
                    deletions.deleted("worktree ${code.worktreePath} of ${code.repoPath}", reason)
                }
            } catch (e: GitException) {
                problems += "Kept the folder ${code.worktreePath}: ${e.message}"
            }
            try {
                git.deleteBranch(code.repoPath, code.branch)
                deletions.deleted("branch ${code.branch} in ${code.repoPath}", reason)
            } catch (e: GitException) {
                problems += "Kept branch ${code.branch}: ${e.message}"
            }
        }
        return Result.Closed(problems.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "“${workspace.title}” was removed, but:\n"))
    }

    private fun lineFor(project: Project, workspace: Workspace): String? {
        val template = project.forceDeleteCommand.takeIf { it.isNotBlank() } ?: return null
        val code = workspace.code
        val folder = code?.worktreePath ?: workspace.config.workingDirectory
        val slug = code?.slug ?: File(folder).name
        // Quoted for the shell it runs in: bash (Git Bash on Windows) unless it reads like PowerShell.
        return ForceDeleteCommand.line(template, slug, code?.branch.orEmpty(), folder, project.repoPath ?: folder, ScriptLanguage.of(template))
    }
}
