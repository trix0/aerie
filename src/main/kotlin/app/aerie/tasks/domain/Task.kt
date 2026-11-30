package app.aerie.tasks.domain

import app.aerie.shared.kernel.TerminalId

/** Where a task is in its life. [Done] and [Parked] are closed: they carry a note saying what came of it, or why. */
enum class TaskState(val label: String, val noteLabel: String) {
    Open("Open", ""),
    Done("Done", "What was done, and what is left"),
    /** Not done, but no longer on the list: reassigned, overtaken by events, dropped by a decision elsewhere. */
    Parked("Parked", "Why it was parked");

    val closed: Boolean get() = this != Open
}

/** Who a task is for. */
enum class Assignee(val label: String) { Mine("Mine"), Unassigned("Unassigned") }

/** A closing note a task had before it was reopened or closed again with another note. Kept forever. */
data class PastNote(val state: TaskState, val note: String, val at: Long?)

/**
 * Where a task came from: typed by the user ([source] null), or brought in from another system's record (a meeting
 * page, …) by a skill. Such a task is someone else's record too, so it is parked instead of deleted.
 */
data class TaskOrigin(val source: String? = null, val ref: String? = null) {
    val manual: Boolean get() = source == null

    companion object {
        val MANUAL = TaskOrigin()
    }
}

/**
 * One task of a task board. Its [number] (shown with the board's prefix, e.g. T-7) is minted once and never issued
 * again. It refers to the workspace it is worked in by that workspace's name ([slug]), never by the workspace itself,
 * so closing the workspace leaves the task, its note and the name it was worked under.
 */
data class Task(
    val number: Int,
    /** One line. */
    val title: String,
    val state: TaskState = TaskState.Open,
    /** The closing note (what was done / why it was parked); blank while open or when closed without one. */
    val note: String = "",
    /** Earlier notes, oldest first. A reopen or a re-close with another note moves the current one here. */
    val noteHistory: List<PastNote> = emptyList(),
    val closedAt: Long? = null,
    val added: Long,
    val firstSeen: Long = added,
    val lastSeen: Long = added,
    val origin: TaskOrigin = TaskOrigin.MANUAL,
    /** Every foreign id it has worn (e.g. a meeting page's item id); a lookup matches any of them. */
    val aliases: List<String> = emptyList(),
    /** One line: what the investigation concluded. Blank: nobody concluded anything (an honest empty, not a gap). */
    val verdict: String = "",
    val links: List<String> = emptyList(),
    val assignee: Assignee = Assignee.Mine,
    val investigated: Boolean = false,
    /** The workspace it is linked to (like a note's task): shows its live status. Null: none linked. */
    val workspace: TerminalId? = null,
    /** The name of its workspace (folder and branch), when it has one; finds it again if the link is lost. */
    val slug: String? = null,
    /** Every workspace it was worked in (name, or title for one without a branch), oldest first. */
    val workedUnder: List<String> = emptyList(),
    /** Hash of the brief as a tool last wrote it; a brief file that differs was edited by hand. Null: never written by a tool. */
    val briefHash: String? = null,
    /** When it was deleted (the red ✕); deleted tasks are kept, hidden, so their number stays used. */
    val deletedAt: Long? = null,
) {
    val deletable: Boolean get() = origin.manual

    fun id(prefix: String) = "$prefix-$number"
}

/** Changes to a task's own fields; null leaves a field as it is. */
data class TaskEdit(
    val title: String? = null,
    val verdict: String? = null,
    val links: List<String>? = null,
    val assignee: Assignee? = null,
    val investigated: Boolean? = null,
    val addAliases: List<String> = emptyList(),
)
