package app.aerie.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import app.aerie.ui.common.*
import app.aerie.ui.common.pickFile
import app.aerie.ui.common.pickPicture
import app.aerie.ui.terminal.ActionIcon
import java.io.File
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
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.TerminalAction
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
    onSave: (
        name: String, baseBranch: String?, defaultPreset: AgentPreset, masterPreset: AgentPreset, copies: List<String>,
        external: ExternalWorkspaces?, linkRules: List<LinkRule>, actions: List<TerminalAction>, forceDelete: String,
    ) -> String?,
    onRemove: () -> Unit,
    /** Opens the project's MCP servers (closing this dialog without saving). */
    onOpenMcpServers: () -> Unit,
    onCancel: () -> Unit,
    /** Terminal buttons: keeps a copy of a chosen picture or script and returns its name (null: cannot be used). */
    importIcon: (String) -> String? = { null },
    importScript: (String) -> String? = { null },
    /** A kept picture of a terminal button, by name. */
    iconFile: (String) -> File? = { null },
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
    var linkRules by remember { mutableStateOf(project.linkRules) }
    var actions by remember { mutableStateOf(project.terminalActions) }
    var forceDelete by remember { mutableStateOf(project.forceDeleteCommand) }
    val branches by produceState<ListBranches.Result?>(null) { value = withContext(Dispatchers.IO) { loadBranches() } }
    val submit = {
        val external = externalFolder.takeIf { it.isNotBlank() }?.let { ExternalWorkspaces(it, marker, startIn, create, launch, remove) }
        error = onSave(name, base, preset, masterPreset, copies.split(',').map { it.trim() }.filter { it.isNotEmpty() }, external, linkRules, actions, forceDelete)
    }

    val git = project.repoPath != null
    val pages = listOfNotNull(
        ProjectPage.General, ProjectPage.Agents, ProjectPage.Worktrees.takeIf { git }, ProjectPage.Imported, ProjectPage.Links, ProjectPage.Buttons,
    )
    var page by remember { mutableStateOf(0) }
    val shown = pages[page.coerceAtMost(pages.lastIndex)]

    // Wide, so the terminal buttons' table has room (a smaller window narrows it).
    DialogFrame(
        "Project settings", onCancel, submit, width = 1060.dp, height = 700.dp, bodyPadding = PaddingValues(0.dp),
        subtitle = project.name,
        footer = {
            if (canRemove) {
                QuietButton(
                    if (confirmRemove) "Click again: stop its terminals and forget it" else "Remove from Aerie",
                    { if (confirmRemove) onRemove() else confirmRemove = true },
                    color = AerieColors.error,
                )
                if (confirmRemove) HelpText("The repository, worktrees and branches stay on disk.")
            }
            Spacer(Modifier.weight(1f))
            QuietButton("Cancel", onCancel)
            PrimaryButton("Save", submit)
        },
    ) {
        NavLayout(pages.map { NavItem(it.label) }, pages.indexOf(shown), { page = it }) {
            error?.let { Notice(NoticeKind.Error, it) }
            when (shown) {
                ProjectPage.General -> {
                    SectionHeader("General")
                    Group {
                        Field(name, { name = it }, "Name")
                        if (project.repoPath == null) {
                            HelpText("No repository: workspaces here are plain terminals without their own branch.")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Space.xs + Space.xxs)) {
                                Text("Repository", style = AerieType.label, color = AerieColors.text)
                                Text(project.repoPath!!, style = AerieType.mono, color = AerieColors.textMuted)
                            }
                        }
                    }
                    Group(
                        title = "Force delete",
                        description = "Optional: a command run when you force-delete one of its workspaces, after its terminal stopped. " +
                            "Runs in the repository (or the workspace's folder) with bash, or PowerShell if it reads like PowerShell. " +
                            "{slug} is the workspace's name, {folder} its folder, {branch} its branch, {repo} the repository folder.",
                    ) {
                        Field(
                            forceDelete, { forceDelete = it; error = null }, "Force delete command", mono = true,
                            placeholder = "./session remove {slug} --force",
                            help = "Empty: Aerie only deletes the worktree and branch it made.",
                        )
                    }
                }
                ProjectPage.Agents -> {
                    SectionHeader("Agents", "What its workspaces and its master terminal run.")
                    Group {
                        Picker("New workspaces run", presets.presets, preset, "Pick a preset", { it.name }) { preset = it }
                        Picker(
                            "The master terminal runs", presets.presets, masterPreset, "Pick a preset", { it.name },
                            help = if (masterPreset.mcpInput == McpInput.None) "This preset does not take MCP servers, so the master cannot use Aerie's tools." else null,
                        ) { masterPreset = it }
                    }
                    Group(title = "MCP servers") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            val count = project.mcpServers.size + if (project.shareAerie) 1 else 0
                            BodyText(
                                if (count == 0) "No MCP servers for its agents." else "Its agents get $count MCP server${if (count == 1) "" else "s"}.",
                                Modifier.weight(1f),
                            )
                            SecondaryButton("MCP servers…", onOpenMcpServers)
                        }
                        HelpText("Opening them closes this dialog without saving.")
                    }
                }
                ProjectPage.Worktrees -> {
                    SectionHeader("Worktrees", "How Aerie makes a new workspace's branch and folder.")
                    Group {
                        when (val result = branches) {
                            null -> Notice(NoticeKind.Progress, "Reading branches…")
                            is ListBranches.Result.Branches ->
                                BranchPicker("New workspaces start from", result.branches, base, "Detected when a workspace is created") { base = it }
                            is ListBranches.Result.Failed -> Notice(NoticeKind.Error, "Could not read branches: ${result.reason}")
                            else -> {}
                        }
                        Field(
                            copies, { copies = it; error = null }, "Copy into new worktrees", mono = true,
                            placeholder = ".env, .env.local",
                            help = "Files git does not track that workspaces need, relative to the repository; comma-separated, * allowed in the name.",
                        )
                    }
                }
                ProjectPage.Imported -> {
                    SectionHeader("Imported workspaces", "Workspaces made outside Aerie (e.g. by the repository's own setup script), to import.")
                    Group {
                        Field(
                            externalFolder, { externalFolder = it; error = null }, "Folder they are in", mono = true,
                            placeholder = ".intempus-workspaces", help = "Relative to the repository, or a full path. Empty: none.",
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            Field(marker, { marker = it; error = null }, "Marker file", Modifier.weight(1f), placeholder = ".intempus-workspace", mono = true)
                            Field(startIn, { startIn = it; error = null }, "Start in", Modifier.weight(1f), placeholder = "native-app-agent-context", mono = true)
                        }
                    }
                    if (project.repoPath != null && externalFolder.isNotBlank()) {
                        Group(
                            title = "The repository's script",
                            description = "Optional: let it make new workspaces too. Run in the repository by your shell; {slug} is the workspace's " +
                                "name, {repo} the repository folder, {command} the agent's command line.",
                        ) {
                            Field(
                                create, { create = it; error = null }, "Create command", mono = true, placeholder = "./session new {slug} --no-launch",
                                help = "Makes the workspace without starting an agent. Empty: New workspace makes Aerie's own worktree.",
                            )
                            Field(
                                launch, { launch = it; error = null }, "Launch command", mono = true, placeholder = "{repo}/session launch {slug} -- {command}",
                                help = "Starts the agent inside the workspace, on every start and restart. Empty: the agent starts directly.",
                            )
                            Field(
                                remove, { remove = it; error = null }, "Remove command", mono = true, placeholder = "./session remove {slug}",
                                help = "Offered when closing a workspace the script made.",
                            )
                        }
                    }
                }
                ProjectPage.Links -> LinkRulesEditor(linkRules) { linkRules = it; error = null }
                ProjectPage.Buttons -> TerminalActionsEditor(actions, importIcon, importScript, iconFile) { actions = it; error = null }
            }
        }
    }
}

