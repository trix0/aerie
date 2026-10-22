package app.aerie.sessions.domain

import app.aerie.shared.kernel.DomainEvent
import app.aerie.shared.kernel.TerminalId

sealed interface SessionEvent : DomainEvent {
    val terminalId: TerminalId

    data class SessionStarted(override val terminalId: TerminalId) : SessionEvent
    data class SessionExited(override val terminalId: TerminalId, val exitCode: Int) : SessionEvent
    data class SessionFailedToStart(override val terminalId: TerminalId, val reason: String) : SessionEvent
}
