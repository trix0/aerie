package app.tasker.monitoring.domain

/** What a terminal is doing, as shown on its workspace. */
enum class SessionStatus(val label: String) {
    Starting("Starting"),
    Working("Working"),
    NeedsInput("Needs input"),
    Idle("Idle"),
    Exited("Exited"),
    Error("Error");

    val isAlive: Boolean get() = this == Starting || this == Working || this == NeedsInput || this == Idle
}

/** The status shown for one terminal, plus when it began (for "Working · 4m"). */
data class StatusInfo(val status: SessionStatus, val since: Long, val exitCode: Int? = null)
