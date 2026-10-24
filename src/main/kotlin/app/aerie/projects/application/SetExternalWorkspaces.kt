package app.aerie.projects.application

import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.shared.kernel.ProjectId

/** Use case: set (or with null, clear) where a project's workspaces made outside Aerie live, so they can be imported. */
class SetExternalWorkspaces(private val store: ProjectStore) {
    sealed interface Result {
        data object Updated : Result
        data object NotFound : Result
        /** Nothing was changed. */
        data class Refused(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId, settings: ExternalWorkspaces?): Result {
        if (store.projects.value.find(id) == null) return Result.NotFound
        val cleaned = settings?.let {
            when (val result = ExternalWorkspaces.clean(it)) {
                is ExternalWorkspaces.Result.Cleaned -> result.settings
                is ExternalWorkspaces.Result.Refused -> return Result.Refused(result.reason)
            }
        }
        store.change(null) { it.setExternalWorkspaces(id, cleaned) }
        return Result.Updated
    }
}
