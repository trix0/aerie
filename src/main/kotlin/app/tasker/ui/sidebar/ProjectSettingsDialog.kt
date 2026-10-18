package app.tasker.ui.sidebar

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.PresetLibrary
import app.tasker.projects.domain.Project
import app.tasker.ui.common.BranchPicker
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.Picker
import app.tasker.ui.common.TaskerColors
import app.tasker.workspaces.application.ListBranches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A project's name, the branch new workspaces start from and the agent preset they run by default. "Remove from Tasker" forgets
 * the project (after a second click); its repository, worktrees and branches stay on disk.
 */
@Composable
fun ProjectSettingsDialog(
    project: Project,
    presets: PresetLibrary,
    canRemove: Boolean,
    loadBranches: () -> ListBranches.Result,
    onSave: (name: String, baseBranch: String?, defaultPreset: AgentPreset) -> Unit,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember { mutableStateOf(project.name) }
    var base by remember { mutableStateOf(project.baseBranch) }
    var preset by remember { mutableStateOf(presets.resolve(project.defaultPresetId)) }
    var confirmRemove by remember { mutableStateOf(false) }
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    val submit = { onSave(name, base, preset) }

    DialogFrame("Project settings", onCancel, submit, width = 500.dp) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        if (project.repoPath == null) {
            Text("No repository: workspaces here are plain terminals without their own branch.", color = TaskerColors.textMuted, fontSize = 12.sp)
        } else {
            Text("Repository: ${project.repoPath}", color = TaskerColors.textMuted, fontSize = 12.sp)
            when (val result = branches) {
                null -> Text("Reading branches…", color = TaskerColors.textMuted, fontSize = 12.sp)
                is ListBranches.Result.Branches ->
                    BranchPicker("New workspaces start from", result.branches, base, "Detected when a workspace is created") { base = it }
                is ListBranches.Result.Failed -> Text("Could not read branches: ${result.reason}", color = TaskerColors.error, fontSize = 12.sp)
                else -> {}
            }
        }
        Picker("New workspaces run", presets.presets, preset, "Pick a preset", { it.name }) { preset = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (canRemove) {
                TextButton(onClick = { if (confirmRemove) onRemove() else confirmRemove = true }) {
                    Text(if (confirmRemove) "Click again: stop its terminals and forget it" else "Remove from Tasker", color = TaskerColors.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = submit) { Text("Save") }
        }
        if (confirmRemove) {
            Text("The repository, worktrees and branches stay on disk.", color = TaskerColors.textMuted, fontSize = 12.sp)
        }
    }
}
