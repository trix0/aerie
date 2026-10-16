package app.tasker.notifications.domain

import app.tasker.shared.kernel.TerminalId

enum class AlertKind { NeedsInput, Finished, Failed }

data class Alert(
    val terminalId: TerminalId,
    val kind: AlertKind,
    val title: String,
    val message: String,
    val at: Long,
)
