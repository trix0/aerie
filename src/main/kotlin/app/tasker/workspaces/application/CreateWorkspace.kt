package app.tasker.workspaces.application

import app.tasker.agents.application.PresetStore
import app.tasker.agents.domain.ShellSyntax
import app.tasker.agents.domain.ShellQuoting
import app.tasker.agents.domain.Conversations
import app.tasker.agents.domain.baseCommandLine
import app.tasker.agents.domain.claudeStyle
import app.tasker.agents.domain.commandLine
import app.tasker.canvas.domain.TerminalConfig
import app.tasker.canvas.domain.WorkspaceCode
import app.tasker.git.application.GitException
import app.tasker.git.application.GitWorktrees
import app.tasker.git.domain.WorkspaceNaming
import app.tasker.projects.application.ProjectStore
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import java.io.File

/**
 * Use case: "New workspace" in a board of a project (the active one unless [Input.project] names another). In a git
 * project the workspace gets its own branch (`tasker/<name>`) and worktree (`<repo>.tasker-worktrees/<name>` next to
 * the repository); it shows Preparing while the worktree is created in the background. In a plain project it is an
 * ordinary terminal in [Input.workingDirectory]. Runs git briefly to pick a free name, so call it off the UI thread.
 *
 * The terminal runs an agent preset (the project's default unless [Input.preset] names one). Its first start gets the
 * [Input.task] too, if the preset takes one, quoted for the user's shell ([shell]); restarts run the preset alone.
 */
class CreateWorkspace(
    private val projects: ProjectStore,
    private val presets: PresetStore,
    private val git: GitWorktrees,
    private val setup: WorktreeSetup,
    private val shell: ShellSyntax,
    /** The project's MCP config file, named on the command line of presets that take MCP servers; null: none. */
    private val mcpConfigOf: (ProjectId) -> String? = { null },
) {
    data class Input(
        val boardId: BoardId,
        /** Blank means one made from [task], else the preset's name. */
        val title: String,
        /** The agent preset to start; null means the project's default (Shell if it has none). */
        val preset: PresetId? = null,
        /** What the agent should do; passed as the preset says (see `TaskInput`). */
        val task: String = "",
        /** Replaces the preset's command line (program and fixed arguments); null keeps it. */
        val command: String? = null,
        /** Added to the preset's environment, winning on equal names. */
        val environment: Map<String, String> = emptyMap(),
        /** The branch to start from; null means the project's base branch. */
        val baseBranch: String? = null,
        /** The name for the branch and folder; null means one made from [title]. */
        val name: String? = null,
        /** Only used in plain projects. */
        val workingDirectory: String = "~",
        /** The project to create it in; null means the active one. */
        val project: ProjectId? = null,
    )

    sealed interface Result {
        data class Created(val id: TerminalId) : Result
        data object ProjectNotFound : Result
        data object BoardNotFound : Result
        /** The repository has no branch to start from (e.g. no commits yet). */
        data object NoBaseBranch : Result
        data class Failed(val reason: String) : Result
    }

    operator fun invoke(input: Input): Result {
        val list = projects.projects.value
        val project = list.find(input.project ?: list.activeId) ?: return Result.ProjectNotFound
        val store = projects.canvasOf(project.id) ?: return Result.ProjectNotFound
        if (store.canvas.value.board(input.boardId) == null) return Result.BoardNotFound
        val id = TerminalId.new()
        val chosen = presets.library.value.resolve(input.preset ?: project.defaultPresetId)
        val preset = input.command?.let { chosen.copy(command = it.trim()) } ?: chosen
        val mcpConfig = mcpConfigOf(project.id)
        // A Claude Code style agent keeps one conversation: restarts and relaunches of Tasker continue it.
        val conversation = Conversations.idFor(id.value)
        val command = preset.baseCommandLine(shell, mcpConfig, conversation)
        val firstCommand = preset.commandLine(input.task, shell, mcpConfig, conversation)
        val config = TerminalConfig(
            command = command,
            workingDirectory = input.workingDirectory.trim(),
            environment = preset.environment + input.environment,
            firstCommand = firstCommand.takeIf { it != command },
            resumesConversation = preset.claudeStyle,
        )
        val title = input.title.trim().ifEmpty { titleFrom(input.task) ?: preset.name }
        val repo = project.repoPath
        if (repo == null) {
            store.change { it.addWorkspace(input.boardId, id, title, config) }
            return Result.Created(id)
        }
        val code = try {
            val base = input.baseBranch?.trim()?.takeIf { it.isNotEmpty() } ?: project.baseBranch ?: git.defaultBranch(repo)
                ?: return Result.NoBaseBranch
            codeFor(repo, input.name?.takeIf { it.isNotBlank() } ?: title, base)
        } catch (e: GitException) {
            return Result.Failed(e.message ?: "git failed")
        }
        store.change { it.addWorkspace(input.boardId, id, title, config, code = code) }
        setup.prepareInBackground(store, id)
        return Result.Created(id)
    }

    private fun codeFor(repo: String, name: String, base: String): WorkspaceCode {
        // Workspaces still preparing have no branch or folder yet, so count theirs as taken too.
        val ours = projects.all().flatMap { (_, store) -> store.canvas.value.allWorkspaces }.mapNotNull { it.code }
            .filter { File(it.repoPath).absoluteFile == File(repo).absoluteFile }
        val folder = worktreesFolder(repo)
        val picked = WorkspaceNaming.pick(
            name,
            takenBranches = git.localBranches(repo).toSet() + ours.map { it.branch },
            takenFolders = folder.list().orEmpty().toSet() + ours.map { File(it.worktreePath).name },
        )
        return WorkspaceCode(repo, WorkspaceNaming.branchFor(picked), base, File(folder, picked).path)
    }

    companion object {
        private const val TITLE_FROM_TASK_MAX = 40

        /** A title from the start of [task], cut at a word; null for a blank task. */
        fun titleFrom(task: String): String? {
            val text = ShellQuoting.oneLine(task).replace(Regex(" +"), " ")
            if (text.isEmpty()) return null
            if (text.length <= TITLE_FROM_TASK_MAX) return text
            val cut = text.take(TITLE_FROM_TASK_MAX + 1).substringBeforeLast(' ').takeIf { it.length >= TITLE_FROM_TASK_MAX / 2 }
            return (cut ?: text.take(TITLE_FROM_TASK_MAX)).trimEnd() + "…"
        }

        /** Where a repository's worktrees go: `<parent>/<repo name>.tasker-worktrees`. */
        fun worktreesFolder(repo: String): File {
            val dir = File(repo).absoluteFile
            return File(dir.parentFile ?: dir, "${dir.name}.tasker-worktrees")
        }
    }
}
