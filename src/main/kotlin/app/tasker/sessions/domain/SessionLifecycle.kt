package app.tasker.sessions.domain

/** Where a session's process is in its life. */
sealed interface SessionLifecycle {
    data object Starting : SessionLifecycle
    data object Running : SessionLifecycle
    data class Exited(val exitCode: Int) : SessionLifecycle
    data class FailedToStart(val reason: String) : SessionLifecycle
}

/** Timestamps the status detector reasons about. 0 = never. */
data class SessionActivity(
    val startedAt: Long = 0,
    val lastOutputAt: Long = 0,
    val lastInputAt: Long = 0,
    val lastBellAt: Long = 0,
)
