package app.aerie.ui.sidebar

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
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.McpInput
import app.aerie.agents.domain.PresetLibrary
import app.aerie.master.domain.MasterTerminal
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.Project
import app.aerie.ui.common.BranchPicker
import app.aerie.ui.common.DialogFrame
import app.aerie.ui.common.Picker
import app.aerie.ui.common.AerieColors
import app.aerie.workspaces.application.ListBranches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A project's name, the branch new workspaces start from, the files copied into their worktrees (e.g. `.env`), where
 * workspaces made outside Aerie live (to import them), the agent preset they run by default and the one its master terminal runs. "Remove from Aerie" forgets the project (after a second click); its repository, worktrees and branches stay on disk.
 */
@Composable
fun ProjectSettingsDialog(
    project: Project,
    presets: PresetLibrary,
    canRemove: Boolean,
    loadBranches: () -> ListBranches.Result,
    /** Saves; returns why it could not (e.g. a file to copy outside the repository), or null when saved. */
    onSave: (name: String, baseBranch: String?, defaultPreset: AgentPreset, masterPreset: AgentPreset, copies: List<String>, external: ExternalWorkspaces?) -> String?,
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
    var externalFolder by remember { mutableStateOf(project.externalWorkspaces?.folder.orEmpty()) }
    var marker by remember { mutableStateOf(project.externalWorkspaces?.marker.orEmpty()) }
    var startIn by remember { mutableStateOf(project.externalWorkspaces?.startIn.orEmpty()) }
    var create by remember { mutableStateOf(project.externalWorkspaces?.create.orEmpty()) }
    var launch by remember { mutableStateOf(project.externalWorkspaces?.launch.orEmpty()) }
    var remove by remember { mutableStateOf(project.externalWorkspaces?.remove.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    val submit = {
        val external = externalFolder.takeIf { it.isNotBlank() }?.let { ExternalWorkspaces(it, marker, startIn, create, launch, remove) }
        error = onSave(name, base, preset, masterPreset, copies.split(',').map { it.trim() }.filter { it.isNotEmpty() }, external)
    }

    DialogFrame("Project settings", onCancel, submit, width = 500.dp, scrollable = true) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        if (project.repoPath == null) {
            Text("No repository: workspaces here are plain terminals without their own branch.", color = AerieColors.textMuted, fontSize = 12.sp)
        } else {
            Text("Repository: ${project.repoPath}", color = AerieColors.textMuted, fontSize = 12.sp)
            when (val result = branches) {
                null -> Text("Reading branches…", color = AerieColors.textMuted, fontSize = 12.sp)
                is ListBranches.Result.Branches ->
                    BranchPicker("New workspaces start from", result.branches, base, "Detected when a workspace is created") { base = it }
                is ListBranches.Result.Failed -> Text("Could not read branches: ${result.reason}", color = AerieColors.error, fontSize = 12.sp)
                else -> {}
            }
            OutlinedTextField(
                copies, { copies = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Copy into new worktrees") },
                placeholder = { Text(".env, .env.local") },
                supportingText = { Text("Files git does not track that workspaces need, relative to the repository; comma-separated, * allowed in the name.") },
                isError = error != null,
            )
        }
        Text("Workspaces made outside Aerie (e.g. by the repository's own setup script), to import:", color = AerieColors.textMuted, fontSize = 12.sp)
        OutlinedTextField(
            externalFolder, { externalFolder = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Folder they are in") }, placeholder = { Text(".intempus-workspaces") },
            supportingText = { Text("Relative to the repository, or a full path. Empty: none.") },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                marker, { marker = it; error = null }, Modifier.weight(1f), singleLine = true,
                label = { Text("Marker file") }, placeholder = { Text(".intempus-workspace") },
            )
            OutlinedTextField(
                startIn, { startIn = it; error = null }, Modifier.weight(1f), singleLine = true,
                label = { Text("Start in") }, placeholder = { Text("native-app-agent-context") },
            )
        }
        if (project.repoPath != null && externalFolder.isNotBlank()) {
            Text(
                "Optional: let the repository's script make new workspaces too. Run in the repository by your shell; " +
                    "{slug} is the workspace's name, {repo} the repository folder, {command} the agent's command line.",
                color = AerieColors.textMuted, fontSize = 12.sp,
            )
            OutlinedTextField(
                create, { create = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Create command") }, placeholder = { Text("./session new {slug} --no-launch") },
                supportingText = { Text("Makes the workspace without starting an agent. Empty: New workspace makes Aerie's own worktree.") },
            )
            OutlinedTextField(
                launch, { launch = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Launch command") }, placeholder = { Text("{repo}/session launch {slug} -- {command}") },
                supportingText = { Text("Starts the agent inside the workspace, on every start and restart. Empty: the agent starts directly.") },
            )
            OutlinedTextField(
                remove, { remove = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Remove command") }, placeholder = { Text("./session remove {slug}") },
                supportingText = { Text("Offered when closing a workspace the script made.") },
            )
        }
        error?.let { Text(it, color = AerieColors.error, fontSize = 12.sp) }
        Picker("New workspaces run", presets.presets, preset, "Pick a preset", { it.name }) { preset = it }
        Picker("The master terminal runs", presets.presets, masterPreset, "Pick a preset", { it.name }) { masterPreset = it }
        if (masterPreset.mcpInput == McpInput.None) {
            Text("This preset does not take MCP servers, so the master cannot use Aerie's tools.", color = AerieColors.textMuted, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val count = project.mcpServers.size + if (project.shareAerie) 1 else 0
            Text(
                if (count == 0) "No MCP servers for its agents." else "Its agents get $count MCP server${if (count == 1) "" else "s"}.",
                color = AerieColors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenMcpServers) { Text("MCP servers…") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (canRemove) {
                TextButton(onClick = { if (confirmRemove) onRemove() else confirmRemove = true }) {
                    Text(if (confirmRemove) "Click again: stop its terminals and forget it" else "Remove from Aerie", color = AerieColors.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = submit) { Text("Save") }
        }
        if (confirmRemove) {
            Text("The repository, worktrees and branches stay on disk.", color = AerieColors.textMuted, fontSize = 12.sp)
        }
    }
}