private enum class ProjectPage(val label: String) {
    General("General"), Agents("Agents"), Worktrees("Worktrees"), Imported("Imported workspaces"), Links("Links"), Buttons("Terminal buttons"),
}

/** Text in the project's terminals that becomes a link, e.g. Jira keys: one row per rule, with an example of what it makes. */
@Composable
private fun LinkRulesEditor(rules: List<LinkRule>, onChange: (List<LinkRule>) -> Unit) {
    SectionHeader("Links in terminals", "Text in the project's terminals that becomes a clickable link, e.g. Jira keys.")
    Group {
        if (rules.isEmpty()) HelpText("No links yet.")
        rules.forEachIndexed { i, rule ->
            if (i > 0) HorizontalLine()
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
                Field(
                    rule.detect, { v -> onChange(rules.toMutableList().also { it[i] = rule.copy(detect = v) }) },
                    "Detect", Modifier.weight(0.4f), placeholder = "INT-{number}", mono = true,
                )
                Field(
                    rule.url, { v -> onChange(rules.toMutableList().also { it[i] = rule.copy(url = v) }) },
                    "Link", Modifier.weight(0.6f), placeholder = "https://jira.example.com/browse/", mono = true,
                )
                Box(Modifier.padding(bottom = Space.xs)) {
                    SymbolButton("✕", "Remove this link", { onChange(rules.toMutableList().also { it.removeAt(i) }) })
                }
            }
            val example = rule.detect.trim().takeUnless { it.startsWith("/") }?.replace("{number}", "14074")?.replace("{word}", "ABC")
            when {
                rule.detect.isBlank() && rule.url.isBlank() -> {}
                rule.problem != null -> HelpText(rule.problem!!, color = AerieColors.error)
                example != null -> Text("$example  →  ${rule.linkFor(example)}", style = AerieType.mono, color = AerieColors.textMuted)
            }
        }
        QuietButton("+ Add a link", { onChange(rules + LinkRule("", "")) }, color = AerieColors.accent)
    }
    Group(title = "How to write them") {
        HelpText(
            "{number} stands for digits, {word} for letters and digits; or write a regular expression between slashes, /INT-\\d+/.",
        )
        HelpText(
            "The matched text is added to the end of the link, or put where {match} is: https://jira.example.com/browse/{match}/select. " +
                "{number} or {word} in the link take just that part (#{number} → https://github.com/o/r/issues/{number}); {1}, {2}… a regular " +
                "expression's groups.",
        )
    }
}

