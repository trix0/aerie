package app.tasker.board.application

import app.tasker.shared.kernel.TerminalId

/** Use case: the user edits a card's title. */
class RenameTerminal(private val store: BoardStore) {
    operator fun invoke(id: TerminalId, title: String) {
        store.change { it.renameTerminal(id, title) }
    }
}
