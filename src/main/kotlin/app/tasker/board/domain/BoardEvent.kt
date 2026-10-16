package app.tasker.board.domain

import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.DomainEvent
import app.tasker.shared.kernel.TerminalId

sealed interface BoardEvent : DomainEvent {
    data class AreaCreated(val areaId: AreaId) : BoardEvent
    data class AreaRenamed(val areaId: AreaId) : BoardEvent
    data class AreaRemoved(val areaId: AreaId, val removedTerminals: List<TerminalId>) : BoardEvent
    data class TerminalAdded(val areaId: AreaId, val card: TerminalCard) : BoardEvent
    data class TerminalMoved(val terminalId: TerminalId, val fromArea: AreaId, val toArea: AreaId) : BoardEvent
    data class TerminalRenamed(val terminalId: TerminalId) : BoardEvent
    data class TerminalRemoved(val terminalId: TerminalId) : BoardEvent
}