/**
 * Buttons on every terminal of the project, as a table that scrolls: each row a picture (chosen from a file), a name,
 * what it does (type a text into the terminal, run a command, or run a chosen script) and its text, command or script.
 * Chosen pictures and scripts are copied into Aerie's files at once ([importIcon], [importScript]).
 */
@Composable
private fun TerminalActionsEditor(
    actions: List<TerminalAction>,
    importIcon: (String) -> String?,
    importScript: (String) -> String?,
    iconFile: (String) -> File?,
    onChange: (List<TerminalAction>) -> Unit,
) {
    fun set(i: Int, action: TerminalAction) = onChange(actions.toMutableList().also { it[i] = action })
    var fileProblem by remember { mutableStateOf<String?>(null) }
    SectionHeader("Terminal buttons", "Tool buttons on every terminal of this project: its picture (or first letter) shows, the name appears on hover.")
    HelpText(
        "Buttons on every terminal of this project. Type writes the text into the terminal (e.g. a prompt for the agent); " +
            "Run runs a command in the workspace's folder, in the background (e.g. studio64 {folder}); Script runs a script " +
            "you choose inside the terminal, so you see its output (with optional arguments); with “! in Claude” ticked, a " +
            "Claude Code workspace runs it as a ! shell command, otherwise Claude gets the line as a message. " +
            "{folder} is the workspace's folder. Pictures and scripts are copied " +
            "into Aerie, so they are synced with your projects.",
    )
    val scroll = rememberScrollState()
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(AerieColors.surfaceRaised).border(1.dp, AerieColors.divider, shape)) {
        Row(
            Modifier.fillMaxWidth().background(AerieColors.surfaceSunken).padding(horizontal = Space.m, vertical = Space.s),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HeaderCell("Picture", Modifier.width(ICON_CELL))
            HeaderCell("Name", Modifier.weight(0.34f))
            HeaderCell("Does", Modifier.width(KIND_CELL))
            HeaderCell("Text, command or script", Modifier.weight(0.66f))
            Spacer(Modifier.width(REMOVE_CELL))
        }
        Box(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                if (actions.isEmpty()) {
                    HelpText("No buttons yet. Add one below.", Modifier.padding(Space.m))
                }
                actions.forEachIndexed { i, action ->
                    ActionRow(
                        action,
                        iconFile,
                        onChange = { set(i, it) },
                        onRemove = { onChange(actions.toMutableList().also { it.removeAt(i) }) },
                        onChooseIcon = {
                            pickPicture("Picture for “${action.name.ifBlank { "the button" }}”")?.let { path ->
                                val kept = importIcon(path)
                                fileProblem = if (kept == null) "That file is not a picture Aerie can show (PNG, JPEG, GIF or BMP, at most 2 MB)." else null
                                kept?.let { set(i, action.copy(icon = it)) }
                            }
                        },
                        onChooseScript = {
                            pickFile("Script for “${action.name.ifBlank { "the button" }}”")?.let { path ->
                                val kept = importScript(path)
                                fileProblem = if (kept == null) "That script cannot be used (at most 2 MB)." else null
                                kept?.let { set(i, action.copy(script = it, kind = TerminalAction.Kind.Script)) }
                            }
                        },
                    )
                    if (i < actions.lastIndex) HorizontalLine()
                }
            }
            ScrollBar(scroll, Modifier.matchParentSize())
        }
    }
    fileProblem?.let { Notice(NoticeKind.Error, it) }
    QuietButton("+ Add a button", { onChange(actions + TerminalAction("")) }, color = AerieColors.accent)
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(text, modifier, style = AerieType.caption, color = AerieColors.textMuted, maxLines = 1)
}

