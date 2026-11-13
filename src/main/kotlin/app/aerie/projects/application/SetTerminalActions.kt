package app.aerie.projects.application

import app.aerie.projects.domain.TerminalAction
import app.aerie.shared.kernel.ProjectId

/**
 * Use case: the buttons on a project's terminals (e.g. "Open in Android Studio"). Empty rows are dropped. Afterwards the
 * kept pictures and scripts that no project's buttons use any more are deleted ([files]).
 */
class SetTerminalActions(private val store: ProjectStore, private val files: ActionFiles? = null) {
    sealed interface Result {
        data object Updated : Result
        data object NotFound : Result
        /** An action cannot be used; nothing was changed. */
        data class Refused(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId, actions: List<TerminalAction>): Result {
        if (store.projects.value.find(id) == null) return Result.NotFound
        val cleaned = actions.map { it.cleaned() }
            .filterNot { it.name.isEmpty() && it.text.isBlank() && it.icon.isEmpty() && it.script.isEmpty() }
        cleaned.firstNotNullOfOrNull { it.problem }?.let { return Result.Refused(it) }
        cleaned.groupBy { it.name.lowercase() }.values.firstOrNull { it.size > 1 }?.let {
            return Result.Refused("Two buttons are called “${it.first().name}”.")
        }
        store.change(null) { it.setTerminalActions(id, cleaned) }
        files?.keepOnly(store.projects.value.projects.flatMap { p -> p.terminalActions.flatMap { it.files } }.toSet())
        return Result.Updated
    }
}
