package app.tasker.canvas.application

import app.tasker.canvas.domain.TerminalConfig
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: "+ Terminal" in a board. Adds the workspace; the Sessions feature starts the process
 * when it sees WorkspaceAdded.
 */
class AddWorkspace(private val canvases: Canvases) {
    data class Input(
        val boardId: BoardId,
        val title: String,
        val command: String,
        val workingDirectory: String,
        val environment: Map<String, String> = emptyMap(),
    )

    operator fun invoke(input: Input): TerminalId? {
        val id = TerminalId.new()
        val change = canvases.active.change {
            it.addWorkspace(input.boardId, id, input.title, TerminalConfig(input.command.trim(), input.workingDirectory.trim(), input.environment))
        }
        return id.takeIf { change.events.isNotEmpty() }
    }
}
