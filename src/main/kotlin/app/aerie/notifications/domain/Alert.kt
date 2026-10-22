package app.aerie.notifications.domain

import app.aerie.shared.kernel.TerminalId

enum class AlertKind { NeedsInput, Finished, Failed }

data class Alert(
    val terminalId: TerminalId,
    val kind: AlertKind,
    val title: String,
    val message: String,
    val at: Long,
)
