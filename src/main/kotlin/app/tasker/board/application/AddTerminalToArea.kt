package app.tasker.board.application

import app.tasker.board.domain.TerminalConfig
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: "+ Terminal" in an area. Adds the card; the Sessions feature starts the process
 * when it sees TerminalAdded.
 */
class AddTerminalToArea(private val store: BoardStore) {
    data class Input(
        val areaId: AreaId,
        val title: String,
        val command: String,
        val workingDirectory: String,
        val environment: Map<String, String> = emptyMap(),
    )

    operator fun invoke(input: Input): TerminalId? {
        val id = TerminalId.new()
        val change = store.change {
            it.addTerminal(input.areaId, id, input.title, TerminalConfig(input.command.trim(), input.workingDirectory.trim(), input.environment))
        }
        return id.takeIf { change.events.isNotEmpty() }
    }
}
