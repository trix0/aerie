package app.aerie.sessions.application

import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.SessionEvent
import app.aerie.sessions.domain.SessionLifecycle
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns every live session. The single place that talks to the [TerminalRuntime] port.
 * Also throttles screen snapshots: previews refresh at most 4x/s, the focused and docked terminals ~30x/s.
 */
class SessionRegistry(
    private val runtime: TerminalRuntime,
    private val events: EventBus,
    private val clock: Clock,
    scope: CoroutineScope,
) {
    private val sessions = ConcurrentHashMap<TerminalId, SessionHandle>()
    private val handlesState = MutableStateFlow<Map<TerminalId, SessionHandle>>(emptyMap())

    /** Every live handle; a new map is emitted whenever a session starts, restarts or stops. */
    val handles: StateFlow<Map<TerminalId, SessionHandle>> = handlesState.asStateFlow()

    @Volatile var focused: TerminalId? = null
        internal set

    /** Terminals docked on screen outside the canvas (the master terminal); they refresh like the focused one. */
    @Volatile var docked: Set<TerminalId> = emptySet()
        internal set

    init {
        scope.launch {
            while (isActive) {
                refreshSnapshots()
                delay(FRAME_MILLIS)
            }
        }
    }

    operator fun get(id: TerminalId): SessionHandle? = sessions[id]

    /** The id of the process terminal [id] runs (its shell), while it runs. */
    fun processOf(id: TerminalId): Long? = sessions[id]?.terminal?.processId()
    fun all(): Collection<SessionHandle> = sessions.values

    /** Every screen is drawn again at the next refresh, e.g. after the colour scheme changed. */
    fun redrawAll() = sessions.values.forEach { it.dirty.set(true) }

    /** Starts a session; a restart keeps the old session's output above the new one's (unless [spec] brings its own). */
    internal fun launch(id: TerminalId, launch: LaunchSpec): SessionHandle {
        val previous = sessions[id]?.terminal?.transcript(RESTORED_LINES).orEmpty()
        val spec = if (launch.keepOutput && launch.restored.isBlank() && previous.isNotBlank()) launch.copy(restored = previous) else launch
        terminate(id)
        val handle = SessionHandle(id, spec)
        sessions[id] = handle
        handlesState.value = sessions.toMap()
        handle.startedAt.set(clock.nowMillis())
        try {
            handle.terminal = runtime.start(id, spec, listenerFor(handle))
            handle.lifecycleState.value = SessionLifecycle.Running
            events.publish(SessionEvent.SessionStarted(id))
        } catch (e: Exception) {
            val reason = e.message ?: e::class.simpleName ?: "unknown error"
            handle.lifecycleState.value = SessionLifecycle.FailedToStart(reason)
            events.publish(SessionEvent.SessionFailedToStart(id, reason))
        }
        return handle
    }

    internal fun terminate(id: TerminalId) {
        sessions.remove(id)?.terminal?.stop()
        handlesState.value = sessions.toMap()
        if (focused == id) focused = null
    }

    internal fun stopAll() = sessions.keys.toList().forEach(::terminate)

    private fun listenerFor(handle: SessionHandle) = object : TerminalListener {
        override fun onOutput(atMillis: Long) {
            handle.lastOutputAt.set(atMillis)
            handle.dirty.set(true)
        }

        override fun onBell(atMillis: Long) {
            handle.lastBellAt.set(atMillis)
        }

        override fun onExit(exitCode: Int) {
            handle.lifecycleState.value = SessionLifecycle.Exited(exitCode)
            handle.dirty.set(true)
            events.publish(SessionEvent.SessionExited(handle.id, exitCode))
        }
    }

    private fun refreshSnapshots() {
        val now = clock.nowMillis()
        for (handle in sessions.values) {
            val interval = if (handle.id == focused || handle.id in docked) FRAME_MILLIS else PREVIEW_MILLIS
            if (now - handle.lastSnapshotAt < interval || !handle.dirty.getAndSet(false)) continue
            val terminal = handle.terminal ?: continue
            val live = terminal.snapshot()
            handle.screenState.value = live
            // While scrolled up, stay on the same lines as new output pushes the screen into the history.
            val grown = if (handle.lastHistory < 0) 0 else live.history - handle.lastHistory
            handle.lastHistory = live.history
            val back = handle.scrollback.get().let { if (it > 0 && grown > 0) handle.scrollback.addAndGet(grown) else it }
            val view = if (back == 0) live else terminal.history(back)
            if (view.scrolledBack != back) handle.scrollback.set(view.scrolledBack) // the terminal clamps to its history
            handle.viewState.value = view
            handle.lastSnapshotAt = now
        }
    }

    private companion object {
        const val FRAME_MILLIS = 33L
        const val PREVIEW_MILLIS = 250L
        const val RESTORED_LINES = 3_000
    }
}
