package app.aerie.sharing.application

import app.aerie.agents.application.PresetStore
import app.aerie.canvas.application.BackgroundPictures
import app.aerie.projects.application.ActionFiles
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.ProjectEvent
import app.aerie.projects.domain.TerminalAction
import app.aerie.projects.domain.WorktreeCopies
import app.aerie.settings.application.UpdateSettings
import app.aerie.sharing.domain.ProjectPart
import app.aerie.sharing.domain.RemoteAddress
import app.aerie.sharing.domain.SecretSlot
import app.aerie.sharing.domain.SharedProject
import app.aerie.sharing.domain.SharedSetup
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.sync.domain.HomeRewrite
import java.io.File

/**
 * Use case: "Import setup…": takes what the user ticked from a colleague's setup file. Settings replace these (but
 * whether "Get started" shows); presets are added or replace the one with the same id; a project's parts go into the
 * user's project with the same repository, or into a new project for a folder: a repository already there is added, a
 * folder that does not exist yet gets a clone of the repository ([cloneMissing], in the background).
 */
class ImportSetup(
    private val projects: ProjectStore,
    private val presets: PresetStore,
    private val updateSettings: UpdateSettings,
    private val addProject: AddProject,
    private val actionFiles: ActionFiles,
    private val pictures: BackgroundPictures,
    private val files: SetupFiles,
    /** This computer's home folder and its separator. */
    private val home: Pair<String, Char>,
    /** Clones the projects whose repository is not here yet (blocks while git runs). */
    private val cloneMissing: () -> Unit = {},
) {
    sealed interface Target {
        /** Into the user's own project. */
        data class Existing(val id: ProjectId) : Target
        /** A new project for this folder: a repository there, or a clone made there. */
        data class Folder(val path: String) : Target
    }

    /** Project [index] of the setup, with the [parts] to take, into [target]. */
    data class ProjectChoice(val index: Int, val parts: Set<ProjectPart>, val target: Target)

    data class Choice(
        val settings: Boolean,
        val presets: Set<PresetId>,
        val projects: List<ProjectChoice>,
        val secrets: Map<SecretSlot, String> = emptyMap(),
    )

    data class Result(
        /** What was taken, one line each. */
        val done: List<String>,
        /** What could not be, one line each. */
        val problems: List<String>,
        /** Repositories being cloned in the background. */
        val cloning: List<String>,
    )

    /** Reads the setup file [file] (see [SetupFiles.read]), with paths under the exporter's home moved to this one's. */
    fun open(file: File): OpenedSetup {
        val opened = files.read(file)
        val setup = opened.setup
        val rewrite = setup.home?.let { HomeRewrite(HomeRewrite.Home(it, setup.separator), HomeRewrite.Home(home.first, home.second)) }
        return if (rewrite == null || !rewrite.changesAnything) opened else opened.copy(setup = setup.mapPaths(rewrite::rewrite))
    }

    /** The user's project with the same repository as [shared], if there is one. */
    fun match(shared: SharedProject): Project? =
        projects.projects.value.projects.firstOrNull { RemoteAddress.same(it.remoteUrl, shared.remoteUrl) }

    /** Where a new project's clone would go: next to the user's other repositories, else in the home folder. */
    fun suggestedFolder(shared: SharedProject): String {
        val name = shared.remoteUrl?.let(RemoteAddress::name) ?: shared.name.replace(Regex("[^A-Za-z0-9._-]"), "-")
        val parent = projects.projects.value.projects.mapNotNull { it.repoPath?.let(::File)?.parentFile }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: File(home.first)
        return File(parent, name).path
    }

    /** The choice that takes everything, each project into the user's matching one or a suggested folder. */
    fun everything(opened: OpenedSetup): Choice = Choice(
        settings = opened.setup.settings != null,
        presets = opened.setup.presets.map { it.id }.toSet(),
        projects = opened.setup.projects.mapIndexed { i, p ->
            ProjectChoice(i, p.parts, match(p)?.let { Target.Existing(it.id) } ?: Target.Folder(suggestedFolder(p)))
        },
    )

    /** Takes [choice] from [opened]. Runs git (adding a repository), so call it off the UI thread. */
    operator fun invoke(opened: OpenedSetup, choice: Choice): Result {
        val setup = opened.setup.withSecrets(choice.secrets)
        val done = mutableListOf<String>()
        val problems = mutableListOf<String>()
        val cloning = mutableListOf<String>()

        val shared = setup.settings
        if (choice.settings && shared != null) {
            updateSettings { own -> shared.copy(showGetStarted = own.showGetStarted) }
            done += "Settings"
        }

        val chosenPresets = setup.presets.filter { it.id in choice.presets }
        if (chosenPresets.isNotEmpty()) {
            presets.change { library -> chosenPresets.fold(library) { lib, p -> if (lib.find(p.id) != null) lib.update(p) else lib.add(p) } }
            done += "Presets: " + chosenPresets.joinToString { it.name }
        }
        val known = presets.library.value.presets.map { it.id }.toSet()

        choice.projects.forEach { pick ->
            val project = setup.projects.getOrNull(pick.index) ?: return@forEach
            val id = when (val target = pick.target) {
                is Target.Existing -> target.id.takeIf { projects.projects.value.find(it) != null }
                    ?: run { problems += "${project.name}: that project is gone."; null }
                is Target.Folder -> projectFor(project, target.path, problems, cloning)
            } ?: return@forEach
            val issues = takeProject(id, project.only(pick.parts), opened.attachments, known)
            problems += issues.map { "${project.name}: $it" }
            done += project.name + (pick.parts.takeIf { it.isNotEmpty() }?.joinToString(prefix = ": ") { it.label.lowercase() } ?: "")
        }
        if (cloning.isNotEmpty()) cloneMissing()
        return Result(done, problems, cloning)
    }

    /** The project for [folder]: added if it holds a repository, made (to be cloned) if it does not exist; null if neither. */
    private fun projectFor(shared: SharedProject, folder: String, problems: MutableList<String>, cloning: MutableList<String>): ProjectId? {
        val dir = File(folder.trim()).absoluteFile
        if (folder.isBlank()) { problems += "${shared.name}: choose a folder."; return null }
        // An empty folder is where the clone goes: git clones into it once it is gone.
        if (dir.isDirectory && dir.list()?.isEmpty() == true) dir.delete()
        if (dir.isDirectory) {
            return when (val added = addProject(dir.path)) {
                is AddProject.Result.Added -> added.id
                is AddProject.Result.AlreadyAdded -> added.id
                AddProject.Result.NotARepository -> { problems += "${shared.name}: ${dir.path} is not a git repository, nor empty."; null }
            }
        }
        val url = shared.remoteUrl ?: run { problems += "${shared.name}: the setup has no repository address to clone; choose its folder."; return null }
        val id = ProjectId.new()
        projects.change(ProjectEvent.ProjectAdded(id)) { it.add(Project(id, shared.name, dir.path, shared.baseBranch, remoteUrl = url)) }
        cloning += "${shared.name} into ${dir.path}"
        return id
    }

    /** Puts [shared]'s parts into project [id]; returns what was left out and why. */
    private fun takeProject(id: ProjectId, shared: SharedProject, attachments: Map<String, File>, known: Set<PresetId>): List<String> {
        val issues = mutableListOf<String>()
        val servers = shared.mcpServers?.mapNotNull { s ->
            val clean = McpServer.cleaned(s)
            McpServer.problemWith(clean)?.let { issues += "MCP server ${s.name} left out: $it"; null } ?: clean
        }
        val rules = shared.linkRules?.filter { r -> (r.problem == null).also { if (!it) issues += "Link ${r.detect} left out: ${r.problem}" } }
        val actions = shared.terminalActions?.mapNotNull { a -> keptFiles(a.cleaned(), attachments, issues) }
            ?.filter { a -> (a.problem == null).also { if (!it) issues += "Button ${a.name} left out: ${a.problem}" } }
        val scripts = shared.workspaceScripts?.let {
            when (val r = ExternalWorkspaces.clean(it)) {
                is ExternalWorkspaces.Result.Cleaned -> r.settings
                is ExternalWorkspaces.Result.Refused -> { issues += "Workspace scripts left out: ${r.reason}"; null }
            }
        }
        val copies = shared.copyIntoWorktrees?.let {
            when (val r = WorktreeCopies.clean(it)) {
                is WorktreeCopies.Result.Cleaned -> r.entries
                is WorktreeCopies.Result.Refused -> { issues += "Files copied into worktrees left out: ${r.reason}"; null }
            }
        }
        val usable = shared.copy(mcpServers = servers, linkRules = rules, terminalActions = actions, workspaceScripts = scripts, copyIntoWorktrees = copies)
        projects.change(null) { list ->
            val own = list.find(id) ?: return@change list
            list.replace(usable.applyTo(own, usable.parts, known))
        }
        shared.background?.let { bg ->
            val picture = bg.picture?.let { name -> attachments[name]?.let { pictures.import(it.path) } }
            if (bg.picture != null && picture == null) issues += "The background picture is missing from the file."
            projects.canvasOf(id)?.change { it.setBackground(bg.copy(picture = picture)) }
        }
        return issues
    }

    /** [action] with its picture and script kept here under new names; null (and an issue) when its script is missing. */
    private fun keptFiles(action: TerminalAction, attachments: Map<String, File>, issues: MutableList<String>): TerminalAction? {
        val icon = action.icon.takeIf { it.isNotBlank() }?.let { name -> attachments[name]?.let { actionFiles.importIcon(it.path) } }.orEmpty()
        if (action.kind != TerminalAction.Kind.Script) return action.copy(icon = icon)
        val script = attachments[action.script]?.let { actionFiles.importScript(it.path) }
            ?: run { issues += "Button ${action.name} left out: its script is missing from the file."; return null }
        return action.copy(icon = icon, script = script)
    }
}