/** One button in the table. */
@Composable
private fun ActionRow(
    action: TerminalAction,
    iconFile: (String) -> File?,
    onChange: (TerminalAction) -> Unit,
    onRemove: () -> Unit,
    onChooseIcon: () -> Unit,
    onChooseScript: () -> Unit,
) {
    val small = TextStyle(fontSize = 13.sp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Picture: a click chooses a file; with one already, a menu to change or remove it.
            var iconMenu by remember { mutableStateOf(false) }
            Box(Modifier.width(ICON_CELL)) {
                val cell = RoundedCornerShape(6.dp)
                Box(
                    Modifier.size(ICON_CELL).clip(cell).border(1.dp, AerieColors.boardBorder, cell)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { if (action.icon.isBlank()) onChooseIcon() else iconMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    if (action.icon.isBlank() && action.name.isBlank()) {
                        Text("+", color = AerieColors.textMuted, fontSize = 16.sp)
                    } else {
                        ActionIcon(action, iconFile, 22.dp)
                    }
                }
                DropdownMenu(iconMenu, { iconMenu = false }) {
                    DropdownMenuItem({ Text("Choose another picture…") }, { iconMenu = false; onChooseIcon() })
                    DropdownMenuItem({ Text("Remove picture") }, { iconMenu = false; onChange(action.copy(icon = "")) })
                }
            }
            CompactTextField(
                action.name, { onChange(action.copy(name = it)) }, Modifier.weight(0.34f), textStyle = small,
                placeholder = "Open in Studio",
            )
            var kindMenu by remember { mutableStateOf(false) }
            Box(Modifier.width(KIND_CELL)) {
                OutlinedButton(onClick = { kindMenu = true }, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("${kindLabel(action.kind)} ▾", fontSize = 12.sp, maxLines = 1)
                }
                DropdownMenu(kindMenu, { kindMenu = false }) {
                    TerminalAction.Kind.entries.forEach { kind ->
                        DropdownMenuItem({ Text(kindHint(kind)) }, { kindMenu = false; onChange(action.copy(kind = kind)) })
                    }
                }
            }
            Row(Modifier.weight(0.66f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                when (action.kind) {
                    TerminalAction.Kind.Type -> {
                        CompactTextField(
                            action.text, { onChange(action.copy(text = it)) }, Modifier.weight(1f), textStyle = small,
                            placeholder = "Run the tests and fix what fails",
                        )
                        Checkbox(action.enter, { onChange(action.copy(enter = it)) })
                        Text("Enter", fontSize = 12.sp, color = AerieColors.textMuted)
                    }
                    TerminalAction.Kind.Run -> CompactTextField(
                        action.text, { onChange(action.copy(text = it)) }, Modifier.weight(1f), textStyle = small,
                        placeholder = "studio64 {folder}",
                    )
                    TerminalAction.Kind.Script -> {
                        OutlinedButton(onClick = onChooseScript, Modifier.weight(0.5f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(action.scriptName.ifEmpty { "Choose script…" }, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        CompactTextField(
                            action.text, { onChange(action.copy(text = it)) }, Modifier.weight(0.5f), textStyle = small,
                            placeholder = "Arguments",
                        )
                        // In Claude Code workspaces: a ! shell command (runs at once), or a message to Claude.
                        Checkbox(action.shellInClaude, { onChange(action.copy(shellInClaude = it)) })
                        Text("! in Claude", fontSize = 12.sp, color = AerieColors.textMuted, maxLines = 1)
                    }
                }
            }
            Box(Modifier.width(REMOVE_CELL), contentAlignment = Alignment.Center) { SymbolButton("✕", "Remove this button", onRemove) }
        }
        val problem = action.problem.takeUnless { action.name.isBlank() && action.text.isBlank() && action.script.isBlank() }
        if (problem != null) HelpText(problem, color = AerieColors.error)
    }
}

private fun kindLabel(kind: TerminalAction.Kind) = when (kind) {
    TerminalAction.Kind.Type -> "Type"
    TerminalAction.Kind.Run -> "Run"
    TerminalAction.Kind.Script -> "Script"
}

private fun kindHint(kind: TerminalAction.Kind) = when (kind) {
    TerminalAction.Kind.Type -> "Type into the terminal"
    TerminalAction.Kind.Run -> "Run a command"
    TerminalAction.Kind.Script -> "Run a script file in the terminal"
}

private val ICON_CELL = 36.dp
private val KIND_CELL = 92.dp
private val REMOVE_CELL = 32.dp
