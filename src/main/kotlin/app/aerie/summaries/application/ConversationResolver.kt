package app.aerie.summaries.application

import app.aerie.shared.kernel.TerminalId

/** Port: the Claude Code processes running now, and the conversation each one writes. */
interface RunningClaude {
    /** The conversation of a Claude Code process started under process [rootPid] (the terminal's shell), or null. */
    fun conversationUnder(rootPid: Long): String?
}

/** Port: which conversation each terminal was last seen writing, kept across restarts. */
interface ConversationLinks {
    fun of(terminal: TerminalId): String?
    fun remember(terminal: TerminalId, conversation: String)
}

/**
 * Which conversation a terminal holds. While Claude Code runs in it, the one that process writes: also when the user
 * typed `claude` into a plain shell (Claude picked the id) or started over with `/clear`. That link is remembered, so
 * the summary stays after Claude exits. Otherwise the conversation Aerie gave the workspace ([fixed]: the id its Claude
 * preset starts with).
 */
class ConversationResolver(
    private val processOf: (TerminalId) -> Long?,
    private val running: RunningClaude,
    private val links: ConversationLinks,
    private val fixed: (TerminalId) -> String?,
) : (TerminalId) -> String? {
    override fun invoke(terminal: TerminalId): String? {
        val live = processOf(terminal)?.let { runCatching { running.conversationUnder(it) }.getOrNull() }
        if (live != null) {
            if (links.of(terminal) != live) links.remember(terminal, live)
            return live
        }
        return links.of(terminal) ?: fixed(terminal)
    }
}
