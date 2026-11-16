package app.aerie.sharing.domain

import app.aerie.agents.domain.AgentPreset
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.TerminalAction
import app.aerie.settings.domain.AppSettings
import app.aerie.shared.kernel.PresetId

/**
 * A setup one user hands to another (a colleague) in a setup file: how Aerie is set up, never what was done in it. It
 * holds app settings, agent presets and, per project, how it is set up. Not in it: canvases, workspaces, notes,
 * scrollback, conversations, sync, this computer's files. Secrets can be left out ([Secrets]): their values are blank.
 */
data class SharedSetup(
    /** Null: not shared. */
    val settings: AppSettings? = null,
    val presets: List<AgentPreset> = emptyList(),
    val projects: List<SharedProject> = emptyList(),
    /** When it was exported (epoch milliseconds). */
    val exportedAt: Long = 0,
    /** The exporter's home folder and its separator, so paths under it move to the importer's ([app.aerie.sync.domain.HomeRewrite]). */
    val home: String? = null,
    val separator: Char = '/',
) {
    val isEmpty: Boolean get() = settings == null && presets.isEmpty() && projects.isEmpty()

    /** Every variable and header with a blank value: what the importer is asked to fill in. */
    val missingSecrets: List<SecretSlot>
        get() = presets.flatMap { p -> p.environment.filterValues { it.isBlank() }.keys.map { SecretSlot(SecretSlot.Place.Preset(p.id), p.name, it) } } +
            projects.flatMapIndexed { index, project ->
                project.mcpServers.orEmpty().flatMap { s ->
                    blankKeys(s).map { SecretSlot(SecretSlot.Place.Server(index, s.name), "${s.name} (${project.name})", it) }
                }
            }

    /** This setup with [values] filled into the blank variables and headers they name; blanks not given stay blank. */
    fun withSecrets(values: Map<SecretSlot, String>): SharedSetup {
        if (values.isEmpty()) return this
        fun fill(place: SecretSlot.Place, entries: Map<String, String>) = entries.mapValues { (key, value) ->
            if (value.isNotBlank()) value else values.entries.firstOrNull { it.key.place == place && it.key.key == key }?.value?.trim() ?: value
        }
        return copy(
            presets = presets.map { it.copy(environment = fill(SecretSlot.Place.Preset(it.id), it.environment)) },
            projects = projects.mapIndexed { index, project ->
                project.copy(mcpServers = project.mcpServers?.map { s ->
                    val place = SecretSlot.Place.Server(index, s.name)
                    when (s) {
                        is McpServer.Stdio -> s.copy(environment = fill(place, s.environment))
                        is McpServer.Http -> s.copy(headers = fill(place, s.headers))
                    }
                })
            },
        )
    }

    /** This setup with [rewrite] applied to every path-like text (repository-relative folders, commands, scripts' arguments). */
    fun mapPaths(rewrite: (String) -> String): SharedSetup = copy(
        presets = presets.map { it.copy(command = rewrite(it.command)) },
        projects = projects.map { p ->
            p.copy(
                mcpServers = p.mcpServers?.map { s ->
                    when (s) {
                        is McpServer.Stdio -> s.copy(command = rewrite(s.command), args = s.args.map(rewrite))
                        is McpServer.Http -> s
                    }
                },
                terminalActions = p.terminalActions?.map { if (it.kind == TerminalAction.Kind.Type) it else it.copy(text = rewrite(it.text)) },
                workspaceScripts = p.workspaceScripts?.let {
                    it.copy(folder = rewrite(it.folder), create = rewrite(it.create), launch = rewrite(it.launch), remove = rewrite(it.remove))
                },
            )
        },
    )

    private fun blankKeys(s: McpServer) = when (s) {
        is McpServer.Stdio -> s.environment.filterValues { it.isBlank() }.keys
        is McpServer.Http -> s.headers.filterValues { it.isBlank() }.keys
    }
}

/**
 * How one project is set up, as shared. Its repository is found by [remoteUrl] (the importer's own project with the
 * same address, or a clone of it). A null part was not shared ([parts]).
 */
