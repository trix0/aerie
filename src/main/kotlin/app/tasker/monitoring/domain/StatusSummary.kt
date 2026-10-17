package app.tasker.monitoring.domain

/**
 * What a group of terminals (a board, a project) is doing, in one short line such as "2 need input".
 * The most urgent kind wins: needs input, then errors, then working. Null statuses (no session yet) count as idle.
 */
data class StatusSummary(val total: Int, val needsInput: Int, val errors: Int, val working: Int) {
    /** The status the [text] is about, for its colour and icon. */
    val headline: SessionStatus?
        get() = when {
            needsInput > 0 -> SessionStatus.NeedsInput
            errors > 0 -> SessionStatus.Error
            working > 0 -> SessionStatus.Working
            else -> null
        }

    val text: String
        get() = when {
            needsInput > 0 -> if (needsInput == 1) "1 needs input" else "$needsInput need input"
            errors > 0 -> if (errors == 1) "1 error" else "$errors errors"
            working > 0 -> "$working working"
            total == 0 -> "Empty"
            else -> "Idle"
        }

    companion object {
        fun of(statuses: List<SessionStatus?>) = StatusSummary(
            total = statuses.size,
            needsInput = statuses.count { it == SessionStatus.NeedsInput },
            errors = statuses.count { it == SessionStatus.Error },
            working = statuses.count { it == SessionStatus.Working || it == SessionStatus.Starting },
        )
    }
}
