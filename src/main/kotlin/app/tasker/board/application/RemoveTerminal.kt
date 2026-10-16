package app.tasker.board.application

import app.tasker.shared.kernel.TerminalId

/** Use case: close a card. Sessions stops its process when it sees TerminalRemoved. */
class RemoveTerminal(private val store: BoardStore) {
    operator fun invoke(id: TerminalId) {
        store.change { it.removeTerminal(id) }
    }
}
