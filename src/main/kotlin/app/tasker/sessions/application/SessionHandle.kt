package app.tasker.sessions.application

import app.tasker.sessions.domain.LaunchSpec
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.sessions.domain.SessionActivity
import app.tasker.sessions.domain.SessionLifecycle
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Read model of one session for other features and the UI. */
class SessionHandle internal constructor(val id: TerminalId, val spec: LaunchSpec) {
    internal val screenState = MutableStateFlow(ScreenSnapshot.empty(spec.size))
    internal val lifecycleState = MutableStateFlow<SessionLifecycle>(SessionLifecycle.Starting)

    /** Latest screen, refreshed at most 4x/s on the canvas and ~30x/s when focused. */
    val screen: StateFlow<ScreenSnapshot> = screenState.asStateFlow()
    val lifecycle: StateFlow<SessionLifecycle> = lifecycleState.asStateFlow()

    @Volatile internal var terminal: RunningTerminal? = null
    internal val startedAt = AtomicLong()
    internal val lastOutputAt = AtomicLong()
    internal val lastInputAt = AtomicLong()
    internal val lastBellAt = AtomicLong()
    internal val dirty = AtomicBoolean(false)
    @Volatile internal var lastSnapshotAt = 0L

    val activity: SessionActivity
        get() = SessionActivity(startedAt.get(), lastOutputAt.get(), lastInputAt.get(), lastBellAt.get())
}
