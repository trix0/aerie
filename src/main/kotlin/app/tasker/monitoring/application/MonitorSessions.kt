package app.tasker.monitoring.application

import app.tasker.monitoring.domain.DetectorProfile
import app.tasker.monitoring.domain.Observation
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusChanged
import app.tasker.monitoring.domain.StatusDetector
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.monitoring.domain.StatusStabilizer
import app.tasker.sessions.application.SessionHandle
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.domain.SessionLifecycle
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Use case (runs continuously): evaluate every session's status 4x/s, publish StatusChanged
 * when the shown status changes, and expose the current statuses to the UI.
 */
class MonitorSessions(
    private val registry: SessionRegistry,
    private val events: EventBus,
    private val clock: Clock,
    private val tickMillis: Long = 250,
) {
    private val state = MutableStateFlow<Map<TerminalId, StatusInfo>>(emptyMap())
    val statuses: StateFlow<Map<TerminalId, StatusInfo>> = state.asStateFlow()

    private class Tracked(val handle: SessionHandle, val detector: StatusDetector, val stabilizer: StatusStabilizer)

    private val tracked = HashMap<TerminalId, Tracked>()

    fun attach(scope: CoroutineScope) = scope.launch {
        while (isActive) {
            tick()
            delay(tickMillis)
        }
    }

    internal fun tick() {
        val now = clock.nowMillis()
        val handles = registry.handles.value
        tracked.keys.retainAll(handles.keys)
        val next = HashMap<TerminalId, StatusInfo>()

        for ((id, handle) in handles) {
            val t = tracked[id]?.takeIf { it.handle === handle } ?: Tracked(
                handle,
                StatusDetector(DetectorProfile.forCommand(handle.spec.command)),
                StatusStabilizer(),
            ).also { tracked[id] = it }

            val lifecycle = handle.lifecycle.value
            val activity = handle.activity
            val tail = handle.screen.value.tail(15)
            val observation = Observation(
                now = now,
                startedAt = activity.startedAt,
                lastOutputAt = activity.lastOutputAt,
                lastInputAt = activity.lastInputAt,
                lastBellAt = activity.lastBellAt,
                screenTail = tail,
                exitCode = (lifecycle as? SessionLifecycle.Exited)?.exitCode,
                failedToStart = lifecycle is SessionLifecycle.FailedToStart,
            )
            val raw = t.detector.evaluate(observation)
            val previousInfo = state.value[id]
            val result = t.stabilizer.offer(raw, now, observation.exitCode)
            next[id] = result.info
            if (result.changed) {
                events.publish(
                    StatusChanged(
                        terminalId = id,
                        from = result.previous,
                        to = result.info.status,
                        previousDurationMillis = previousInfo?.let { now - it.since } ?: 0,
                        matchedRule = if (result.info.status == SessionStatus.NeedsInput) t.detector.matchingRule(tail)?.name else null,
                    ),
                )
            }
        }
        state.value = next
    }
}
