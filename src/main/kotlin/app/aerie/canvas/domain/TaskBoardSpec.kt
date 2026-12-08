package app.aerie.canvas.domain

import app.aerie.shared.kernel.BoardId

/**
 * What makes a board a task board: the [prefix] of its tasks' ids (`T` gives T-1, T-2, …) and the board the
 * workspaces opened from its tasks go to ([workspaceBoard]; null: ask). A task board holds text and tasks, never
 * workspaces. Its tasks are kept by the tasks feature, outside the canvas. [primary]: the canvas's main task list,
 * used when a task board is not named; at most one per canvas (see [Canvas.setPrimaryTaskBoard]).
 */
data class TaskBoardSpec(val prefix: String, val workspaceBoard: BoardId? = null, val primary: Boolean = false) {
    companion object {
        const val MAX_PREFIX = 10
        private val VALID = Regex("^[A-Z][A-Z0-9]*$")

        /**
         * [raw] as a prefix: upper case, a trailing `-` or `-number` dropped (`t-number` → `T`). Null when it is not one:
         * letters and digits only, starting with a letter, at most [MAX_PREFIX] long.
         */
        fun cleanPrefix(raw: String): String? {
            val p = raw.trim().uppercase().replace(Regex("-(NUMBER|N|#|\\d*)$"), "").trimEnd('-')
            return p.takeIf { it.length in 1..MAX_PREFIX && VALID.matches(it) }
        }
    }
}
