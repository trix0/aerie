package app.aerie.ui.sharing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aerie.agents.domain.AgentPreset
import app.aerie.sharing.application.ExportSetup
import app.aerie.sharing.application.ImportSetup
import app.aerie.sharing.application.OpenedSetup
import app.aerie.sharing.application.SETUP_EXTENSION
import app.aerie.sharing.domain.ProjectPart
import app.aerie.sharing.domain.SecretSlot
import app.aerie.sharing.domain.Secrets
import app.aerie.sharing.domain.SharedProject
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.projects.domain.Project
import app.aerie.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private const val SETUP_FILES = "Aerie setup files"

/** What an agent preset runs, for a row's description. */
private fun AgentPreset.detail(): String = command.ifBlank { "The shell" } + if (environment.isNotEmpty()) "  ·  ${environment.size} variable(s)" else ""

/** A part of a project, as a row label: "MCP servers (3)". */
private fun SharedProject.partLabel(part: ProjectPart): String = count(part)?.takeIf { it > 1 }?.let { "${part.label} ($it)" } ?: part.label

/**
 * "Export setup…": the user ticks what a colleague gets (settings, presets, projects and their parts), and saves it
 * to a setup file. Secrets are left out unless the user unticks that; what is left out is listed.
 */
@Composable
fun ExportSetupDialog(export: ExportSetup, onClose: () -> Unit) {
    val (draft, ids) = remember { export.draft() }
    var settings by remember { mutableStateOf(true) }
    val presets = remember { mutableStateMapOf<PresetId, Boolean>().apply { export.suggestedPresets().forEach { put(it, true) } } }
    // Projects with a repository start ticked, with every part they have.
    val projects = remember {
        mutableStateMapOf<ProjectId, Set<ProjectPart>>().apply {
            draft.projects.zip(ids).forEach { (p, id) -> if (p.remoteUrl != null || p.parts.isNotEmpty()) put(id, p.parts) }
        }
    }
    var leaveOutSecrets by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<ExportSetup.Result?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val choice = ExportSetup.Choice(settings, presets.filterValues { it }.keys, projects.toMap(), leaveOutSecrets)
    val secrets = remember(choice.copy(leaveOutSecrets = false)) { Secrets.found(export.preview(choice.copy(leaveOutSecrets = false))) }
    val nothing = !settings && choice.presets.isEmpty() && choice.projects.isEmpty()

    fun save() {
        val path = pickSaveFile("Save the setup for your colleague", "aerie-setup.$SETUP_EXTENSION", SETUP_EXTENSION, SETUP_FILES) ?: return
        busy = true
        scope.launch {
            result = withContext(Dispatchers.IO) { export(File(path), choice) }
            busy = false
        }
    }

    DialogFrame(
        "Export setup", onClose, null, width = 620.dp, scrollable = true,
        subtitle = "A file for a colleague: how Aerie is set up here, not your canvases, terminals or conversations.",
        footer = {
            if (result is ExportSetup.Result.Saved) {
                PrimaryButton("Done", onClose)
            } else {
                SecondaryButton("Cancel", onClose)
                PrimaryButton(if (busy) "Saving…" else "Save setup file…", ::save, enabled = !nothing && !busy)
            }
        },
    ) {
        when (val r = result) {
            is ExportSetup.Result.Saved -> {
                Notice(NoticeKind.Success, "Saved to ${r.file.path}") {
                    HelpText("Send it to your colleague. They open it in Aerie with Settings › Share › Import setup… (or the main menu).")
                }
                if (r.leftOut.isNotEmpty()) {
                    Notice(NoticeKind.Info, "Left out as secrets; your colleague is asked to fill them in:") {
                        ScrollingLines(r.leftOut.map { (owner, key) -> "$key  ·  $owner" }, mono = false)
                    }
                }
                return@DialogFrame
            }
            is ExportSetup.Result.Failed -> Notice(NoticeKind.Error, "Could not save it: ${r.reason}")
            ExportSetup.Result.NothingChosen -> Notice(NoticeKind.Warning, "Tick at least one thing to share.")
            null -> {}
        }

        Group(title = "App settings") {
            CheckRow(settings, { settings = it }, "Theme, terminal colours and font, interface size, summaries")
        }

        Group(title = "Agent presets", description = "Your own presets, and built-in ones you changed, are ticked.") {
            draft.presets.forEachIndexed { i, p ->
                if (i > 0) HorizontalLine()
                CheckRow(presets[p.id] == true, { presets[p.id] = it }, p.name, p.detail())
            }
        }

        Group(title = "Projects", description = "Your colleague's Aerie finds the repository by its address, or clones it.") {
            draft.projects.zip(ids).forEachIndexed { i, (p, id) ->
                if (i > 0) HorizontalLine()
                val chosen = projects[id]
                CheckRow(
                    chosen != null, { on -> if (on) projects[id] = p.parts else projects.remove(id) },
                    p.name, p.remoteUrl ?: "No repository address: your colleague chooses its folder.",
                )
                if (chosen != null && p.parts.isNotEmpty()) {
                    Column(Modifier.padding(start = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        ProjectPart.entries.filter { it in p.parts }.forEach { part ->
                            CheckRow(part in chosen, { on -> projects[id] = if (on) chosen + part else chosen - part }, p.partLabel(part), part.detail)
                        }
                    }
                }
            }
        }

        Group(title = "Secrets") {
            CheckRow(
                leaveOutSecrets, { leaveOutSecrets = it }, "Leave out secrets",
                "Variables and headers that look like tokens, passwords or keys are left blank; your colleague fills in their own.",
            )
            if (secrets.isNotEmpty()) {
                HelpText(if (leaveOutSecrets) "Left out:" else "These go into the file as they are:")
                ScrollingLines(secrets.map { (owner, key) -> "$key  ·  $owner" }, maxHeight = 120.dp, mono = false)
            } else {
                HelpText("Nothing ticked looks like a secret.")
            }
        }
    }
}

/**
 * "Import setup…" for a setup file a colleague sent: the user ticks what to take, says where each project's repository
 * is (their own project with the same address, a folder with it, or a new folder to clone into) and fills in the
 * secrets that were left out (or leaves them for later).
 */
@Composable
fun ImportSetupDialog(opened: OpenedSetup, import: ImportSetup, ownProjects: List<Project>, onClose: () -> Unit) {
    val setup = opened.setup
    val start = remember { import.everything(opened) }
    var settings by remember { mutableStateOf(start.settings) }
    val presets = remember { mutableStateMapOf<PresetId, Boolean>().apply { start.presets.forEach { put(it, true) } } }
    val picks = remember { mutableStateMapOf<Int, ImportSetup.ProjectChoice>().apply { start.projects.forEach { put(it.index, it) } } }
    val folders = remember { mutableStateMapOf<Int, String>().apply { setup.projects.forEachIndexed { i, p -> put(i, import.suggestedFolder(p)) } } }
    val secrets = remember { mutableStateMapOf<SecretSlot, String>() }
    var result by remember { mutableStateOf<ImportSetup.Result?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val slots = setup.missingSecrets.filter { slot ->
        when (val place = slot.place) {
            is SecretSlot.Place.Preset -> presets[place.id] == true
            is SecretSlot.Place.Server -> picks[place.project]?.parts?.contains(ProjectPart.McpServers) == true
        }
    }
    val nothing = !settings && presets.none { it.value } && picks.isEmpty()

    fun run() {
        busy = true
        val choice = ImportSetup.Choice(settings, presets.filterValues { it }.keys, picks.values.sortedBy { it.index }, secrets.toMap())
        scope.launch {
            result = withContext(Dispatchers.IO) { import(opened, choice) }
            busy = false
        }
    }

    val date = setup.exportedAt.takeIf { it > 0 }?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    DialogFrame(
        "Import setup", onClose, null, width = 660.dp, scrollable = true,
        subtitle = opened.source.name + (date?.let { "  ·  exported $it" } ?: ""),
        footer = {
            if (result != null) {
                PrimaryButton("Done", onClose)
            } else {
                SecondaryButton("Cancel", onClose)
                PrimaryButton(if (busy) "Importing…" else "Import", ::run, enabled = !nothing && !busy)
            }
        },
    ) {
        result?.let { r ->
            Notice(if (r.problems.isEmpty()) NoticeKind.Success else NoticeKind.Warning, if (r.done.isEmpty()) "Nothing was imported." else "Imported:") {
                if (r.done.isNotEmpty()) ScrollingLines(r.done, mono = false)
            }
            if (r.cloning.isNotEmpty()) {
                Notice(NoticeKind.Progress, "Cloning in the background (Settings › Sync › This computer shows how it goes):") {
                    ScrollingLines(r.cloning, mono = false)
                }
            }
            if (r.problems.isNotEmpty()) Notice(NoticeKind.Error, "Not imported:") { ScrollingLines(r.problems, mono = false) }
            if (slots.any { secrets[it].isNullOrBlank() }) {
                HelpText("Secrets you left blank can be filled in later: Agent presets… and MCP servers for each project.")
            }
            return@DialogFrame
        }

        Notice(NoticeKind.Warning, "Terminal buttons and workspace scripts run commands on your computer. Import setups only from people you trust.")

        if (setup.settings != null) {
            Group(title = "App settings") {
                CheckRow(settings, { settings = it }, "Theme, terminal colours and font, interface size, summaries", "Replaces yours.")
            }
        }

        if (setup.presets.isNotEmpty()) {
            Group(title = "Agent presets", description = "A preset you already have from this setup is replaced.") {
                setup.presets.forEachIndexed { i, p ->
                    if (i > 0) HorizontalLine()
                    CheckRow(presets[p.id] == true, { presets[p.id] = it }, p.name, p.detail())
                }
            }
        }

        if (setup.projects.isNotEmpty()) {
            Group(title = "Projects", description = "Shared MCP servers, links and buttons are added to yours; one with the same name is replaced.") {
                setup.projects.forEachIndexed { i, p ->
                    if (i > 0) HorizontalLine()
                    val pick = picks[i]
                    CheckRow(
                        pick != null, { on -> if (on) picks[i] = start.projects[i] else picks.remove(i) },
                        p.name, p.remoteUrl ?: "No repository address",
                    )
                    if (pick != null) {
                        Column(Modifier.padding(start = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                            ProjectTarget(i, p, pick, import.match(p), folders, ownProjects) { picks[i] = it }
                            ProjectPart.entries.filter { it in p.parts }.forEach { part ->
                                CheckRow(part in pick.parts, { on -> picks[i] = pick.copy(parts = if (on) pick.parts + part else pick.parts - part) }, p.partLabel(part), part.detail)
                            }
                        }
                    }
                }
            }
        }

        if (slots.isNotEmpty()) {
            Group(title = "Secrets", description = "Left out of the file. Fill in yours, or leave them blank and fill them in later.") {
                slots.forEach { slot ->
                    Field(secrets[slot].orEmpty(), { secrets[slot] = it }, "${slot.key}  ·  ${slot.owner}", password = true, mono = true)
                }
            }
        }
    }
}

/** Where a shared project goes: into the user's project with the same repository, or a folder (a repository there, or a clone). */
@Composable
private fun ProjectTarget(
    index: Int,
    shared: SharedProject,
    pick: ImportSetup.ProjectChoice,
    match: Project?,
    folders: MutableMap<Int, String>,
    ownProjects: List<Project>,
    onChange: (ImportSetup.ProjectChoice) -> Unit,
) {
    val folder = folders[index].orEmpty()
    if (match != null && ownProjects.any { it.id == match.id }) {
        RadioRow(pick.target is ImportSetup.Target.Existing, { onChange(pick.copy(target = ImportSetup.Target.Existing(match.id))) },
            "Into your project “${match.name}”", match.repoPath)
        RadioRow(pick.target is ImportSetup.Target.Folder, { onChange(pick.copy(target = ImportSetup.Target.Folder(folder))) },
            "As a new project")
    }
    if (pick.target is ImportSetup.Target.Folder) {
        val dir = File(folder.trim())
        val help = when {
            folder.isBlank() -> "Choose where the repository is, or where to clone it."
            dir.isDirectory && dir.list()?.isNotEmpty() == true -> "Aerie adds the repository in this folder."
            shared.remoteUrl != null -> "Aerie clones ${shared.remoteUrl} into this folder."
            else -> null
        }
        val error = if (folder.isNotBlank() && !(dir.isDirectory && dir.list()?.isNotEmpty() == true) && shared.remoteUrl == null) {
            "The setup has no address to clone from: choose the folder of your copy of the repository."
        } else null
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Top) {
            Field(folder, { folders[index] = it; onChange(pick.copy(target = ImportSetup.Target.Folder(it))) }, "Repository folder",
                Modifier.weight(1f), help = help, error = error, mono = true)
            // Level with the text box, below the field's label.
            SecondaryButton("Choose…", {
                pickFolder("Folder of ${shared.name}")?.let { folders[index] = it; onChange(pick.copy(target = ImportSetup.Target.Folder(it))) }
            }, Modifier.padding(top = 19.dp))
        }
    }
}
