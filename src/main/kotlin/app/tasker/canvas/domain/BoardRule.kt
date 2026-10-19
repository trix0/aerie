package app.tasker.canvas.domain

/** Which workspaces a board with a [BoardRule] collects by itself (shown to the user as "Auto-sort"). */
enum class Collect(val label: String, val short: String) {
    /** Waiting for an answer from the user. */
    NeedsInput("Workspaces that need input", "needs input"),

    /** Gone quiet after a stretch of work: the agent is done and waits for review. */
    Finished("Workspaces that finished", "finished"),

    /** Their program exited or failed. */
    Stopped("Workspaces that stopped", "stopped"),
}

/**
 * An automatic board: it pulls in each workspace that reaches [collect] (like a "Questions" or "Review" column). With
 * [sendBack], a collected workspace returns to the board it came from once it no longer is in that state, e.g. after
 * the user answered its question.
 */
data class BoardRule(val collect: Collect, val sendBack: Boolean = true)
