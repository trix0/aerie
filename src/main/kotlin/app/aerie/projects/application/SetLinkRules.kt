package app.aerie.projects.application

import app.aerie.projects.domain.LinkRule
import app.aerie.shared.kernel.ProjectId

/** Use case: the text in a project's terminals that becomes links (e.g. `INT-{number}` to Jira). Empty rows are dropped. */
class SetLinkRules(private val store: ProjectStore) {
    sealed interface Result {
        data object Updated : Result
        data object NotFound : Result
        /** A rule cannot be used; nothing was changed. */
        data class Refused(val reason: String) : Result
    }

    operator fun invoke(id: ProjectId, rules: List<LinkRule>): Result {
        if (store.projects.value.find(id) == null) return Result.NotFound
        val cleaned = rules.map { LinkRule(it.detect.trim(), it.url.trim()) }.filterNot { it.detect.isEmpty() && it.url.isEmpty() }
        cleaned.firstNotNullOfOrNull { it.problem }?.let { return Result.Refused(it) }
        store.change(null) { it.setLinkRules(id, cleaned) }
        return Result.Updated
    }
}
