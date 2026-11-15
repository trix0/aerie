package app.aerie.workspaces.application

import app.aerie.agents.domain.ShellSyntax
import app.aerie.canvas.application.CanvasStore
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * Puts a Preparing workspace's worktree in place, in the background, then marks the workspace Ready (its terminal
 * starts) or Failed with git's reason. A new worktree also gets the project's untracked files (e.g. `.env`). A
 * workspace the project's script makes ([WorkspaceCode.slug]) is made by running the script's create command instead.
 * Shared by creating, retrying, recreating and the check on launch.
 */
class WorktreeSetup(
    private val git: GitWorktrees,
    private val scope: CoroutineScope,
    private val io: CoroutineContext = Dispatchers.IO,
    /** The untracked files a repository's new worktrees get (its project's `copyIntoWorktrees`). */
    private val copiesFor: (repoPath: String) -> List<String> = { emptyList() },
    /** The workspace script of the project whose repository is [repoPath], if it has one. */
    private val scriptOf: (repoPath: String) -> ExternalWorkspaces? = { null },
    private val script: WorkspaceScript = WorkspaceScript.None,
    private val syntax: ShellSyntax = ShellSyntax.Posix,
) {
    fun prepareInBackground(store: CanvasStore, id: TerminalId): Job = scope.launch(io) { prepare(store, id) }

    private fun prepare(store: CanvasStore, id: TerminalId) {
        val workspace = store.canvas.value.findWorkspace(id)?.second ?: return
        val code = workspace.code ?: return
        if (workspace.setup != WorkspaceSetup.Preparing) return
        val (branch, error) = try {
            ensureWorktree(code) to null
        } catch (e: GitException) {
            null to (e.message ?: "git failed")
        }
        store.change { if (error == null) it.markWorkspaceReady(id, branch) else it.markWorkspaceFailed(id, error) }
    }

    /**
     * Uses the folder if it already is the worktree (e.g. after a crash), else checks the branch out or creates it.
     * An external workspace's folder is only checked: Aerie did not make it, so it never makes it again; the project's
     * script makes its own workspaces again. Returns the branch to note, when it was not known before.
     */
    private fun ensureWorktree(code: WorkspaceCode): String? {
        val folder = File(code.worktreePath)
        if (!folder.isDirectory && code.slug != null) return createWithScript(code, folder)
        if (folder.isDirectory) {
            val root = git.repoRoot(folder.path)
            if (root != null && File(root).canonicalPath == folder.canonicalPath) {
                return if (code.branch.isEmpty()) git.checkout(folder.path)?.branch ?: CreateWorkspace.DETACHED else null
            }
            if (!code.ownedByAerie) throw GitException("The folder ${folder.path} is no longer a git checkout.")
            throw GitException("The folder ${folder.path} already exists and is not this workspace's worktree. Move it away and retry.")
        }
        if (!code.ownedByAerie) {
            throw GitException("The folder ${folder.path} is gone. It was made outside Aerie, so Aerie does not recreate it: set it up again the way it was made, then retry.")
        }
        // The branch may be on the remote only (a fresh clone on another computer): the worktree continues it.
        if (code.branch in git.localBranches(code.repoPath) || git.onOrigin(code.repoPath, code.branch)) {
            git.checkoutWorktree(code.repoPath, code.worktreePath, code.branch)
        } else {
            git.addWorktree(code.repoPath, code.worktreePath, code.branch, code.baseBranch)
        }
        val problems = CopyIntoWorktree.run(File(code.repoPath), folder, copiesFor(code.repoPath))
        if (problems.isNotEmpty()) System.err.println("Aerie: could not copy into ${folder.path}: ${problems.joinToString("; ")}")
        return null
    }

    /** Runs the project's create command in the repository; the checkout must be there afterwards. Returns its branch. */
    private fun createWithScript(code: WorkspaceCode, folder: File): String? {
        val settings = scriptOf(code.repoPath)?.takeIf { it.canCreate }
            ?: throw GitException("The folder ${folder.path} is gone and the project has no create command to make it again.")
        val language = settings.language
        val line = settings.createLine(code.slug!!, code.repoPath, language)
        val outcome = script.run(line, code.repoPath, language)
        if (!outcome.ok) throw GitException(outcome.failure(line))
        val checkout = git.checkout(folder.path)?.takeIf { File(it.root).canonicalPath == folder.canonicalPath }
            ?: throw GitException(
                "“$line” finished, but there is no git checkout at ${folder.path}. Check the folder and start-in folder in the project's settings.",
            )
        return checkout.branch ?: CreateWorkspace.DETACHED
    }
}
