package app.aerie.projects.domain

import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId

/**
 * One repository the user works on, with its own canvas. A project without [repoPath] is "plain": its
 * workspaces are ordinary terminals without worktrees.
 */
data class Project(
    val id: ProjectId,
    val name: String,
    val repoPath: String? = null,
    /** The branch new workspaces start from; detected from the repo when the project is added. */
    val baseBranch: String? = null,
    /** The agent preset new workspaces start with; null (or a deleted preset) means Shell. */
    val defaultPresetId: PresetId? = null,
    /** MCP servers every agent started here gets (if its preset takes them), in the order shown. */
    val mcpServers: List<McpServer> = emptyList(),
    /** Whether those agents also get Aerie's own MCP server, so they can read terminals, edit notes and so on. */
    val shareAerie: Boolean = false,
    /** The agent preset the project's master terminal runs; null means the built-in Claude Code. */
    val masterPresetId: PresetId? = null,
    /** Untracked files copied into every new worktree, e.g. `.env` (see [WorktreeCopies]). */
    val copyIntoWorktrees: List<String> = emptyList(),
    /** Where workspaces made outside Aerie live, so they can be imported; null: not set. */
    val externalWorkspaces: ExternalWorkspaces? = null,
    /** Text in this project's terminals that becomes a link (e.g. Jira keys), in the order tried. */
    val linkRules: List<LinkRule> = emptyList(),
    /** Buttons on every terminal of this project (type a text or run a command), in the order shown. */
    val terminalActions: List<TerminalAction> = emptyList(),
    /** Where [repoPath] is cloned from (git's `origin`), so another computer can clone it again; null: not known. */
    val remoteUrl: String? = null,
    /** Run when a workspace here is force-deleted (see [ForceDeleteCommand]); blank: none. */
    val forceDeleteCommand: String = "",
) {
    fun mcpServer(name: String): McpServer? = mcpServers.firstOrNull { it.name.equals(name, ignoreCase = true) }
}

/**
 * Aggregate: all projects the user has added and which one is on screen. There is always at least one project,
 * and [activeId] always names one of them.
 */
data class ProjectList(val projects: List<Project>, val activeId: ProjectId) {
    init {
        require(projects.any { it.id == activeId }) { "The active project must be in the list" }
        require(projects.distinctBy { it.id }.size == projects.size) { "Project ids must be unique" }
    }

    val active: Project get() = projects.first { it.id == activeId }

    fun find(id: ProjectId): Project? = projects.firstOrNull { it.id == id }

    /** Adds [project] and makes it the active one. */
    fun add(project: Project): ProjectList {
        require(find(project.id) == null) { "Project ${project.id.value} already exists" }
        return copy(projects = projects + project, activeId = project.id)
    }

    fun switchTo(id: ProjectId): ProjectList = if (find(id) == null) this else copy(activeId = id)

    /** Changes a project's settings; blank names are ignored, a blank base branch means "none". */
    fun update(
        id: ProjectId,
        name: String? = null,
        baseBranch: String? = null,
        defaultPresetId: PresetId? = null,
        shareAerie: Boolean? = null,
        masterPresetId: PresetId? = null,
        copyIntoWorktrees: List<String>? = null,
        forceDeleteCommand: String? = null,
    ): ProjectList = map(id) { p ->
        p.copy(
            name = name?.trim()?.takeIf { it.isNotEmpty() } ?: p.name,
            baseBranch = if (baseBranch == null) p.baseBranch else baseBranch.trim().takeIf { it.isNotEmpty() },
            defaultPresetId = defaultPresetId ?: p.defaultPresetId,
            shareAerie = shareAerie ?: p.shareAerie,
            masterPresetId = masterPresetId ?: p.masterPresetId,
            copyIntoWorktrees = copyIntoWorktrees ?: p.copyIntoWorktrees,
            forceDeleteCommand = forceDeleteCommand?.trim() ?: p.forceDeleteCommand,
        )
    }

    /**
     * Why [server] cannot be added to project [id] (or replace its server named [replacing]): an invalid server or a
     * name another of its servers has. Null if it can.
     */
    fun mcpServerProblem(id: ProjectId, server: McpServer, replacing: String? = null): String? {
        val project = find(id) ?: return "No such project."
        val clean = McpServer.cleaned(server)
        McpServer.problemWith(clean)?.let { return it }
        val other = project.mcpServer(clean.name)
        if (other != null && !other.name.equals(replacing, ignoreCase = true)) return "There already is a server named “${other.name}”."
        if (replacing != null && project.mcpServer(replacing) == null) return "There is no server named “$replacing”."
        return null
    }

    /** Adds [server] to project [id] (at the end), or puts it in place of the one named [replacing]. */
    fun putMcpServer(id: ProjectId, server: McpServer, replacing: String? = null): ProjectList {
        require(mcpServerProblem(id, server, replacing) == null) { mcpServerProblem(id, server, replacing)!! }
        val clean = McpServer.cleaned(server)
        return map(id) { p ->
            val old = replacing?.let { p.mcpServer(it) }
            p.copy(mcpServers = if (old == null) p.mcpServers + clean else p.mcpServers.map { if (it == old) clean else it })
        }
    }

    /** Sets where project [id]'s external workspaces live ([settings] already cleaned, see [ExternalWorkspaces.clean]); null clears it. */
    fun setExternalWorkspaces(id: ProjectId, settings: ExternalWorkspaces?): ProjectList = map(id) { it.copy(externalWorkspaces = settings) }

    fun setLinkRules(id: ProjectId, rules: List<LinkRule>): ProjectList = map(id) { it.copy(linkRules = rules) }

    /** Notes where project [id]'s repository is cloned from; blank: not known. */
    fun setRemoteUrl(id: ProjectId, url: String?): ProjectList = map(id) { it.copy(remoteUrl = url?.trim()?.ifEmpty { null }) }

    /** Puts [project] in place of the one with its id; unknown ids change nothing. */
    fun replace(project: Project): ProjectList = map(project.id) { project }

    fun setTerminalActions(id: ProjectId, actions: List<TerminalAction>): ProjectList = map(id) { it.copy(terminalActions = actions) }

    fun removeMcpServer(id: ProjectId, name: String): ProjectList =
        map(id) { p -> p.copy(mcpServers = p.mcpServers.filterNot { it.name.equals(name, ignoreCase = true) }) }

    private fun map(id: ProjectId, transform: (Project) -> Project) =
        copy(projects = projects.map { if (it.id == id) transform(it) else it })

    /** Whether [id] may be removed: the last project cannot be. */
    fun canRemove(id: ProjectId): Boolean = find(id) != null && projects.size > 1

    /** Forgets a project. If it was the active one, the project before it (or the first) becomes active. */
    fun remove(id: ProjectId): ProjectList {
        if (!canRemove(id)) return this
        val index = projects.indexOfFirst { it.id == id }
        val rest = projects.filterNot { it.id == id }
        val active = if (activeId == id) rest[(index - 1).coerceAtLeast(0)].id else activeId
        return ProjectList(rest, active)
    }

    companion object {
        /** What a fresh install starts with. */
        fun initial(id: ProjectId = ProjectId.new()) = ProjectList(listOf(Project(id, DEFAULT_NAME)), id)

        const val DEFAULT_NAME = "Default"
    }
}
