package app.aerie.tasks.domain

import app.aerie.shared.kernel.TerminalId

/** A rule of task boards was broken (e.g. deleting a task that came from another system); [message] is for the user. */
class TaskException(message: String) : RuntimeException(message)

/** One part of a task board's content, in order: free text, or a task. */
sealed interface TaskBlock {
    /** Stable within the board: a text block's id, or `#<number>` for a task. */
    val key: String
}

/** Free text between tasks (any number of lines). */
data class TaskText(val id: String, val text: String) : TaskBlock {
    override val key: String get() = id
}

data class TaskRow(val task: Task) : TaskBlock {
    override val key: String get() = keyOf(task.number)

    companion object {
        fun keyOf(number: Int) = "#$number"
    }
}

/**
 * Aggregate: the content of one task board. Tasks are numbered from [next], which only goes up: a number is never
 * issued twice, also not after a delete. [reserved] numbers were issued elsewhere before (tasks not brought over yet)
 * and may be given back only to those tasks, each once. Deleted tasks are kept in [deleted], hidden.
 *
 * Tasks are blocks of their own, never parsed from text: rewording a task, or editing the text around it, never
 * changes which task it is.
 */
data class TaskList(
    val next: Int = 1,
    val reserved: Set<Int> = emptySet(),
    val blocks: List<TaskBlock> = emptyList(),
    val deleted: List<Task> = emptyList(),
) {
    val tasks: List<Task> get() = blocks.mapNotNull { (it as? TaskRow)?.task }

    /** Whether any number was issued (or reserved) yet: the board's prefix may change only before. */
    val hasIssued: Boolean get() = next > 1 || reserved.isNotEmpty() || tasks.isNotEmpty() || deleted.isNotEmpty()

    fun task(number: Int): Task? = tasks.firstOrNull { it.number == number }

    /**
     * Adds a task after block [after] (null: at the end) and returns it. It gets the next number, or [number] when that
     * is a reserved one (bringing back a task issued before).
     */
    fun add(
        title: String,
        now: Long,
        after: String? = null,
        number: Int? = null,
        origin: TaskOrigin = TaskOrigin.MANUAL,
        aliases: List<String> = emptyList(),
        edit: TaskEdit = TaskEdit(),
    ): Pair<TaskList, Task> {
        val clean = cleanTitle(title).ifEmpty { throw TaskException("A task needs a title.") }
        val n = number ?: next
        if (number != null && number !in reserved) {
            throw TaskException(
                if (number < next || task(number) != null) "Number $number was issued already; numbers are never issued twice."
                else "Number $number is not reserved; new tasks get the next number ($next).",
            )
        }
        val task = Task(n, clean, added = now, origin = origin, aliases = cleanAliases(aliases)).applied(edit.copy(title = null))
        val list = copy(
            next = if (number == null) next + 1 else next,
            reserved = reserved - n,
            blocks = inserted(TaskRow(task), after),
        )
        return list to task
    }

    /** Changes a task's own fields (title, verdict, links, assignee, investigated) and adds aliases. */
    fun edit(number: Int, edit: TaskEdit): TaskList = map(number) { it.applied(edit) }

    /**
     * Closes a task as [state] ([TaskState.Done] or [TaskState.Parked]) with [note]. Closing a closed task again
     * updates it: a new note replaces the old one, which goes to the history; a blank note keeps the old one.
     */
    fun close(number: Int, state: TaskState, note: String, now: Long): TaskList {
        if (!state.closed) throw TaskException("Close a task as done or parked; reopen it to make it open again.")
        val clean = cleanNote(note)
        return map(number) { t ->
            if (!t.state.closed) {
                t.copy(state = state, note = clean, closedAt = now)
            } else {
                val replaced = clean.isNotEmpty() && clean != t.note
                t.copy(
                    state = state,
                    note = if (clean.isEmpty()) t.note else clean,
                    noteHistory = if (replaced && t.note.isNotEmpty()) t.noteHistory + PastNote(t.state, t.note, t.closedAt) else t.noteHistory,
                    closedAt = if (state == t.state) t.closedAt else now,
                )
            }
        }
    }

    /** Opens a closed task again; its note goes to the history (it is usually the most useful text on the task). */
    fun reopen(number: Int): TaskList = map(number) { t ->
        if (!t.state.closed) t
        else t.copy(state = TaskState.Open, note = "", closedAt = null, noteHistory = t.noteHistory + PastNote(t.state, t.note, t.closedAt))
    }

    /** Removes a task from the board (the red ✕). It is kept, hidden; its number is never issued again. */
    fun delete(number: Int, now: Long): TaskList {
        val task = task(number) ?: throw notFound(number)
        if (!task.deletable) throw TaskException("This task came from ${task.origin.source}: park it instead of deleting it.")
        return copy(blocks = blocks.filterNot { it is TaskRow && it.task.number == number }, deleted = deleted + task.copy(deletedAt = now))
            .mergedTexts()
    }

    /** Names the workspace the task is worked in (null: none). Every name it had stays in [Task.workedUnder]. */
    fun setSlug(number: Int, slug: String?): TaskList = map(number) { t ->
        val s = slug?.trim()?.takeIf { it.isNotEmpty() }
        t.copy(slug = s, workedUnder = if (s == null || s in t.workedUnder) t.workedUnder else t.workedUnder + s)
    }

    /**
     * Links the task to [workspace] (null: unlinks it), named [slug] when it has a branch of its own. [label] (its
     * name, else its title) goes into [Task.workedUnder].
     */
    fun link(number: Int, workspace: TerminalId?, slug: String?, label: String? = slug): TaskList = map(number) { t ->
        val s = slug?.trim()?.takeIf { it.isNotEmpty() }
        val l = label?.trim()?.takeIf { it.isNotEmpty() }
        t.copy(
            workspace = workspace,
            slug = if (workspace == null) null else s,
            workedUnder = if (l == null || l in t.workedUnder) t.workedUnder else t.workedUnder + l,
        )
    }

    /** A skill saw the task again in its source. */
    fun markSeen(number: Int, now: Long): TaskList = map(number) { it.copy(lastSeen = now) }

    fun setBriefHash(number: Int, hash: String?): TaskList = map(number) { it.copy(briefHash = hash) }

    /** Moves a task (or a text block) to position [index] among the blocks. */
    fun move(key: String, index: Int): TaskList {
        val block = blocks.firstOrNull { it.key == key } ?: return this
        val rest = blocks - block
        return copy(blocks = rest.toMutableList().apply { add(index.coerceIn(0, rest.size), block) }).mergedTexts()
    }

    /** Adds a text block after block [after] (null: at the end). */
    fun addText(id: String, text: String, after: String? = null): TaskList {
        require(blocks.none { it.key == id }) { "Block $id already exists" }
        return copy(blocks = inserted(TaskText(id, text.take(MAX_TEXT)), after))
    }

    fun editText(id: String, text: String): TaskList =
        copy(blocks = blocks.map { if (it is TaskText && it.id == id) it.copy(text = text.take(MAX_TEXT)) else it })

    fun removeText(id: String): TaskList = copy(blocks = blocks.filterNot { it is TaskText && it.id == id }).mergedTexts()

    /**
     * Brings over tasks issued elsewhere (the old task store), keeping their numbers: only into a board that never
     * issued a number. [reserve]: numbers issued there whose tasks are not brought now; [nextAtLeast]: that store's
     * own counter. New tasks then start after the highest of all of them.
     */
    fun imported(tasks: List<Task>, reserve: Set<Int>, nextAtLeast: Int = 1): TaskList {
        if (hasIssued) throw TaskException("Tasks can only be imported into a task board that has never issued a number.")
        val numbers = tasks.map { it.number }
        if (numbers.any { it < 1 } || reserve.any { it < 1 }) throw TaskException("Task numbers start at 1.")
        numbers.groupBy { it }.filter { it.value.size > 1 }.keys.firstOrNull()?.let { throw TaskException("Number $it appears twice.") }
        reserve.firstOrNull { it in numbers }?.let { throw TaskException("Number $it is both imported and reserved.") }
        val highest = (numbers + reserve).maxOrNull() ?: 0
        val cleaned = tasks.map { it.copy(title = cleanTitle(it.title).ifEmpty { "Task ${it.number}" }, note = cleanNote(it.note)) }
        return copy(
            next = maxOf(highest + 1, nextAtLeast, next),
            reserved = reserve,
            blocks = blocks + cleaned.sortedBy { it.number }.map(::TaskRow),
        )
    }

    /**
     * The blocks to show on [now]: closed tasks drop out [hideClosedAfterDays] days after closing unless [showClosed];
     * text blocks always show.
     */
    fun visibleBlocks(now: Long, showClosed: Boolean, hideClosedAfterDays: Int = HIDE_CLOSED_AFTER_DAYS): List<TaskBlock> =
        if (showClosed) blocks
        else blocks.filter { b -> b !is TaskRow || !isHidden(b.task, now, hideClosedAfterDays) }

    /** Tasks matching [query]: the id (`T-7`, `t-7` or `7`), any alias (exactly, any case), else words of the title. */
    fun find(query: String, prefix: String, includeDeleted: Boolean = false): List<Task> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val pool = tasks + if (includeDeleted) deleted else emptyList()
        numberIn(q, prefix)?.let { n -> pool.filter { it.number == n }.takeIf { it.isNotEmpty() }?.let { return it } }
        pool.filter { t -> t.aliases.any { it.equals(q, ignoreCase = true) } }.takeIf { it.isNotEmpty() }?.let { return it }
        val words = q.lowercase().split(Regex("\\s+"))
        return pool.filter { t -> words.all { t.title.lowercase().contains(it) } }
    }

    private fun isHidden(task: Task, now: Long, days: Int): Boolean =
        task.state.closed && task.closedAt != null && now - task.closedAt > days * DAY

    private fun map(number: Int, transform: (Task) -> Task): TaskList {
        if (task(number) == null) throw notFound(number)
        return copy(blocks = blocks.map { if (it is TaskRow && it.task.number == number) TaskRow(transform(it.task)) else it })
    }

    private fun inserted(block: TaskBlock, after: String?): List<TaskBlock> {
        val at = after?.let { key -> blocks.indexOfFirst { it.key == key } }?.takeIf { it >= 0 }?.plus(1) ?: blocks.size
        return blocks.toMutableList().apply { add(at, block) }
    }

    /** Neighbouring text blocks become one, so deleting a task between two texts leaves one text. */
    private fun mergedTexts(): TaskList {
        val merged = mutableListOf<TaskBlock>()
        for (b in blocks) {
            val last = merged.lastOrNull()
            if (b is TaskText && last is TaskText) merged[merged.lastIndex] = last.copy(text = (last.text + "\n" + b.text).take(MAX_TEXT))
            else merged += b
        }
        return copy(blocks = merged)
    }

    private fun notFound(number: Int) = TaskException("There is no task $number on this board.")

    companion object {
        const val HIDE_CLOSED_AFTER_DAYS = 14
        const val MAX_TEXT = 10_000
        const val MAX_TITLE = 500
        const val MAX_VERDICT = 500
        const val MAX_URL = 2_000
        private const val DAY = 24L * 60 * 60 * 1000
        private val LINE_BREAKS = Regex("\\s*[\\r\\n]+\\s*")
        private val SPACES = Regex("\\s+")
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

        fun cleanTitle(text: String) = text.replace(LINE_BREAKS, " ").trim().take(MAX_TITLE)

        fun cleanNote(text: String) = text.trim().take(MAX_TEXT)

        fun cleanVerdict(text: String) = text.replace(LINE_BREAKS, " ").trim().take(MAX_VERDICT)

        /** No spaces; a link without a scheme (`jira.example.com/T-1`) gets `https://`. Blank links are dropped. */
        fun cleanLinks(links: List<String>): List<String> = links.map { it.replace(SPACES, "").take(MAX_URL) }
            .filter { it.isNotEmpty() }
            .map { if (SCHEME.containsMatchIn(it)) it else "https://$it" }
            .distinct()

        fun cleanAliases(aliases: List<String>) = aliases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        /** The number in an id like `T-7` (any case), or a bare `7`; null if [ref] is neither. */
        fun numberIn(ref: String, prefix: String): Int? {
            val r = ref.trim()
            r.toIntOrNull()?.let { return it.takeIf { n -> n > 0 } }
            if (!r.startsWith("$prefix-", ignoreCase = true)) return null
            return r.substring(prefix.length + 1).toIntOrNull()?.takeIf { it > 0 }
        }
    }
}

/** Applies an edit to a task's own fields. */
internal fun Task.applied(edit: TaskEdit): Task = copy(
    title = edit.title?.let { TaskList.cleanTitle(it).ifEmpty { title } } ?: title,
    verdict = edit.verdict?.let(TaskList::cleanVerdict) ?: verdict,
    links = edit.links?.let(TaskList::cleanLinks) ?: links,
    assignee = edit.assignee ?: assignee,
    investigated = edit.investigated ?: investigated,
    aliases = if (edit.addAliases.isEmpty()) aliases else TaskList.cleanAliases(aliases + edit.addAliases),
)
