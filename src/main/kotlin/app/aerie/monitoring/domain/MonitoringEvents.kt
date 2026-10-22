package app.aerie.monitoring.domain

import app.aerie.shared.kernel.DomainEvent
import app.aerie.shared.kernel.TerminalId

data class StatusChanged(
    val terminalId: TerminalId,
    val from: SessionStatus?,
    val to: SessionStatus,
    /** How long the terminal stayed in [from], in ms. */
    val previousDurationMillis: Long,
    val matchedRule: String?,
) : DomainEvent
