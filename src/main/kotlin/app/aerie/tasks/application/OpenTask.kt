package app.aerie.tasks.application

import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkspaceNaming
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskNaming
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ImportExternalWorkspaces
import java.io.File

/**
 * Use case: open a task in its workspace (the row's Open, MCP `open_task`). Its workspace is looked up live by name:
 * - on the canvas and running: nothing new is opened (two agents in one worktree would edit the same files);
 * - on the canvas and stopped: its terminal restarts and the agent resumes its conversation (no brief again);
 * - its folder exists but is not on the canvas: it is imported only with [adoptFolder];
 * - no workspace: a name is needed first, confirmed by the user ([slug]); then the workspace is made under exactly
 *   that name (a taken name is refused, never changed to `name-2`), titled `T-7 · …`, its agent given the brief;
 * - a workspace that looks like the task's but is not linked: shown, linked only when the user says so
 *   ([LinkTaskWorkspace]); [ignoreCandidates] goes on without it.
 * Runs git, so call it off the UI thread.
 */
class OpenTask(
    private val boards: TaskBoards,
    private val workspaces: TaskWorkspaces,
    private val briefs: SetTaskBrief,
    private val create: CreateWorkspace,
    private val import: ImportExternalWorkspaces,
    private val git: GitWorktrees,
    /** Starts a stopped workspace's terminal again (its plain command: the agent resumes, the task is not given again). */
    private val restart: (Workspace) -> Unit,
) {
    sealed interface Result {
        /** Its workspace runs already; nothing was opened. */
        data class Live(val workspace: TerminalId, val title: String) : Result
        data class Resumed(val workspace: TerminalId, val title: String) : Result
        data class Created(val workspace: TerminalId, val slug: String) : Result
        /** Its workspace is still being made, has lost its folder, or failed to be made: see its card. */
        data class NotReady(val workspace: TerminalId, val title: String, val why: String) : Result
        /** A name is needed: [proposal] is made from its Jira key or topic, for the user to confirm or change. */
        data class NeedsName(val proposal: String) : Result
        /** Workspaces that look like the task's but are not linked to it. */
        data class Candidates(val workspaces: List<Workspace>) : Result
        /** The task's folder exists in the project's workspaces folder but is not on the canvas. */
        data class FolderFound(val slug: String, val path: String) : Result
        data class SlugTaken(val slug: String, val why: String) : Result
        /** No board to put the workspace in was given, and the task board names none. */
        data object NeedsBoard : Result
        data class Failed(val reason: String) : Result
    }

    operator fun invoke(
        board: BoardId,
        number: Int,
        slug: String? = null,
        workspaceBoard: BoardId? = null,
        adoptFolder: Boolean = false,
        ignoreCandidates: Boolean = false,
        project: ProjectId? = null,
        /** False: never make a workspace, return [Result.NeedsName] instead (the UI then shows New workspace). */
        createIfMissing: Boolean = true,
    ): Result {
        val ref = boards.ref(board, project)
        val task = boards.task(ref, number)
        val id = ref.idOf(task)
        when (val current = workspaces.of(ref.project, task)) {
            is TaskWorkspace.OnCanvas -> return openExisting(current)
            is TaskWorkspace.FolderOnly -> {
                if (!adoptFolder) return Result.FolderFound(task.slug!!, current.path)
                return adopt(ref, task, task.slug!!, workspaceBoard)
            }
            TaskWorkspace.None, is TaskWorkspace.Gone -> Unit
        }
        if (!ignoreCandidates) {
            val candidates = workspaces.candidates(ref.project, id, ref.prefix, task)
            if (candidates.isNotEmpty()) return Result.Candidates(candidates)
        }
        val proposal = task.slug ?: WorkspaceNaming.slug(TaskNaming.nameSource(task, ref.prefix))
        if (!createIfMissing) return Result.NeedsName(proposal)
        // A project without git: its workspaces are plain terminals, with no branch or folder to name.
        if (ref.project.repoPath == null && ref.project.externalWorkspaces?.canCreate != true) {
            val target = targetBoard(ref, workspaceBoard) ?: return Result.NeedsBoard
            return created(ref, task, CreateWorkspace.Input(target, "$id · ${task.title}", task = taskText(ref, task), project = ref.project.id), null)
        }
        val name = slug?.let { WorkspaceNaming.slug(it) }?.takeIf { it.isNotEmpty() } ?: return Result.NeedsName(proposal)
        workspaces.find(ref.project, name)?.let { return Result.SlugTaken(name, "the workspace “${it.workspace.title}” uses it") }
        workspaces.folderOf(ref.project, name)?.takeIf { it.isDirectory }?.let { folder ->
            if (!adoptFolder) return Result.FolderFound(name, folder.path)
            return adopt(ref, task, name, workspaceBoard)
        }
        takenInRepo(ref, name)?.let { return Result.SlugTaken(name, it) }
        val target = targetBoard(ref, workspaceBoard) ?: return Result.NeedsBoard
        val input = CreateWorkspace.Input(
            boardId = target,
            title = "$id · ${task.title}",
            task = taskText(ref, task),
            name = name,
            project = ref.project.id,
        )
        return created(ref, task, input, name)
    }

    /** Makes the workspace and links the task to it. */
    private fun created(ref: TaskBoardRef, task: Task, input: CreateWorkspace.Input, name: String?): Result {
        return when (val result = create(input)) {
            is CreateWorkspace.Result.Created -> {
                boards.update(ref) { it.link(task.number, result.id, name, name ?: input.title) }
                Result.Created(result.id, name ?: input.title)
            }
            is CreateWorkspace.Result.Failed -> Result.Failed(result.reason)
            CreateWorkspace.Result.BoardNotFound -> Result.Failed("That board no longer exists.")
            CreateWorkspace.Result.ProjectNotFound -> Result.Failed("That project no longer exists.")
            CreateWorkspace.Result.NoBaseBranch -> Result.Failed("The repository has no branch to start from (no commits yet?).")
        }
    }

    private fun openExisting(found: TaskWorkspace.OnCanvas): Result {
        val w = found.workspace
        return when (val setup = w.setup) {
            WorkspaceSetup.Preparing -> Result.NotReady(w.id, w.title, "it is still being made")
            WorkspaceSetup.Missing -> Result.NotReady(w.id, w.title, "its folder is gone: recreate it from its card, or close it")
            is WorkspaceSetup.Failed -> Result.NotReady(w.id, w.title, "making it failed: ${setup.reason}")
            WorkspaceSetup.Ready -> if (found.live) {
                Result.Live(w.id, w.title)
            } else {
                restart(w)
                Result.Resumed(w.id, w.title)
            }
        }
    }

    /** Imports the folder the project's script made for [name] and links the task to it. */
    private fun adopt(ref: TaskBoardRef, task: Task, name: String, workspaceBoard: BoardId?): Result {
        val target = targetBoard(ref, workspaceBoard) ?: return Result.NeedsBoard
        return when (val result = import(ref.project.id, target, listOf(name))) {
            is ImportExternalWorkspaces.Result.Imported -> {
                val made = result.workspaces.firstOrNull() ?: return Result.Failed(result.skipped.values.firstOrNull() ?: "It could not be imported.")
                boards.update(ref) { it.link(task.number, made.second, name) }
                Result.Created(made.second, name)
            }
            is ImportExternalWorkspaces.Result.NotListed -> Result.Failed(
                (result.listing as? FindExternalWorkspaces.Result.Failed)?.reason ?: "The project's workspaces folder could not be read.",
            )
        }
    }

    /** Why [name] cannot be a new Aerie workspace's branch and folder in the repository, or null when it is free. */
    private fun takenInRepo(ref: TaskBoardRef, name: String): String? {
        if (ref.project.externalWorkspaces?.canCreate == true) return null // the script's folder was checked already
        val repo = ref.project.repoPath ?: return null
        val branch = WorkspaceNaming.branchFor(name)
        return try {
            when {
                branch in git.localBranches(repo) -> "the branch $branch exists already"
                File(CreateWorkspace.worktreesFolder(repo), name).exists() -> "the folder for $name exists already"
                else -> null
            }
        } catch (e: Exception) {
            null // git trouble shows up when the workspace is made
        }
    }

    private fun targetBoard(ref: TaskBoardRef, given: BoardId?): BoardId? {
        val canvas = boards.projects.canvasOf(ref.project.id)?.canvas?.value ?: return null
        val pick = given ?: ref.spec.workspaceBoard
        pick?.let { id ->
            val b = canvas.board(id) ?: throw TaskException("That board no longer exists.")
            if (b.isTaskBoard) throw TaskException("Workspaces cannot go to a task board; pick an ordinary board.")
            return id
        }
        return null
    }

    /** What an agent started for task [number] is asked to do (see the private one), e.g. for the New workspace dialog. */
    fun taskText(board: BoardId, number: Int, project: ProjectId? = null): String {
        val ref = boards.ref(board, project)
        return taskText(ref, boards.task(ref, number))
    }

    /** What the agent starts with: the brief, else the task's title, verdict and links. */
    private fun taskText(ref: TaskBoardRef, task: Task): String {
        val brief = briefs.state(ref, task)
        brief.text?.takeIf { it.isNotBlank() }?.let { text ->
            return if (text.length <= MAX_TASK_ON_COMMAND_LINE) text
            else "Your task's brief is too long to pass here: read ${brief.path} first and start from it."
        }
        return listOfNotNull(
            task.title,
            task.verdict.takeIf { it.isNotBlank() },
            task.links.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Links:\n"),
        ).joinToString("\n\n")
    }

    companion object {
        /** Windows allows ~32 000 characters on a command line; leave room for the rest of it. */
        const val MAX_TASK_ON_COMMAND_LINE = 24_000
    }
}
