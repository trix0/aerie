package app.aerie.ui.agents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.McpInput
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.TaskInput
import app.aerie.shared.kernel.PresetId
import app.aerie.ui.common.*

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
 * The agent presets every project picks from: the list on the left, the picked one's fields on the right. Shell can
 * be edited but not deleted. Enter does not save here, so the environment field can take several lines.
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
    // Keyed by the preset so switching rows starts the fields over.
    val form = remember(selected) { PresetForm(preset) }
    val canDelete = preset != null && library.canRemove(preset.id)

    DialogFrame(
        "Agent presets", onClose, width = 820.dp, height = 560.dp, bodyPadding = PaddingValues(0.dp),
        subtitle = "What “New workspace” can run, in every project. The command is typed into the terminal's shell.",
        footer = {
            if (canDelete && preset != null) {
                QuietButton(if (form.confirmDelete) "Click again to delete" else "Delete preset", {
                    if (form.confirmDelete) { onDelete(preset.id); selected = library.shell.id } else form.confirmDelete = true
                }, color = AerieColors.error)
            }
            Spacer(Modifier.weight(1f))
            QuietButton("Close", onClose)
            PrimaryButton(if (preset == null) "Add preset" else "Save", { selected = onSave(form.draft(preset?.id)) })
        },
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            Column(
                Modifier.width(260.dp).fillMaxHeight().background(if (AerieColors.palette.dark) AerieColors.surfaceSunken else AerieColors.surfaceRaised)
                    .verticalScroll(rememberScrollState()).padding(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xxs),
            ) {
                library.presets.forEach { p ->
                    SelectableRow(p.id == selected, { selected = p.id }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                            Text(p.name, style = AerieType.label, color = AerieColors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.command.ifBlank { "Plain shell" }, style = AerieType.mono, color = AerieColors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (p.taskInput == TaskInput.LastArgument) Text("task", style = AerieType.caption, color = AerieColors.textMuted)
                    }
                }
                SelectableRow(selected == null, { selected = null }) {
                    Text("+ New preset", style = AerieType.label, color = AerieColors.accent)
                }
            }
            VerticalLine()
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = Space.l),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                SectionHeader(if (preset == null) "New preset" else preset.name)
                Field(form.name, { form.name = it }, "Name", placeholder = "e.g. Claude Code (Opus)")
                Field(
                    form.command, { form.command = it }, "Command", mono = true,
                    placeholder = "e.g. claude --model opus", help = "Empty: a plain shell.",
                )
                Group {
                    CheckRow(form.takesTask, { form.takesTask = it }, "Pass the workspace's task", "As the last argument, quoted.")
                    CheckRow(form.takesMcp, { form.takesMcp = it }, "Give it the project's MCP servers", "Claude Code style: --mcp-config.")
                }
                Field(
                    form.env, { form.env = it }, "Environment", singleLine = false, minLines = 3, maxLines = 6, mono = true,
                    placeholder = "NAME=value", help = "One NAME=value per line.",
                )
            }
        }
    }
}

/** The fields of the preset being edited. */
private class PresetForm(preset: AgentPreset?) {
    var name by mutableStateOf(preset?.name.orEmpty())
    var command by mutableStateOf(preset?.command.orEmpty())
    var takesTask by mutableStateOf(preset?.taskInput == TaskInput.LastArgument)
    var env by mutableStateOf(KeyValueLines.format(preset?.environment.orEmpty()))
    var takesMcp by mutableStateOf(preset?.mcpInput == McpInput.ClaudeConfigFile)
    var confirmDelete by mutableStateOf(false)

    fun draft(id: PresetId?) = PresetDraft(
        id, name, command, KeyValueLines.parse(env),
        if (takesTask) TaskInput.LastArgument else TaskInput.None,
        if (takesMcp) McpInput.ClaudeConfigFile else McpInput.None,
    )
}
