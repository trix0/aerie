package app.tasker.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.kernel.PresetId
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.KeyValueLines
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick

/** What the presets dialog saves: a new preset when [id] is null. */
data class PresetDraft(
    val id: PresetId?,
    val name: String,
    val command: String,
    val environment: Map<String, String>,
    val taskInput: TaskInput,
    val mcpInput: McpInput,
)

/**
 * The agent presets every project picks from: a list on top, the picked one's fields below. Shell can be edited
 * but not deleted. Enter does not save here, so the environment field can take several lines.
 */
@Composable
fun PresetsDialog(
    library: PresetLibrary,
    onSave: (PresetDraft) -> PresetId,
    onDelete: (PresetId) -> Unit,
    onClose: () -> Unit,
) {
    var selected by remember { mutableStateOf<PresetId?>(library.presets.first().id) }
    val preset = selected?.let(library::find)

    DialogFrame("Agent presets", onClose, width = 560.dp) {
        Text(
            "Used by “New workspace” in every project. The command is typed into the terminal's shell.",
            color = TaskerColors.textMuted, fontSize = 12.sp,
        )
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(TaskerColors.board)) {
            library.presets.forEach { p ->
                PresetRow(p, p.id == selected) { selected = p.id }
            }
            PresetRow(null, selected == null) { selected = null }
        }
        // Keyed by the preset so switching rows starts the fields over.
        key(selected) {
            PresetForm(
                preset = preset,
                canDelete = preset != null && library.canRemove(preset.id),
                onSave = { draft -> selected = onSave(draft) },
                onDelete = { id -> onDelete(id); selected = library.shell.id },
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun PresetRow(preset: AgentPreset?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) TaskerColors.accent.copy(alpha = 0.18f) else TaskerColors.board)
            .onPrimaryClick(onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (preset == null) {
            Text("+ New preset", color = TaskerColors.accent, fontSize = 13.sp)
        } else {
            Text(preset.name, color = TaskerColors.text, fontSize = 13.sp, modifier = Modifier.width(140.dp))
            Text(preset.command.ifBlank { "(plain shell)" }, color = TaskerColors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (preset.taskInput == TaskInput.LastArgument) Text("takes a task", color = TaskerColors.textMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PresetForm(
    preset: AgentPreset?,
    canDelete: Boolean,
    onSave: (PresetDraft) -> Unit,
    onDelete: (PresetId) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(preset?.name.orEmpty()) }
    var command by remember { mutableStateOf(preset?.command.orEmpty()) }
    var takesTask by remember { mutableStateOf(preset?.taskInput == TaskInput.LastArgument) }
    var env by remember { mutableStateOf(KeyValueLines.format(preset?.environment.orEmpty())) }
    var takesMcp by remember { mutableStateOf(preset?.mcpInput == McpInput.ClaudeConfigFile) }
    var confirmDelete by remember { mutableStateOf(false) }

    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
    OutlinedTextField(
        command, { command = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Command (empty = plain shell)") },
        placeholder = { Text("e.g. claude --model opus", color = TaskerColors.textMuted) },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(takesTask, { takesTask = it })
        Text("Pass the workspace's task as the last argument, quoted", color = TaskerColors.text, fontSize = 13.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(takesMcp, { takesMcp = it })
        Text("Give it the project's MCP servers (Claude Code: --mcp-config)", color = TaskerColors.text, fontSize = 13.sp)
    }
    OutlinedTextField(
        env, { env = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5,
        label = { Text("Environment (one NAME=value per line)") },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (canDelete && preset != null) {
            TextButton(onClick = { if (confirmDelete) onDelete(preset.id) else confirmDelete = true }) {
                Text(if (confirmDelete) "Click again to delete" else "Delete", color = TaskerColors.error)
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onClose) { Text("Close") }
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            onSave(
                PresetDraft(
                    preset?.id, name, command, KeyValueLines.parse(env),
                    if (takesTask) TaskInput.LastArgument else TaskInput.None,
                    if (takesMcp) McpInput.ClaudeConfigFile else McpInput.None,
                ),
            )
        }) { Text(if (preset == null) "Add" else "Save") }
    }
}
