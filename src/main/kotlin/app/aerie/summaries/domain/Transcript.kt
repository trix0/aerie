package app.aerie.summaries.domain

/** What an entry of a conversation is, as the transcript and the outline show it. */
enum class EntryKind {
    /** Something the user typed (a prompt, or a slash command). */
    Prompt,
    /** Text the agent wrote. */
    Answer,
    /** The agent asked the user to choose (Claude Code's AskUserQuestion). */
    Question,
    /** A tool the agent used: editing a file, running a command, reading… */
    ToolCall,
    /** The user stopped the agent. */
    Interrupted,
}

/** How a tool call ended: its output (cut short) and whether it failed. */
data class ToolOutcome(val text: String, val failed: Boolean)

/**
 * One entry of a conversation. [id] is stable (the conversation file's entry id, plus the block's place in it), so
 * summaries and search can point at it. A tool call has its [tool] name, its [target] (file, command, pattern…) and,
 * once it ended, its [outcome].
 */
data class TranscriptEntry(
    val id: String,
    val kind: EntryKind,
    val text: String,
    val tool: String? = null,
    val target: String? = null,
    val timestamp: String? = null,
    /** Written by a sub-agent the agent started, not the agent itself. */
    val subAgent: Boolean = false,
    val outcome: ToolOutcome? = null,
    /** The tool call's id in the conversation, to match its result with it. */
    val toolUseId: String? = null,
) {
    /** A tool that changes files. */
    val edits: Boolean get() = kind == EntryKind.ToolCall && tool in EDIT_TOOLS

    /** A shell command. */
    val runs: Boolean get() = kind == EntryKind.ToolCall && tool in COMMAND_TOOLS

    companion object {
        val EDIT_TOOLS = setOf("Edit", "Write", "MultiEdit", "NotebookEdit")
        val COMMAND_TOOLS = setOf("Bash", "PowerShell")
    }
}

/** What reading a conversation gives, line by line: entries, and outcomes of tool calls made earlier. */
sealed interface TranscriptItem {
    data class Entry(val entry: TranscriptEntry) : TranscriptItem
    data class Result(val toolUseId: String, val outcome: ToolOutcome) : TranscriptItem
}

/** A conversation as entries, in order. Grows with [plus] as the agent works; outcomes join their tool calls. */
class Transcript private constructor(val entries: List<TranscriptEntry>, private val byToolUse: Map<String, Int>) {
    constructor() : this(emptyList(), emptyMap())

    operator fun plus(items: List<TranscriptItem>): Transcript {
        if (items.isEmpty()) return this
        val list = entries.toMutableList()
        val calls = byToolUse.toMutableMap()
        for (item in items) {
            when (item) {
                is TranscriptItem.Entry -> {
                    item.entry.toolUseId?.let { calls[it] = list.size }
                    list += item.entry
                }
                is TranscriptItem.Result -> calls[item.toolUseId]?.let { i -> list[i] = list[i].copy(outcome = item.outcome) }
            }
        }
        return Transcript(list, calls)
    }

    fun indexOf(id: String): Int = entries.indexOfFirst { it.id == id }

    val isEmpty: Boolean get() = entries.isEmpty()
}
