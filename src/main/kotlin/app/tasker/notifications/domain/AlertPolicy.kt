package app.tasker.notifications.domain

import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusChanged

/**
 * Pure rules for when to interrupt the user:
 * - entering Needs input always alerts,
 * - Error alerts,
 * - Working -> Idle alerts as "finished" only after a real stretch of work (agents finishing a turn),
 * - nothing alerts for the terminal the user is looking at right now.
 */
class AlertPolicy(private val minWorkForFinishedMillis: Long = 10_000) {

    fun decide(event: StatusChanged, terminalTitle: String, userIsWatching: Boolean, now: Long): Alert? {
        if (userIsWatching) return null
        return when {
            event.to == SessionStatus.NeedsInput ->
                Alert(event.terminalId, AlertKind.NeedsInput, terminalTitle, "Waiting for your input", now)
            event.to == SessionStatus.Error ->
                Alert(event.terminalId, AlertKind.Failed, terminalTitle, "Stopped with an error", now)
            event.from == SessionStatus.Working && event.to == SessionStatus.Idle &&
                event.previousDurationMillis >= minWorkForFinishedMillis ->
                Alert(event.terminalId, AlertKind.Finished, terminalTitle, "Finished working", now)
            else -> null
        }
    }
}
