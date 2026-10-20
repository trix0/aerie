package app.tasker.projects.application

import app.tasker.projects.domain.WorktreeCopies
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId

/**
 * Use case: project settings (name, base branch and default agent preset for new workspaces, whether agents get
 * Tasker's own MCP server, the master terminal's preset, the untracked files copied into new worktrees). Null leaves
 * a value as is.
 */
class UpdateProjectSettings(private val store: ProjectStore) {
    sealed interface Result {
        data object Updated : Result
        data object NotFound : Result
        /** A file to copy into worktrees was refused (outside the repository, …); nothing was changed. */
        data class Refused(val reason: String) : Result
    }

    operator fun invoke(
        id: ProjectId,
        name: String? = null,
        baseBranch: String? = null,
        defaultPreset: PresetId? = null,
        shareTasker: Boolean? = null,
        masterPreset: PresetId? = null,
        copyIntoWorktrees: List<String>? = null,
    ): Result {
        if (store.projects.value.find(id) == null) return Result.NotFound
        val copies = copyIntoWorktrees?.let { entries ->
            when (val cleaned = WorktreeCopies.clean(entries)) {
                is WorktreeCopies.Result.Cleaned -> cleaned.entries
                is WorktreeCopies.Result.Refused -> return Result.Refused(cleaned.reason)
            }
        }
        store.change(null) { it.update(id, name, baseBranch, defaultPreset, shareTasker, masterPreset, copies) }
        return Result.Updated
    }
}
