package app.aerie.tasks.domain

/**
 * The workspace name proposed for a task: its Jira key (from its links or title) when it has one, else its topic.
 * Never the task's own id: the name becomes a branch that is pushed. Only a proposal; the user confirms it.
 */
object TaskNaming {
    private val JIRA_KEY = Regex("\\b([A-Z][A-Z0-9]{1,9}-\\d+)\\b")

    /** The first Jira-style key (`ABC-123`) in the links, else in the title, that is not the task's own id. */
    fun jiraKey(task: Task, prefix: String): String? =
        (task.links.asSequence() + sequenceOf(task.title))
            .flatMap { JIRA_KEY.findAll(it).map { m -> m.groupValues[1] } }
            .firstOrNull { !it.startsWith("$prefix-") }

    /** What a workspace name is made from: the Jira key, else the title without the task's id in front of it. */
    fun nameSource(task: Task, prefix: String): String =
        jiraKey(task, prefix) ?: task.title.replace(Regex("^\\s*${Regex.escape(prefix)}-\\d+\\s*[·:\\-–—]?\\s*", RegexOption.IGNORE_CASE), "")
}
