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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.PresetLibrary
import app.tasker.master.domain.MasterTerminal
import app.tasker.projects.domain.Project
import app.tasker.ui.common.BranchPicker
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.Picker
import app.tasker.ui.common.TaskerColors
import app.tasker.workspaces.application.ListBranches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A project's name, the branch new workspaces start from, the files copied into their worktrees (e.g. `.env`), the agent
 * preset they run by default and the one its master terminal runs. "Remove from Tasker" forgets the project (after a second click); its repository, worktrees and branches stay on disk.
 */
@Composable
fun ProjectSettingsDialog(
    project: Project,
    presets: PresetLibrary,
    canRemove: Boolean,
    loadBranches: () -> ListBranches.Result,
    /** Saves; returns why it could not (e.g. a file to copy outside the repository), or null when saved. */
    onSave: (name: String, baseBranch: String?, defaultPreset: AgentPreset, masterPreset: AgentPreset, copies: List<String>) -> String?,
    onRemove: () -> Unit,
    /** Opens the project's MCP servers (closing this dialog without saving). */
    onOpenMcpServers: () -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember { mutableStateOf(project.name) }
    var base by remember { mutableStateOf(project.baseBranch) }
    var preset by remember { mutableStateOf(presets.resolve(project.defaultPresetId)) }
    var masterPreset by remember { mutableStateOf(MasterTerminal.presetFor(project, presets)) }
    var copies by remember { mutableStateOf(project.copyIntoWorktrees.joinToString(", ")) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    val submit = { error = onSave(name, base, preset, masterPreset, copies.split(',').map { it.trim() }.filter { it.isNotEmpty() }) }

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
            OutlinedTextField(
                copies, { copies = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Copy into new worktrees") },
                placeholder = { Text(".env, .env.local") },
                supportingText = { Text("Files git does not track that workspaces need, relative to the repository; comma-separated, * allowed in the name.") },
                isError = error != null,
            )
            error?.let { Text(it, color = TaskerColors.error, fontSize = 12.sp) }
        }
        Picker("New workspaces run", presets.presets, preset, "Pick a preset", { it.name }) { preset = it }
        Picker("The master terminal runs", presets.presets, masterPreset, "Pick a preset", { it.name }) { masterPreset = it }
        if (masterPreset.mcpInput == McpInput.None) {
            Text("This preset does not take MCP servers, so the master cannot use Tasker's tools.", color = TaskerColors.textMuted, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val count = project.mcpServers.size + if (project.shareTasker) 1 else 0
            Text(
                if (count == 0) "No MCP servers for its agents." else "Its agents get $count MCP server${if (count == 1) "" else "s"}.",
                color = TaskerColors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenMcpServers) { Text("MCP servers…") }
        }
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
