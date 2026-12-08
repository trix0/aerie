package app.aerie.automation.application

import app.aerie.master.domain.MasterTerminal
import app.aerie.projects.application.ProjectStore
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.application.ConversationTranscripts
import app.aerie.summaries.application.WorkspaceSummaries
import app.aerie.summaries.domain.EntryFilter
import app.aerie.summaries.domain.Outlines
import app.aerie.summaries.domain.TranscriptEntry
import app.aerie.summaries.domain.TranscriptQuery

/**
 * Summaries for outside callers (the master terminal): a workspace's Claude summary and outline, its conversation
 * around an entry, a search over the conversations, and asking for a summary to be made or updated. Entry ids are the
 * same everywhere, so a search hit or a summary point can be read around with [readConversation].
 */
class SummaryAutomation(
    private val projects: ProjectStore,
    private val conversations: ConversationTranscripts,
    private val summaries: WorkspaceSummaries,
    private val clock: Clock,
    private val terminalNamed: (String, String?) -> Pair<TerminalId, String>,
    private val projectOf: (String?) -> app.aerie.projects.domain.Project,
) {
    fun summary(workspaceRef: String, projectRef: String?, sections: Int): Map<String, Any?> {
        val (id, title) = terminalNamed(workspaceRef, projectRef)
        val transcript = conversations.refresh(id)
        val state = summaries.stateOf(id)
        val outline = transcript?.let(Outlines::of).orEmpty().takeLast(sections.coerceIn(1, 200))
        return mapOf(
            "workspace" to title,
            "terminal" to id.value,
            "conversation" to (transcript != null),
            "entries" to (transcript?.entries?.size ?: 0),
            "summary" to state.summary?.let { s ->
                mapOf(
                    // What the user asked the summary to be about; null: the whole session.
                    "about" to s.focus,
                    "points" to s.points.map { mapOf("text" to it.text, "entries" to it.entries) },
                    "updatedSecondsAgo" to s.madeAtMillis?.let { (clock.nowMillis() - it) / 1000 },
                    "upToDate" to (transcript != null && s.newEntries(transcript).isEmpty()),
                    "keep" to s.keep,
                )
            },
            "summarizing" to state.running,
            "error" to state.error,
            "outline" to outline.map { section ->
                mapOf(
                    "prompt" to section.prompt?.let { mapOf("text" to it.text, "entry" to it.anchor) },
                    "points" to section.points.map { mapOf("kind" to it.kind.name, "text" to it.text, "entry" to it.anchor) },
                )
            },
            "note" to if (transcript == null) "No conversation for this terminal on this computer (summaries read Claude Code's conversations)." else null,
        )
    }

    fun summarize(workspaceRef: String, projectRef: String?, keep: Boolean?, about: String? = null): Map<String, Any?> {
        val (id, _) = terminalNamed(workspaceRef, projectRef)
        if (conversations.refresh(id) == null) throw AutomationException("This terminal has no conversation on this computer to summarize.")
        keep?.let { summaries.setKeep(id, it) }
        if (about != null) summaries.summarizeAbout(id, about) else summaries.update(id)
        return summary(workspaceRef, projectRef, 5) + ("note" to "Summarizing in the background with the user's Claude Code; call get_workspace_summary in a while.")
    }

    fun read(workspaceRef: String, projectRef: String?, around: String?, before: Int, after: Int): Map<String, Any?> {
        val (id, title) = terminalNamed(workspaceRef, projectRef)
        val transcript = conversations.refresh(id) ?: throw AutomationException("This terminal has no conversation on this computer.")
        val entries = transcript.entries
        val at = around?.let { a -> entries.indexOfFirst { it.id == a }.takeIf { it >= 0 } ?: throw AutomationException("No entry '$a' in this conversation.") }
        val from = ((at ?: entries.size) - before.coerceIn(0, 200)).coerceAtLeast(0)
        val to = ((at ?: (entries.size - 1)) + after.coerceIn(0, 200)).coerceAtMost(entries.size - 1)
        return mapOf(
            "workspace" to title,
            "entries" to if (entries.isEmpty()) emptyList() else entries.subList(from, to + 1).map(::entryView),
            "total" to entries.size,
        )
    }

    fun search(query: String, filterNames: List<String>, workspaceRef: String?, projectRef: String?, allProjects: Boolean, limit: Int): Map<String, Any?> {
        val filters = filterNames.map { name ->
            EntryFilter.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: throw AutomationException("Unknown filter '$name'. Use: ${EntryFilter.entries.joinToString { it.name.lowercase() }}")
        }.toSet()
        val q = TranscriptQuery.parse(query, filters)
        if (q.isEmpty) throw AutomationException("Give a query or a filter.")
        val targets: List<Pair<TerminalId, String>> = when {
            workspaceRef != null -> listOf(terminalNamed(workspaceRef, projectRef))
            else -> {
                val wanted = if (allProjects) projects.all() else listOf(projectOf(projectRef)).mapNotNull { p -> projects.all().firstOrNull { it.first.id == p.id } }
                wanted.flatMap { (project, store) ->
                    store.canvas.value.allWorkspaces.map { it.id to it.title } + (MasterTerminal.idOf(project.id) to "Master (${project.name})")
                }
            }
        }
        val found = app.aerie.summaries.application.SearchConversations(conversations)(
            targets.map { (id, title) -> app.aerie.summaries.application.SearchConversations.Target(id, title, "") }, q, limit.coerceIn(1, 500),
        )
        val hits = found.hits.map { hit -> mapOf("workspace" to hit.target.title, "terminal" to hit.target.terminal.value) + entryView(hit.entry, 300) }
        return mapOf("matches" to hits, "total" to found.total, "note" to "read_conversation with workspace and around=<entry> shows what happened around a match.")
    }

    private fun entryView(e: TranscriptEntry): Map<String, Any?> = entryView(e, 2000)

    private fun entryView(e: TranscriptEntry, max: Int): Map<String, Any?> = mapOf(
        "entry" to e.id,
        "kind" to e.kind.name,
        "text" to cut(e.text, max),
        "tool" to e.tool,
        "target" to e.target?.let { cut(it, 300) },
        "failed" to e.outcome?.failed,
        "output" to e.outcome?.text?.let { cut(it, max / 2) },
        "time" to e.timestamp,
    ).filterValues { it != null }

    private fun cut(s: String, max: Int) = if (s.length > max) s.take(max) + "…" else s
}
