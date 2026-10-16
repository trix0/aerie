package app.tasker.board.application

import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldSize

/**
 * Use case: the user drops a card. If its center lands on another area it moves there (like moving a
 * ticket to the next column); otherwise it stays in its own area at the new spot. The session keeps running.
 */
class MoveTerminal(private val store: BoardStore) {
    operator fun invoke(id: TerminalId, worldTopLeft: WorldPoint, size: WorldSize) {
        store.change { board ->
            val (current, _) = board.findCard(id) ?: return@change app.tasker.board.domain.BoardChange.none(board)
            val center = WorldPoint(worldTopLeft.x + size.width / 2, worldTopLeft.y + size.height / 2)
            val target = board.areaAt(center, except = current.id) ?: current
            board.moveTerminal(id, target.id, worldTopLeft)
        }
    }
}
