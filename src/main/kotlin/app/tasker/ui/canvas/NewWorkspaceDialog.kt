package app.tasker.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.Board
import app.tasker.git.domain.WorkspaceNaming
import app.tasker.projects.domain.Project
import app.tasker.ui.common.BranchPicker
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.TaskerColors
import app.tasker.workspaces.application.CreateWorkspace
import app.tasker.workspaces.application.ListBranches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asks for a title and command for a new workspace, with one-click presets. In a git project it also asks which
 * branch to start from and what to call the new branch (made from the title until edited); in a plain project
 * it asks for the folder instead.
 */
@Composable
fun NewWorkspaceDialog(
    board: Board,
    project: Project,
    loadBranches: () -> ListBranches.Result,
    onCreate: (CreateWorkspace.Input) -> Unit,
    onCancel: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var command by remember { mutableStateOf(board.defaultCommand.ifBlank { project.defaultCommand }) }
    var cwd by remember { mutableStateOf(board.defaultWorkingDirectory) }
    var base by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf<String?>(null) } // null: follow the title
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    LaunchedEffect(branches) { (branches as? ListBranches.Result.Branches)?.let { if (base == null) base = it.default } }
    val git = project.repoPath != null
    val focus = remember { FocusRequester() }

    fun shownTitle() = title.ifBlank { command.ifBlank { "Shell" }.substringBefore(' ') }
    val submit = {
        onCreate(CreateWorkspace.Input(board.id, shownTitle(), command, baseBranch = base, name = name, workingDirectory = cwd))
    }

    DialogFrame(if (git) "New workspace in “${board.title}”" else "New terminal in “${board.title}”", onCancel, submit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Shell", { command = ""; if (title.isBlank()) title = "Shell" })
            PillButton("Claude Code", { command = "claude"; if (title.isBlank()) title = "Claude" })
        }
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Title") }, singleLine = true)
        OutlinedTextField(
            command, { command = it }, Modifier.fillMaxWidth(),
            label = { Text("Command to run (empty = plain shell)") }, singleLine = true,
        )
        if (git) {
            when (val result = branches) {
                null -> Text("Reading branches…", color = TaskerColors.textMuted, fontSize = 12.sp)
                is ListBranches.Result.Branches ->
                    BranchPicker("Start from branch", result.branches, base, "No branches yet (make a first commit)") { base = it }
                is ListBranches.Result.Failed -> Text("Could not read branches: ${result.reason}", color = TaskerColors.error, fontSize = 12.sp)
                else -> {}
            }
            OutlinedTextField(
                name ?: WorkspaceNaming.slug(shownTitle()), { name = it }, Modifier.fillMaxWidth(),
                label = { Text("New branch") }, singleLine = true,
                prefix = { Text(WorkspaceNaming.BRANCH_PREFIX, color = TaskerColors.textMuted) },
                supportingText = { Text("Its own folder next to the repository; a number is added if the name is taken.") },
            )
        } else {
            OutlinedTextField(cwd, { cwd = it }, Modifier.fillMaxWidth(), label = { Text("Working directory") }, singleLine = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = submit) { Text("Create") }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
