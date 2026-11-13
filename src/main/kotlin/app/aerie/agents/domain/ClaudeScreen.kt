package app.aerie.agents.domain

/**
 * Whether a terminal shows Claude Code right now, from its screen: its input box near the bottom, a `❯` line right
 * under a `───` rule. Claude is often started by typing `claude` in a Shell workspace, whose command says nothing.
 */
object ClaudeScreen {
    fun isShowing(lines: List<String>): Boolean {
        val tail = lines.map { it.trim() }.filter { it.isNotEmpty() }.takeLast(BOTTOM_LINES)
        return tail.zipWithNext().any { (above, line) -> above.startsWith(RULE) && line.startsWith(PROMPT) }
    }

    private const val RULE = "───"
    private const val PROMPT = "❯"
    private const val BOTTOM_LINES = 12
}
