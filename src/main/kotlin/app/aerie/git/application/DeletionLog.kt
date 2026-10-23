package app.aerie.git.application

/**
 * Port: a record of everything Aerie deletes in the user's repositories (worktree folders, branches), with why, so any
 * deletion can be traced afterwards. Aerie deletes only what it created; this log is how that can be checked.
 */
fun interface DeletionLog {
    /** [what] was deleted, e.g. "worktree C:\dev\shop.aerie-worktrees\fix-login"; [reason] says what asked for it. */
    fun deleted(what: String, reason: String)

    companion object {
        val None = DeletionLog { _, _ -> }
    }
}
