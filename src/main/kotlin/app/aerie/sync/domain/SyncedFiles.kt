package app.aerie.sync.domain

/** A part of Aerie's state the user can choose to sync or not (ticked in Settings › Sync). */
enum class SyncPart(val label: String, val detail: String) {
    Projects("Projects and canvases", "Projects, boards, workspaces, notes and their checklists, terminal buttons with their pictures and scripts"),
    Tasks("Tasks", "The tasks of your task boards with their closing notes and briefs. Off: each computer keeps its own (and may issue the same numbers)"),
    Scrollback("Terminal scrollback", "What each terminal printed, shown again after a restore"),
    Settings("Settings", "Theme, terminal colours and font, interface size"),
    Presets("Agent presets", "Claude Code, Codex, Shell and your own presets"),
    Backgrounds("Background pictures", "Pictures used as canvas backgrounds"),
    Conversations(
        "Claude conversations",
        "Claude Code's conversations in your Aerie workspaces, so they continue on the other computer. They can be large; only changed ones are pushed",
    ),
}

/**
 * Which of Aerie's saved files go into a sync snapshot, by path relative to the app-data folder ('/'-separated), and to
 * which [SyncPart] each belongs. Never synced: what belongs to this computer or is written again on every start (the MCP
 * token and port, window positions, MCP config files, launch scripts, locks, logs), and leftovers of interrupted saves.
 */
object SyncedFiles {
    private val rules = listOf(
        Regex("projects/index\\.json") to SyncPart.Projects,
        Regex("projects/[^/]+/canvas\\.json") to SyncPart.Projects,
        // Task boards' tasks and briefs (see tasks/), and those of deleted task boards, kept aside.
        Regex("projects/[^/]+/tasks/.+\\.(json|md)") to SyncPart.Tasks,
        // Terminal buttons' pictures and scripts (kept copies of the files the user chose).
        Regex("actions/[^/]+") to SyncPart.Projects,
        Regex("transcripts/[^/]+\\.txt") to SyncPart.Scrollback,
        Regex("settings\\.json") to SyncPart.Settings,
        Regex("presets\\.json") to SyncPart.Presets,
        Regex("backgrounds/[^/]+") to SyncPart.Backgrounds,
        // Restored conversations wait here until Aerie puts them where Claude Code keeps them (see PlaceConversations).
        Regex("conversations/[^/]+\\.jsonl") to SyncPart.Conversations,
        // Summaries of those conversations (see summaries/), synced with them: without them they point at nothing.
        Regex("summaries/[^/]+\\.json") to SyncPart.Conversations,
    )

    /** The part [path] belongs to, or null when it is never synced. */
    fun partOf(path: String): SyncPart? {
        if (path.endsWith(".tmp") || path.endsWith(".broken")) return null
        return rules.firstOrNull { it.first.matches(path) }?.second
    }

    fun isSynced(path: String): Boolean = partOf(path) != null

    /** The saved files whose text holds paths (repositories, worktrees, working folders) to move to another home folder. */
    fun holdsPaths(path: String): Boolean = path.endsWith(".json") && partOf(path) != SyncPart.Tasks // tasks hold only the user's words
}
