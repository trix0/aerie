package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.ShellSyntax
import app.aerie.agents.domain.TaskInput
import app.aerie.canvas.domain.Board
import app.aerie.git.domain.WorkspaceNaming
import app.aerie.projects.domain.Project
import app.aerie.ui.common.*
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ListBranches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asks which agent preset a new workspace runs (the project's default unless [preset] is given) and its task, with
 * an optional title and an editable command line. In a git project it also asks which branch to start from and what
 * to call the new branch (made from the title until edited); in a plain project it asks for the folder instead.
 * Either kind can use an existing checkout made outside Aerie instead (an external workspace, never deleted), picked
 * from the project's external workspaces folder when it has one.
 */
@Composable
fun NewWorkspaceDialog(
    board: Board,
    project: Project,
    presets: PresetLibrary,
    loadBranches: () -> ListBranches.Result,
    /** The workspaces made outside Aerie in the project's external workspaces folder. */
    loadExternal: () -> FindExternalWorkspaces.Result,
    onCreate: (CreateWorkspace.Input) -> Unit,
    onCancel: () -> Unit,
    preset: AgentPreset = presets.resolve(project.defaultPresetId),
    task: String = "",
    /** The title filled in (e.g. a checklist item's); empty: made from the task. */
    initialTitle: String = "",
    /** Boards to choose from (e.g. when starting a note's checklist item); the picker shows when there is more than one. */
    boards: List<Board> = listOf(board),
    /** The name for its branch and folder filled in (e.g. a task's Jira key); null: made from the title. */
    initialName: String? = null,
) {
    var target by remember { mutableStateOf(board) }
    var chosen by remember { mutableStateOf(preset) }
    var command by remember { mutableStateOf(preset.command) }
    var taskText by remember { mutableStateOf(task) }
    var title by remember { mutableStateOf(initialTitle) }
    var cwd by remember { mutableStateOf(target.defaultWorkingDirectory) }
    var base by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(initialName) } // null: follow the title
    val script = project.externalWorkspaces?.takeIf { it.canCreate && project.repoPath != null }
    var code by remember { mutableStateOf(if (script != null) CodeChoice.Script else CodeChoice.Own) }
    val existing = code == CodeChoice.Existing
    var folder by remember { mutableStateOf("") }
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    LaunchedEffect(branches) { (branches as? ListBranches.Result.Branches)?.let { if (base == null) base = it.default } }
    val external by produceState(emptyList<FindExternalWorkspaces.Found>(), existing) {
        if (existing && project.externalWorkspaces != null) {
            val listed = withContext(Dispatchers.IO) { loadExternal() } as? FindExternalWorkspaces.Result.Listed
            value = listed?.workspaces.orEmpty().filter { it.importable }
        }
    }
    val git = project.repoPath != null
    val focus = remember { FocusRequester() }

    fun shownTitle() = title.ifBlank { CreateWorkspace.titleFrom(taskText) ?: if (existing) "The checked-out branch" else chosen.name }
    val submit = {
        onCreate(
            CreateWorkspace.Input(
                target.id, title, chosen.id, taskText,
                command = command.takeIf { it.trim() != chosen.command },
                baseBranch = base.takeIf { code == CodeChoice.Own }, name = name, workingDirectory = cwd,
                existingFolder = folder.takeIf { existing },
                byScript = code == CodeChoice.Script,
            ),
        )
    }

    DialogFrame(
        if (git) "New workspace" else "New terminal", onCancel, submit, width = 560.dp, scrollable = true,
        subtitle = "On the board “${target.title}”" + if (git) " in ${project.name}." else ".",
        footer = {
            QuietButton("Cancel", onCancel)
            PrimaryButton(if (git) "Create workspace" else "Create terminal", submit)
        },
    ) {
        Group(title = "Task") {
            if (boards.size > 1) {
                Picker("Board", boards, target, "Pick a board", { it.title }) {
                    if (cwd == target.defaultWorkingDirectory) cwd = it.defaultWorkingDirectory
                    target = it
                }
            }
            Picker("Agent", presets.presets, chosen, "Pick a preset", { it.name }) { chosen = it; command = it.command }
            Field(title, { title = it }, "Title", placeholder = shownTitle(), fieldModifier = Modifier.focusRequester(focus))
            Field(
                taskText, { taskText = it }, "Task", singleLine = false, minLines = 3,
                placeholder = "What should it do?",
                help = if (chosen.taskInput == TaskInput.None || chosen.command.isBlank()) "Not passed to ${chosen.name}: type it into the terminal."
                else "Given to ${chosen.name} when it first starts.",
            )
            Field(command, { command = it }, "Command", mono = true, help = "What runs in the terminal, from the preset. Empty: a plain shell.")
        }

        Group(title = "Code", description = if (git) "Where the workspace works: its own branch and folder, or a checkout you already have." else null) {
            val choices = listOfNotNull(CodeChoice.Script.takeIf { script != null }, CodeChoice.Own, CodeChoice.Existing)
            choices.forEach { choice ->
                RadioRow(
                    code == choice, { code = choice },
                    when (choice) {
                        CodeChoice.Script -> "New, made by the repository's script"
                        CodeChoice.Own -> if (git) "New branch and worktree" else "Working directory"
                        CodeChoice.Existing -> "Existing checkout, made outside Aerie"
                    },
                    when (choice) {
                        CodeChoice.Script -> "The project's create command (Project settings) makes it."
                        CodeChoice.Own -> if (git) "Aerie makes a branch and its own folder next to the repository." else "A folder the terminal starts in."
                        CodeChoice.Existing -> "Closing the workspace never deletes it or its branch."
                    },
                )
            }
            HorizontalLine()
            if (existing) {
                if (external.isNotEmpty()) {
                    Picker("Made outside Aerie", external, external.firstOrNull { it.checkout == folder }, "Pick one, or type its folder below",
                        { "${it.name} · ${it.branch ?: "detached"}" }) {
                        folder = it.checkout
                        if (title.isBlank()) title = it.name
                    }
                }
                Field(
                    folder, { folder = it }, "Folder of the checkout", mono = true,
                    help = "Full path, e.g. one your repository's own setup script made.",
                )
            } else if (code == CodeChoice.Script && script != null) {
                Field(
                    name ?: WorkspaceNaming.slug(shownTitle()), { name = it }, "Name", mono = true,
                    help = "Runs: ${script.createLine(WorkspaceNaming.slug(name ?: shownTitle()), project.repoPath!!, ShellSyntax.Posix)}",
                )
            } else if (git) {
                when (val result = branches) {
                    null -> Notice(NoticeKind.Progress, "Reading branches…")
                    is ListBranches.Result.Branches ->
                        BranchPicker("Start from branch", result.branches, base, "No branches yet (make a first commit)") { base = it }
                    is ListBranches.Result.Failed -> Notice(NoticeKind.Error, "Could not read branches: ${result.reason}")
                    else -> {}
                }
                Field(
                    name ?: WorkspaceNaming.slug(shownTitle()), { name = it }, "New branch", mono = true,
                    prefix = WorkspaceNaming.BRANCH_PREFIX,
                    help = "Its own folder next to the repository; a number is added if the name is taken.",
                )
            } else {
                Field(cwd, { cwd = it }, "Working directory", mono = true)
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** How a new workspace gets its code. */
private enum class CodeChoice {
    /** The project's own script makes it (its create command). */
    Script,
    /** Aerie's own branch and worktree in a git project; a working directory in a plain one. */
    Own,
    /** A checkout made outside Aerie. */
    Existing,
}
