package app.tasker.monitoring.domain

/** Facts about one session at one moment, gathered by the application layer. */
data class Observation(
    val now: Long,
    val startedAt: Long,
    val lastOutputAt: Long,
    val lastInputAt: Long,
    val lastBellAt: Long,
    /** Last non-blank lines of the visible screen. */
    val screenTail: List<String>,
    val exitCode: Int? = null,
    val failedToStart: Boolean = false,
)
