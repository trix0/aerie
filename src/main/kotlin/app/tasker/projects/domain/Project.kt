package app.tasker.projects.domain

import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId

/**
 * One repository the user works on, with its own canvas. A project without [repoPath] is "plain": its
 * workspaces are ordinary terminals without worktrees (e.g. the project migrated from before projects existed).
 */
data class Project(
    val id: ProjectId,
    val name: String,
    val repoPath: String? = null,
    /** The branch new workspaces start from; detected from the repo when the project is added. */
    val baseBranch: String? = null,
    /**
     * Command new workspaces run, e.g. `claude`. Empty means just a shell. Being replaced by [defaultPresetId]:
     * `MigrateDefaultCommands` moves it into a preset and clears it.
     */
    val defaultCommand: String = "",
    /** The agent preset new workspaces start with; null (or a deleted preset) means Shell. */
    val defaultPresetId: PresetId? = null,
)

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
    fun update(id: ProjectId, name: String? = null, baseBranch: String? = null, defaultCommand: String? = null): ProjectList =
        copy(
            projects = projects.map { p ->
                if (p.id != id) p else p.copy(
                    name = name?.trim()?.takeIf { it.isNotEmpty() } ?: p.name,
                    baseBranch = if (baseBranch == null) p.baseBranch else baseBranch.trim().takeIf { it.isNotEmpty() },
                    defaultCommand = defaultCommand?.trim() ?: p.defaultCommand,
                )
            },
        )

    /** Makes [preset] the project's default preset and drops its old default command (which the preset replaces). */
    fun adoptPreset(id: ProjectId, preset: PresetId): ProjectList =
        copy(projects = projects.map { p -> if (p.id != id) p else p.copy(defaultPresetId = preset, defaultCommand = "") })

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
        /** What a fresh install (or a migrated old install) starts with. */
        fun initial(id: ProjectId = ProjectId.new()) = ProjectList(listOf(Project(id, DEFAULT_NAME)), id)

        const val DEFAULT_NAME = "Default"
    }
}
