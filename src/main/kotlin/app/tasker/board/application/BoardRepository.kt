package app.tasker.board.application

import app.tasker.board.domain.Board

/** Port: where the board is kept between launches. */
interface BoardRepository {
    fun load(): Board?
    fun save(board: Board)
}