data class SharedProject(
    val name: String,
    val remoteUrl: String? = null,
    val baseBranch: String? = null,
    val defaultPresetId: PresetId? = null,
    val masterPresetId: PresetId? = null,
    val shareAerie: Boolean = false,
    val mcpServers: List<McpServer>? = null,
    val linkRules: List<LinkRule>? = null,
    val terminalActions: List<TerminalAction>? = null,
    val workspaceScripts: ExternalWorkspaces? = null,
    val copyIntoWorktrees: List<String>? = null,
    val background: CanvasBackground? = null,
) {
    val parts: Set<ProjectPart>
        get() = buildSet {
            if (mcpServers != null) add(ProjectPart.McpServers)
            if (linkRules != null) add(ProjectPart.LinkRules)
            if (terminalActions != null) add(ProjectPart.TerminalButtons)
            if (workspaceScripts != null) add(ProjectPart.WorkspaceScripts)
            if (copyIntoWorktrees != null) add(ProjectPart.WorktreeCopies)
            if (background != null) add(ProjectPart.Background)
        }

    /** This project with only [keep] of its parts. */
    fun only(keep: Set<ProjectPart>): SharedProject = copy(
        mcpServers = mcpServers.takeIf { ProjectPart.McpServers in keep },
        linkRules = linkRules.takeIf { ProjectPart.LinkRules in keep },
        terminalActions = terminalActions.takeIf { ProjectPart.TerminalButtons in keep },
        workspaceScripts = workspaceScripts.takeIf { ProjectPart.WorkspaceScripts in keep },
        copyIntoWorktrees = copyIntoWorktrees.takeIf { ProjectPart.WorktreeCopies in keep },
        background = background.takeIf { ProjectPart.Background in keep },
    )

    /** How much a part holds, for "MCP servers (3)"; null when it is not shared. */
    fun count(part: ProjectPart): Int? = when (part) {
        ProjectPart.McpServers -> mcpServers?.size
        ProjectPart.LinkRules -> linkRules?.size
        ProjectPart.TerminalButtons -> terminalActions?.size
        ProjectPart.WorkspaceScripts -> workspaceScripts?.let { 1 }
        ProjectPart.WorktreeCopies -> copyIntoWorktrees?.size
        ProjectPart.Background -> background?.let { 1 }
    }

    /**
     * [project] with this setup's [parts] put in: lists are merged (a shared MCP server, link rule or button replaces the
     * one of the same name, the others stay), the workspace scripts replace the importer's (the background belongs to the
     * canvas, see [background]). The base branch is taken, and the preset choices when those presets are in [knownPresets].
     */
    fun applyTo(project: Project, parts: Set<ProjectPart> = this.parts, knownPresets: Set<PresetId> = emptySet()): Project {
        val use = parts intersect this.parts
        fun preset(shared: PresetId?, own: PresetId?) = shared?.takeIf { it in knownPresets } ?: own
        return project.copy(
            baseBranch = baseBranch ?: project.baseBranch,
            remoteUrl = project.remoteUrl ?: remoteUrl,
            defaultPresetId = preset(defaultPresetId, project.defaultPresetId),
            masterPresetId = preset(masterPresetId, project.masterPresetId),
            shareAerie = if (ProjectPart.McpServers in use) shareAerie else project.shareAerie,
            mcpServers = if (ProjectPart.McpServers in use) merge(project.mcpServers, mcpServers!!) { it.name.lowercase() } else project.mcpServers,
            linkRules = if (ProjectPart.LinkRules in use) merge(project.linkRules, linkRules!!) { it.detect.trim() } else project.linkRules,
            terminalActions = if (ProjectPart.TerminalButtons in use) merge(project.terminalActions, terminalActions!!) { it.name.trim().lowercase() } else project.terminalActions,
            externalWorkspaces = if (ProjectPart.WorkspaceScripts in use) workspaceScripts else project.externalWorkspaces,
            copyIntoWorktrees = if (ProjectPart.WorktreeCopies in use) (project.copyIntoWorktrees + copyIntoWorktrees!!).distinct() else project.copyIntoWorktrees,
        )
    }

    companion object {
        /** How [project] is set up, every part that holds something shared. Its canvas' [background] if given. */
        fun of(project: Project, background: CanvasBackground? = null): SharedProject = SharedProject(
            name = project.name,
            remoteUrl = project.remoteUrl,
            baseBranch = project.baseBranch,
            defaultPresetId = project.defaultPresetId,
            masterPresetId = project.masterPresetId,
            shareAerie = project.shareAerie,
            mcpServers = project.mcpServers.takeIf { it.isNotEmpty() || project.shareAerie },
            linkRules = project.linkRules.takeIf { it.isNotEmpty() },
            terminalActions = project.terminalActions.takeIf { it.isNotEmpty() },
            workspaceScripts = project.externalWorkspaces,
            copyIntoWorktrees = project.copyIntoWorktrees.takeIf { it.isNotEmpty() },
            background = background?.takeIf { it != CanvasBackground() },
        )

        /** [shared] in place of the items of [own] with the same key, then the other shared ones at the end. */
        private fun <T> merge(own: List<T>, shared: List<T>, key: (T) -> String): List<T> {
            val byKey = shared.associateBy(key)
            val replaced = own.map { byKey[key(it)] ?: it }
            val ownKeys = own.map(key).toSet()
            return replaced + shared.filter { key(it) !in ownKeys }
        }
    }
}

