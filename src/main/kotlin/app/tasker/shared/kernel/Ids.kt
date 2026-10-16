package app.tasker.shared.kernel

import java.util.UUID

/** Identity of an area (a titled box on the board). */
@JvmInline
value class AreaId(val value: String) {
    companion object {
        fun new(): AreaId = AreaId("a_" + UUID.randomUUID().toString().take(8))
    }
}

/** Identity of a terminal card. A card and its session share this id (one session per card). */
@JvmInline
value class TerminalId(val value: String) {
    companion object {
        fun new(): TerminalId = TerminalId("t_" + UUID.randomUUID().toString().take(8))
    }
}
