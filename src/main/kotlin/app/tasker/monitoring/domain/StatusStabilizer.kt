package app.tasker.monitoring.domain

/**
 * Debounces status changes so a workspace does not flicker: a new status must hold for [holdMillis]
 * before it is shown. Terminal states and leaving Needs input apply immediately.
 */
class StatusStabilizer(private val holdMillis: Long = 1_000) {
    private var shown: StatusInfo? = null
    private var candidate: SessionStatus? = null
    private var candidateSince = 0L

    /** Returns the status to show now; [changed] tells whether it differs from last time. */
    fun offer(status: SessionStatus, now: Long, exitCode: Int? = null): Result {
        val current = shown
        if (current == null) return commit(status, now, exitCode, previous = null)
        if (status == current.status) {
            candidate = null
            return Result(current, changed = false, previous = current.status)
        }
        val immediate = !status.isAlive || current.status == SessionStatus.NeedsInput ||
            current.status == SessionStatus.Starting
        if (immediate) return commit(status, now, exitCode, current.status)

        if (candidate != status) {
            candidate = status
            candidateSince = now
        }
        return if (now - candidateSince >= holdMillis) commit(status, now, exitCode, current.status)
        else Result(current, changed = false, previous = current.status)
    }

    private fun commit(status: SessionStatus, now: Long, exitCode: Int?, previous: SessionStatus?): Result {
        val info = StatusInfo(status, now, exitCode)
        shown = info
        candidate = null
        return Result(info, changed = true, previous = previous)
    }

    data class Result(val info: StatusInfo, val changed: Boolean, val previous: SessionStatus?)
}