/** The parts of a project's setup the user can share or take, each on its own. */
enum class ProjectPart(val label: String, val detail: String) {
    McpServers("MCP servers", "The servers agents get, and whether they get Aerie's own"),
    LinkRules("Links", "Text in terminals that becomes a link, e.g. Jira keys"),
    TerminalButtons("Terminal buttons", "With their pictures and scripts"),
    WorkspaceScripts("Workspace scripts", "Where outside workspaces live, and the commands that create, launch and remove them"),
    WorktreeCopies("Files copied into worktrees", "e.g. .env"),
    Background("Canvas background", "Pattern, colour and picture"),
}

/** A variable or header left blank in a setup, which the importer can fill in: [key] of [owner] (a preset, or an MCP server). */
data class SecretSlot(val place: Place, val owner: String, val key: String) {
    sealed interface Place {
        data class Preset(val id: PresetId) : Place
        /** An MCP server of the setup's project at [project] (its index). */
        data class Server(val project: Int, val name: String) : Place
    }
}

/**
 * Which values in a setup look like secrets (tokens, passwords, keys), to leave out of a setup handed to someone else:
 * by the variable's or header's name, or by how the value looks.
 */
object Secrets {
    // "token" but not "tokens" (MAX_OUTPUT_TOKENS is a number, not a secret).
    private val NAME = Regex("(?i)(token(?!s)|secret|passw|pwd|api[_-]?key|apikey|auth|credential|private[_-]?key|cookie)")
    private val VALUE = Regex("^(Bearer |Basic |ghp_|gho_|github_pat_|glpat-|sk-|xox[abprs]-|AKIA|AIza)")

    fun looksSecret(key: String, value: String): Boolean = value.isNotBlank() && (NAME.containsMatchIn(key) || VALUE.containsMatchIn(value.trim()))

    /** What [setup] would leave out: owner and key of every value that looks like a secret. */
    fun found(setup: SharedSetup): List<Pair<String, String>> =
        setup.presets.flatMap { p -> p.environment.filter { looksSecret(it.key, it.value) }.keys.map { p.name to it } } +
            setup.projects.flatMap { project ->
                project.mcpServers.orEmpty().flatMap { s -> entries(s).filter { looksSecret(it.key, it.value) }.keys.map { "${s.name} (${project.name})" to it } }
            }

    /** [setup] with every value that looks like a secret blanked. */
    fun leftOut(setup: SharedSetup): SharedSetup {
        fun blank(entries: Map<String, String>) = entries.mapValues { (k, v) -> if (looksSecret(k, v)) "" else v }
        return setup.copy(
            presets = setup.presets.map { it.copy(environment = blank(it.environment)) },
            projects = setup.projects.map { p ->
                p.copy(mcpServers = p.mcpServers?.map { s ->
                    when (s) {
                        is McpServer.Stdio -> s.copy(environment = blank(s.environment))
                        is McpServer.Http -> s.copy(headers = blank(s.headers))
                    }
                })
            },
        )
    }

    private fun entries(s: McpServer) = when (s) {
        is McpServer.Stdio -> s.environment
        is McpServer.Http -> s.headers
    }
}

/** Repository addresses compared loosely: `git@github.com:me/app.git` and `https://github.com/me/app` are the same. */
object RemoteAddress {
    fun key(url: String): String {
        var u = url.trim().lowercase().removeSuffix("/").removeSuffix(".git")
        u = u.replace(Regex("^[a-z+]+://"), "").replace(Regex("^[^@/]+@"), "")
        // scp style "host:owner/repo"
        u = u.replaceFirst(Regex("^([^/:]+):(?!\\d+/)"), "$1/")
        u = u.replaceFirst(Regex("^([^/:]+):\\d+/"), "$1/")
        return u
    }

    fun same(a: String?, b: String?): Boolean = a != null && b != null && key(a) == key(b)

    /** The repository's own name, e.g. `app` for `git@github.com:me/app.git`. */
    fun name(url: String): String = key(url).substringAfterLast('/').ifEmpty { "repository" }
}
