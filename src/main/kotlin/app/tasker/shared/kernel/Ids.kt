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

/** Identity of a project (one repository, or a plain folder, with its own canvas). */
@JvmInline
value class ProjectId(val value: String) {
    companion object {
        fun new(): ProjectId = ProjectId("p_" + UUID.randomUUID().toString().take(8))
    }
}

/** Identity of an agent preset (a named way to start a workspace's terminal, e.g. Claude Code). */
@JvmInline
value class PresetId(val value: String) {
    companion object {
        fun new(): PresetId = PresetId("ps_" + UUID.randomUUID().toString().take(8))
    }
}

/** Identity of a sticky note on the canvas. */
@JvmInline
value class NoteId(val value: String) {
    companion object {
        fun new(): NoteId = NoteId("n_" + UUID.randomUUID().toString().take(8))
    }
}

/** Identity of one checklist item on a note. */
@JvmInline
value class NoteItemId(val value: String) {
    companion object {
        fun new(): NoteItemId = NoteItemId("i_" + UUID.randomUUID().toString().take(8))
    }
}
