package app.tasker.sessions.domain

/** Everything needed to start a terminal session. */
data class LaunchSpec(
    /** Command typed into the shell after it starts (e.g. `claude`). Blank = plain shell. */
    val command: String,
    val workingDirectory: String,
    val size: TerminalSize = TerminalSize.PREVIEW,
    val environment: Map<String, String> = emptyMap(),
    /** Output from before a restart, shown (dimmed) above the new session's output. */
    val restored: String = "",
    /** False for agents that show their earlier conversation again themselves: no [restored] output for them. */
    val keepOutput: Boolean = true,
)

data class TerminalSize(val columns: Int, val rows: Int) {
    init {
        require(columns >= 20 && rows >= 5) { "Terminal too small: ${columns}x$rows" }
    }

    companion object {
        /** Size used while a workspace is shown on the canvas. */
        val PREVIEW = TerminalSize(110, 32)
    }
}
