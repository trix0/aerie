package app.tasker.shared.kernel

import java.util.UUID

/** Identity of a board (a titled box on the canvas). */
@JvmInline
value class BoardId(val value: String) {
    companion object {
        fun new(): BoardId = BoardId("a_" + UUID.randomUUID().toString().take(8))
    }
}

/** Identity of a workspace's terminal. A workspace and its session share this id (one session per workspace). */
@JvmInline
value class TerminalId(val value: String) {
    companion object {
        fun new(): TerminalId = TerminalId("t_" + UUID.randomUUID().toString().take(8))
    }
}
