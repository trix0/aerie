package app.aerie.workspaces.application

import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.ShellSyntax
import app.aerie.agents.domain.ShellQuoting
import app.aerie.agents.domain.Conversations
import app.aerie.agents.domain.baseCommandLine
import app.aerie.agents.domain.claudeStyle
import app.aerie.agents.domain.commandLine
import app.aerie.canvas.domain.CodeOwner
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkspaceNaming
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import java.io.File

/**
 * Use case: "New workspace" in a board of a project (the active one unless [Input.project] names another). In a git
 * project the workspace gets its own branch (`aerie/<name>`) and worktree (`<repo>.aerie-worktrees/<name>` next to
 * the repository); it shows Preparing while the worktree is created in the background. In a plain project it is an
 * ordinary terminal in [Input.workingDirectory]. With [Input.existingFolder] (any project) it uses a checkout made
 * outside Aerie instead and is external: closing it never deletes that folder or branch. When the project has a
 * workspace script with a create command, the script makes it instead (Preparing until it is done; see
 * [Input.byScript]) and the agent starts through the script's launch command. Runs git briefly to pick a free name,
 * so call it off the UI thread.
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
    /** Makes the terminal's command lines (see [TerminalCommands]); Git Bash for bash launch commands on Windows. */
    private val commands: TerminalCommands = TerminalCommands(presets, shell, null, mcpConfigOf),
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
        /**
         * A git checkout made outside Aerie (e.g. by a repository's own setup script) to use instead of a new
         * worktree, in any project: the workspace is [CodeOwner.External], so Aerie never deletes or recreates its
         * folder or branch. A folder inside a checkout means that checkout's top folder. Null: the usual behaviour.
         */
        val existingFolder: String? = null,
        /**
         * Whether the project's own script makes it (see `ExternalWorkspaces.create`), under the slug of [name] (else
         * [title]): true or false, or null for "when the project has a create command". Ignored with [existingFolder].
         */
        val byScript: Boolean? = null,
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
        val board = store.canvas.value.board(input.boardId) ?: return Result.BoardNotFound
        if (board.isTaskBoard) return Result.Failed("“${board.title}” is a task board: workspaces go to an ordinary board.")
        val id = TerminalId.new()
        val chosen = presets.library.value.resolve(input.preset ?: project.defaultPresetId)
        val preset = input.command?.let { chosen.copy(command = it.trim()) } ?: chosen
        // A Claude Code style agent keeps one conversation: restarts and relaunches of Aerie continue it.
        fun configWith(slug: String? = null): TerminalConfig {
            val lines = commands.lines(project, id, chosen.id, input.command, input.task, slug, project.repoPath)
            return TerminalConfig(
                command = lines.command,
                workingDirectory = input.workingDirectory.trim(),
                environment = preset.environment + input.environment,
                firstCommand = lines.firstCommand,
                resumesConversation = lines.resumesConversation,
                recipe = lines.recipe,
            )
        }
        val existing = input.existingFolder?.trim()?.takeIf { it.isNotEmpty() }
        val script = project.externalWorkspaces?.takeIf { it.canCreate }
        if (existing == null && (input.byScript ?: (script != null))) {
            val repo = project.repoPath
            if (script == null || repo == null) {
                return Result.Failed("${project.name} has no create command: set one in the project's settings (workspaces made outside Aerie).")
            }
            val title = input.title.trim().ifEmpty { titleFrom(input.task) ?: preset.name }
            val code = scriptCodeFor(repo, script, input.name?.takeIf { it.isNotBlank() } ?: title)
                ?: return Result.Failed("“${script.folder}” is not a folder Aerie can use: check the project's settings.")
            val config = configWith(code.slug)
            store.change { it.addWorkspace(input.boardId, id, title, config, code = code) }
            setup.prepareInBackground(store, id) // runs the create command, then the terminal starts
            return Result.Created(id)
        }
        val config = configWith()
        existing?.let { folder ->
            val code = try {
                adopt(folder, input.baseBranch?.trim()?.takeIf { it.isNotEmpty() } ?: project.baseBranch)
            } catch (e: GitException) {
                return Result.Failed(e.message ?: "git failed")
            }
            val title = input.title.trim().ifEmpty { titleFrom(input.task) ?: code.branch.takeIf { it != DETACHED } ?: File(code.worktreePath).name }
            store.change { it.addWorkspace(input.boardId, id, title, config, code = code) }
            setup.prepareInBackground(store, id) // only checks the folder: Aerie did not make it
            return Result.Created(id)
        }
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

    /** The checkout at [path] as an external workspace's code. Refuses folders that are no checkout or already a workspace. */
    private fun adopt(path: String, base: String?): WorkspaceCode {
        val folder = if (path == "~" || path.startsWith("~/") || path.startsWith("~\\")) File(System.getProperty("user.home"), path.drop(1).trimStart('/', '\\')) else File(path)
        if (!folder.isAbsolute) throw GitException("“$path” is not a full path: give the whole path of the folder.")
        if (!folder.isDirectory) throw GitException("There is no folder ${folder.path}.")
        val checkout = git.checkout(folder.path) ?: throw GitException("${folder.path} is not a git checkout.")
        val taken = projects.all().flatMap { (p, store) -> store.canvas.value.allWorkspaces.map { p to it } }
            .firstOrNull { (_, w) -> w.code?.let { File(it.worktreePath).canonicalPath == File(checkout.root).canonicalPath } == true }
        if (taken != null) throw GitException("${checkout.root} already is the workspace “${taken.second.title}” in ${taken.first.name}.")
        return WorkspaceCode(checkout.mainRepo, checkout.branch ?: DETACHED, base.orEmpty(), checkout.root, owner = CodeOwner.External)
    }

    /**
     * The code of a workspace [script] makes: a free slug made from [name] (not a folder in the workspaces folder yet,
     * nor another workspace's slug) and the checkout it will make. Its branch is known once it is made.
     */
    private fun scriptCodeFor(repo: String, script: ExternalWorkspaces, name: String): WorkspaceCode? {
        val folder = FindExternalWorkspaces.resolve(script.folder, repo) ?: return null
        val slugs = projects.all().flatMap { (_, store) -> store.canvas.value.allWorkspaces }.mapNotNull { it.code?.slug }
        val slug = WorkspaceNaming.pick(name, takenBranches = emptySet(), takenFolders = folder.list().orEmpty().toSet() + slugs)
        val checkout = FindExternalWorkspaces.resolve(script.checkoutOf(slug), repo) ?: return null
        return WorkspaceCode(repo, "", "", checkout.path, owner = CodeOwner.External, slug = slug)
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

        /** The branch shown for an adopted checkout whose HEAD is detached. */
        const val DETACHED = "HEAD"

        /** A title from the start of [task], cut at a word; null for a blank task. */
        fun titleFrom(task: String): String? {
            val text = ShellQuoting.oneLine(task).replace(Regex(" +"), " ")
            if (text.isEmpty()) return null
            if (text.length <= TITLE_FROM_TASK_MAX) return text
            val cut = text.take(TITLE_FROM_TASK_MAX + 1).substringBeforeLast(' ').takeIf { it.length >= TITLE_FROM_TASK_MAX / 2 }
            return (cut ?: text.take(TITLE_FROM_TASK_MAX)).trimEnd() + "…"
        }

        /** Where a repository's worktrees go: `<parent>/<repo name>.aerie-worktrees`. */
        fun worktreesFolder(repo: String): File {
            val dir = File(repo).absoluteFile
            return File(dir.parentFile ?: dir, "${dir.name}.aerie-worktrees")
        }
    }
}
