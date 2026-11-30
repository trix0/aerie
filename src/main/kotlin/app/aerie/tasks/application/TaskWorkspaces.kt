package app.aerie.tasks.application

import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.domain.WorkspaceNaming
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskNaming
import app.aerie.workspaces.application.FindExternalWorkspaces
import java.io.File

/** Where a task's workspace is right now. Worked out live on every call, never stored. */
sealed interface TaskWorkspace {
    /** The task has no workspace name yet. */
    data object None : TaskWorkspace

    /** On the canvas; [live] when its terminal runs (Starting, Working, Needs input, Idle). */
    data class OnCanvas(val board: Board, val workspace: Workspace, val status: SessionStatus?, val live: Boolean) : TaskWorkspace {
        val label: String
            get() = when (val s = workspace.setup) {
                WorkspaceSetup.Preparing -> "preparing"
                WorkspaceSetup.Missing -> "folder missing"
                is WorkspaceSetup.Failed -> "setup failed"
                WorkspaceSetup.Ready -> if (live) status?.label ?: "Starting" else (status?.label ?: "stopped")
            }
    }

    /** Not on the canvas, but its folder is in the project's workspaces folder (made by the project's script). */
    data class FolderOnly(val path: String) : TaskWorkspace

    /** It had a workspace ([slug]: its name, or its title); there is none now (closed). */
    data class Gone(val slug: String) : TaskWorkspace
}

/**
 * Finds the workspace of a task by its name (`Task.slug`) among a project's workspaces and in its workspaces folder,
 * and the workspaces that look like a task's without being linked to it.
 */
class TaskWorkspaces(
    private val projects: ProjectStore,
    /** A terminal's status; null when it has no session (not started, or stopped by the user). */
    private val statusOf: (TerminalId) -> SessionStatus?,
    private val hasSession: (TerminalId) -> Boolean,
) {
    fun of(project: Project, task: Task): TaskWorkspace {
        // The linked workspace (like a note's task), in any project; else, by its name, a workspace made again under it.
        task.workspace?.let { id -> byId(id)?.let { return it } }
        val slug = task.slug ?: return if (task.workspace != null) TaskWorkspace.Gone(task.workedUnder.lastOrNull().orEmpty()) else TaskWorkspace.None
        find(project, slug)?.let { return it }
        folderOf(project, slug)?.takeIf { it.isDirectory }?.let { return TaskWorkspace.FolderOnly(it.path) }
        return TaskWorkspace.Gone(slug)
    }

    /** The workspace named [slug] on the project's canvas. */
    fun find(project: Project, slug: String): TaskWorkspace.OnCanvas? {
        val canvas = projects.canvasOf(project.id)?.canvas?.value ?: return null
        for (board in canvas.boards) {
            val workspace = board.workspaces.firstOrNull { named(it, slug) } ?: continue
            return onCanvas(board, workspace)
        }
        return null
    }

    /** Workspace [id], wherever it is. */
    fun byId(id: TerminalId): TaskWorkspace.OnCanvas? {
        for ((_, store) in projects.all()) {
            val (board, workspace) = store.canvas.value.findWorkspace(id) ?: continue
            return onCanvas(board, workspace)
        }
        return null
    }

    private fun onCanvas(board: Board, workspace: Workspace): TaskWorkspace.OnCanvas {
        val status = statusOf(workspace.id)
        val live = hasSession(workspace.id) && status != SessionStatus.Exited && status != SessionStatus.Error
        return TaskWorkspace.OnCanvas(board, workspace, status, live)
    }

    /**
     * Workspaces that look like the task's but are not linked to it: titled with the task's id (`T-7 · …`), or whose
     * name holds the task's Jira key. Never linked without the user's yes.
     */
    fun candidates(project: Project, taskId: String, prefix: String, task: Task): List<Workspace> {
        val canvas = projects.canvasOf(project.id)?.canvas?.value ?: return emptyList()
        val byTitle = Regex("^\\s*${Regex.escape(taskId)}(\\b|\\s|·|:)", RegexOption.IGNORE_CASE)
        val key = TaskNaming.jiraKey(task, prefix)?.let(WorkspaceNaming::slug)
        return canvas.allWorkspaces.filter { w ->
            w.id != task.workspace && (task.slug == null || !named(w, task.slug)) &&
                (byTitle.containsMatchIn(w.title) || (key != null && namesOf(w).any { it.contains(key) }))
        }
    }

    /** Where the project's script would make workspace [slug]; null when the project has no workspaces folder. */
    fun folderOf(project: Project, slug: String): File? {
        val settings = project.externalWorkspaces ?: return null
        return FindExternalWorkspaces.resolve(settings.folder, project.repoPath)?.let { File(it, slug) }
    }

    companion object {
        /** The names a workspace goes by: its script slug, its branch (and the last part of it), its folder names. */
        fun namesOf(w: Workspace): List<String> {
            val code = w.code ?: return emptyList()
            val folder = File(code.worktreePath)
            return listOfNotNull(
                code.slug,
                code.branch.takeIf { it.isNotBlank() },
                code.branch.substringAfterLast('/').takeIf { it.isNotBlank() },
                folder.name,
                folder.parentFile?.name,
            ).map { it.lowercase() }
        }

        fun named(w: Workspace, slug: String): Boolean {
            val s = slug.lowercase()
            val code = w.code ?: return false
            if (code.slug != null) return code.slug.lowercase() == s
            val folder = File(code.worktreePath)
            return code.branch.lowercase() == s || code.branch.substringAfterLast('/').lowercase() == s ||
                folder.name.lowercase() == s || folder.parentFile?.name?.lowercase() == s
        }
    }
}
