package app.tasker.monitoring.domain

import app.tasker.shared.kernel.DomainEvent
import app.tasker.shared.kernel.TerminalId

data class StatusChanged(
    val terminalId: TerminalId,
    val from: SessionStatus?,
    val to: SessionStatus,
    /** How long the terminal stayed in [from], in ms. */
    val previousDurationMillis: Long,
    val matchedRule: String?,
) : DomainEvent
