package app.aerie.notifications.application

import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusChanged
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.notifications.domain.Alert
import app.aerie.notifications.domain.AlertPolicy
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Use case (reactive): turn status changes into OS notifications, an in-app inbox and a badge count. */
class NotifyUser(
    private val events: EventBus,
    private val notifier: Notifier,
    private val clock: Clock,
    private val titleOf: (TerminalId) -> String?,
    /** True when this terminal is focused and the Aerie window is active. */
    private val isWatching: (TerminalId) -> Boolean,
    private val policy: AlertPolicy = AlertPolicy(),
) {
    private val inboxState = MutableStateFlow<List<Alert>>(emptyList())
    val inbox: StateFlow<List<Alert>> = inboxState.asStateFlow()

    @Volatile var doNotDisturb = false

    fun attach(scope: CoroutineScope, statuses: StateFlow<Map<TerminalId, StatusInfo>>) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            events.stream.collect { event ->
                if (event !is StatusChanged) return@collect
                val title = titleOf(event.terminalId) ?: return@collect
                val alert = policy.decide(event, title, isWatching(event.terminalId), clock.nowMillis()) ?: return@collect
                inboxState.value = (listOf(alert) + inboxState.value).take(50)
                if (!doNotDisturb) notifier.show(alert)
            }
        }
        scope.launch {
            statuses.map { map -> map.values.count { it.status == SessionStatus.NeedsInput } }
                .distinctUntilChanged()
                .collect(notifier::setBadge)
        }
    }

    fun clearInbox() {
        inboxState.value = emptyList()
    }
}
