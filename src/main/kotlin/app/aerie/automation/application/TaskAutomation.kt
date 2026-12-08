package app.aerie.automation.application

import app.aerie.canvas.domain.Board
import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.application.AddTask
import app.aerie.tasks.application.ChangeTaskBoard
import app.aerie.tasks.application.CloseTask
import app.aerie.tasks.application.CreateTaskBoard
import app.aerie.tasks.application.DeleteTask
import app.aerie.tasks.application.EditTask
import app.aerie.tasks.application.EditTaskText
import app.aerie.tasks.application.MoveTaskBlock
import app.aerie.tasks.application.ImportTasks
import app.aerie.tasks.application.LinkTaskWorkspace
import app.aerie.tasks.application.OpenTask
import app.aerie.tasks.application.ReopenTask
import app.aerie.tasks.application.SetPrimaryTaskBoard
import app.aerie.tasks.application.SetTaskBrief
import app.aerie.tasks.application.TaskBoardRef
import app.aerie.tasks.application.TaskBoards
import app.aerie.tasks.application.TaskWorkspace
import app.aerie.tasks.application.TaskWorkspaces
import app.aerie.tasks.domain.Assignee
import app.aerie.tasks.domain.PastNote
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskEdit
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskOrigin
import app.aerie.tasks.domain.TaskRow
import app.aerie.tasks.domain.TaskState
import app.aerie.tasks.domain.TaskText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Task boards for outside callers (Claude, skills): read, add, close, park, reopen and delete tasks, write briefs and
 * open tasks in workspaces, on any task board, without touching Aerie's files. A task is named by its id (`T-7`) or
 * number; a task board by its id, title or prefix.
 */
class TaskAutomation(
    private val boards: TaskBoards,
    private val workspaces: TaskWorkspaces,
    private val createTaskBoard: CreateTaskBoard,
    private val changeTaskBoard: ChangeTaskBoard,
    private val setPrimaryTaskBoard: SetPrimaryTaskBoard,
    private val addTask: AddTask,
    private val editTask: EditTask,
    private val closeTask: CloseTask,
    private val reopenTask: ReopenTask,
    private val deleteTask: DeleteTask,
    private val editTaskText: EditTaskText,
    private val moveTaskBlock: MoveTaskBlock,
    private val importTasks: ImportTasks,
    private val setTaskBrief: SetTaskBrief,
    private val openTask: OpenTask,
    private val linkTaskWorkspace: LinkTaskWorkspace,
    private val clock: Clock,
    private val projectOf: (String?) -> Project,
    private val boardOf: (String, String?) -> Pair<Project, Board>,
    private val workspaceOf: (String, String?) -> TerminalId,
) {
    // ----------------------------------------------------------------- boards

    fun createBoard(title: String, prefix: String, workspaceBoard: String?, projectRef: String?, primary: Boolean = false): Map<String, Any?> = guard {
        val project = projectOf(projectRef)
        val id = createTaskBoard(title, prefix, project = project.id)
        workspaceBoard?.takeIf { it.isNotBlank() }?.let { changeTaskBoard(id, workspaceBoard = boardOf(it, project.id.value).second.id, project = project.id) }
        if (primary) setPrimaryTaskBoard(id, true, project.id)
        boardView(boards.ref(id, project.id))
    }

    fun updateBoard(boardRef: String, prefix: String?, workspaceBoard: String?, projectRef: String?, primary: Boolean? = null): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val wb = workspaceBoard?.let { if (it.isBlank()) null else boardOf(it, ref.project.id.value).second.id }
        changeTaskBoard(ref.board.id, prefix?.takeIf { it.isNotBlank() }, wb, clearWorkspaceBoard = workspaceBoard?.isBlank() == true, project = ref.project.id)
        primary?.let { setPrimaryTaskBoard(ref.board.id, it, ref.project.id) }
        boardView(boards.ref(ref.board.id, ref.project.id))
    }

    fun listBoards(projectRef: String?): List<Map<String, Any?>> = guard {
        val project = projectOf(projectRef)
        val canvas = boards.projects.canvasOf(project.id)?.canvas?.value ?: throw AutomationException("Project '${project.name}' no longer exists.")
        canvas.taskBoards.map { boardView(TaskBoardRef(project, it)) }
    }

    // ----------------------------------------------------------------- tasks

    fun list(boardRef: String, states: List<String>?, all: Boolean, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val wanted = states?.map(::stateOf)?.toSet()
        val list = boards.list(ref)
        val shown = list.visibleBlocks(clock.nowMillis(), showClosed = all || wanted != null)
            .filterIsInstance<TaskRow>().map { it.task }
            .filter { wanted == null || it.state in wanted }
        mapOf(
            "board" to ref.board.title,
            "prefix" to ref.prefix,
            "tasks" to shown.map { taskRow(ref, it) },
            "hiddenClosed" to if (all || wanted != null) null else list.tasks.count { it.state.closed } - shown.count { it.state.closed },
            "problem" to boards.stores.problemOf(ref.project.id, ref.board.id),
        )
    }

    fun get(boardRef: String, taskRef: String, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        val brief = setTaskBrief.state(ref, task)
        taskRow(ref, task) + mapOf(
            "noteHistory" to task.noteHistory.map(::pastNote),
            "added" to date(task.added),
            "firstSeen" to date(task.firstSeen),
            "lastSeen" to date(task.lastSeen),
            "workedUnder" to task.workedUnder,
            "brief" to brief.text,
            "briefEditedByHand" to if (brief.exists) brief.editedByHand else null,
            "briefPath" to brief.path,
            "candidates" to if (task.slug == null) workspaces.candidates(ref.project, ref.idOf(task), ref.prefix, task).map { mapOf("id" to it.id.value, "title" to it.title) } else null,
        )
    }

    fun find(query: String, boardRef: String?, projectRef: String?): List<Map<String, Any?>> = guard {
        val refs = if (boardRef != null) listOf(taskBoard(boardRef, projectRef)) else {
            val project = projectOf(projectRef)
            boards.projects.canvasOf(project.id)?.canvas?.value?.taskBoards.orEmpty().map { TaskBoardRef(project, it) }
        }
        refs.flatMap { ref -> boards.list(ref).find(query, ref.prefix, includeDeleted = true).map { t -> taskRow(ref, t) + ("board" to ref.board.title) } }
    }

    fun add(
        boardRef: String,
        title: String,
        edit: TaskEdit,
        source: String?,
        sourceRef: String?,
        aliases: List<String>,
        after: String?,
        number: Int?,
        projectRef: String?,
    ): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val origin = source?.takeIf { it.isNotBlank() }?.let { TaskOrigin(it.trim(), sourceRef?.trim()?.takeIf { r -> r.isNotEmpty() }) } ?: TaskOrigin.MANUAL
        val afterKey = after?.let { blockKey(ref, it) }
        val (_, task) = addTask(ref.board.id, title, afterKey, edit, origin, aliases, number, ref.project.id)
        taskRow(ref, task)
    }

    fun update(boardRef: String, taskRef: String, edit: TaskEdit, seen: Boolean, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        taskRow(ref, editTask(ref.board.id, task(ref, taskRef).number, edit, seen, ref.project.id))
    }

    fun close(boardRef: String, taskRef: String, state: String, note: String, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val result = closeTask(ref.board.id, task(ref, taskRef).number, stateOf(state), note, ref.project.id)
        taskRow(ref, result.task) + ("warning" to result.warning)
    }

    fun reopen(boardRef: String, taskRef: String, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        taskRow(ref, reopenTask(ref.board.id, task(ref, taskRef).number, ref.project.id))
    }

    fun delete(boardRef: String, taskRef: String, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        deleteTask(ref.board.id, task.number, ref.project.id)
        mapOf("deleted" to ref.idOf(task), "note" to "${ref.idOf(task)} is gone from the board; its number is never issued again.")
    }

    fun text(boardRef: String, block: String?, text: String?, after: String?, remove: Boolean, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val id = when {
            block == null -> editTaskText.add(ref.board.id, text.orEmpty(), after?.let { blockKey(ref, it) }, ref.project.id)
            remove -> block.also { editTaskText.remove(ref.board.id, it, ref.project.id) }
            else -> block.also { editTaskText.change(ref.board.id, it, text.orEmpty(), ref.project.id) }
        }
        mapOf("block" to id, "content" to content(ref))
    }

    /** Moves a task or text block after another block ("top": first), or to position [index] (0 = top). */
    fun move(boardRef: String, block: String, after: String?, index: Int?, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val blocks = boards.list(ref).blocks
        val key = blockKey(ref, block)
        val from = blocks.indexOfFirst { it.key == key }
        if (from < 0) throw AutomationException("There is no task or text block '$block' on this board.")
        val to = when {
            after != null && after.trim().equals("top", ignoreCase = true) -> 0
            after != null -> {
                val anchor = blocks.indexOfFirst { it.key == blockKey(ref, after) }
                if (anchor < 0) throw AutomationException("There is no task or text block '$after' on this board.")
                if (from < anchor) anchor else anchor + 1
            }
            index != null -> index
            else -> throw AutomationException("Give after (a task id, a block id or \"top\") or index.")
        }
        moveTaskBlock(ref.board.id, key, to, ref.project.id)
        mapOf("content" to content(ref))
    }

    // ----------------------------------------------------------------- briefs

    fun getBrief(boardRef: String, taskRef: String, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        val brief = setTaskBrief.state(ref, task)
        mapOf("task" to ref.idOf(task), "brief" to brief.text, "editedByHand" to if (brief.exists) brief.editedByHand else null, "path" to brief.path)
    }

    fun setBrief(boardRef: String, taskRef: String, text: String, replace: Boolean, replaceEdited: Boolean, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        val brief = setTaskBrief(ref.board.id, task.number, text, replace, replaceEdited, project = ref.project.id)
        mapOf("task" to ref.idOf(task), "written" to true, "path" to brief.path)
    }

    // ----------------------------------------------------------------- workspaces

    fun open(
        boardRef: String,
        taskRef: String,
        slug: String?,
        workspaceBoard: String?,
        adoptFolder: Boolean,
        ignoreCandidates: Boolean,
        projectRef: String?,
    ): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        val wb = workspaceBoard?.takeIf { it.isNotBlank() }?.let { boardOf(it, ref.project.id.value).second.id }
        val id = ref.idOf(task)
        when (val r = openTask(ref.board.id, task.number, slug, wb, adoptFolder, ignoreCandidates, ref.project.id)) {
            is OpenTask.Result.Live -> mapOf("result" to "live", "workspace" to r.workspace.value, "title" to r.title,
                "note" to "$id's workspace is running already; nothing new was opened (use send_input / read_terminal on it).")
            is OpenTask.Result.Resumed -> mapOf("result" to "resumed", "workspace" to r.workspace.value, "title" to r.title,
                "note" to "Its terminal was restarted; the agent continues its conversation (the brief is not given again).")
            is OpenTask.Result.Created -> mapOf("result" to "created", "workspace" to r.workspace.value, "slug" to r.slug,
                "note" to "Made as ${r.slug}; its setup is preparing until the terminal starts (wait_for_terminal).")
            is OpenTask.Result.NotReady -> mapOf("result" to "not_ready", "workspace" to r.workspace.value, "title" to r.title, "note" to "Not opened: ${r.why}.")
            is OpenTask.Result.NeedsName -> mapOf("result" to "needs_name", "proposal" to r.proposal,
                "note" to "Ask the user to confirm or change the workspace name (it becomes a pushed branch), then call open_task again with slug.")
            is OpenTask.Result.Candidates -> mapOf("result" to "candidate", "workspaces" to r.workspaces.map { mapOf("id" to it.id.value, "title" to it.title) },
                "note" to "These look like $id's workspace but are not linked. Ask the user: link one (link_task_workspace), or open_task with ignore_candidates.")
            is OpenTask.Result.FolderFound -> mapOf("result" to "folder_found", "slug" to r.slug, "path" to r.path,
                "note" to "A workspace folder named ${r.slug} exists but is not on the canvas. Ask the user, then open_task with adopt_folder: true to import it.")
            is OpenTask.Result.SlugTaken -> mapOf("result" to "slug_taken", "slug" to r.slug, "note" to "Not made: ${r.why}. Ask the user for another name.")
            OpenTask.Result.NeedsBoard -> mapOf("result" to "needs_board",
                "note" to "Say which board the workspace goes to (workspace_board), or set the task board's default (update_task_board).")
            is OpenTask.Result.Failed -> throw AutomationException(r.reason)
        }
    }

    fun link(boardRef: String, taskRef: String, workspaceRef: String?, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val task = task(ref, taskRef)
        val ws = workspaceRef?.takeIf { it.isNotBlank() }?.let { workspaceOf(it, ref.project.id.value) }
        taskRow(ref, linkTaskWorkspace(ref.board.id, task.number, ws, ref.project.id))
    }

    // ----------------------------------------------------------------- import and read-out

    /** Brings tasks from the old store over with their numbers; see [ImportTasks]. */
    fun import(boardRef: String, items: List<Map<*, *>>, reserve: List<Int>, nextAtLeast: Int?, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val now = clock.nowMillis()
        val tasks = items.map { m -> taskFrom(m, now) }
        importTasks(ref.board.id, tasks, reserve.toSet(), nextAtLeast ?: 1, ref.project.id)
        val list = boards.list(ref)
        mapOf(
            "imported" to tasks.size,
            "byState" to list.tasks.groupingBy { it.state.name.lowercase() }.eachCount(),
            "reserved" to list.reserved.sorted(),
            "next" to ref.idOf(list.next),
        )
    }

    /** The board as markdown: text as it is, tasks as table rows (open ones and those closed in the last 14 days). */
    fun readOut(boardRef: String, all: Boolean, projectRef: String?): Map<String, Any?> = guard {
        val ref = taskBoard(boardRef, projectRef)
        val out = StringBuilder("# ${ref.board.title}\n\n")
        var inTable = false
        for (block in boards.list(ref).visibleBlocks(clock.nowMillis(), all)) {
            when (block) {
                is TaskText -> {
                    if (inTable) out.append('\n')
                    inTable = false
                    if (block.text.isNotBlank()) out.append(block.text.trim()).append("\n\n")
                }
                is TaskRow -> {
                    if (!inTable) out.append("| Id | Task | State | Workspace | Verdict | Links |\n|---|---|---|---|---|---|\n")
                    inTable = true
                    val t = block.task
                    val cells = listOf(ref.idOf(t), t.title, t.state.label + if (t.note.isNotBlank()) ": ${t.note}" else "",
                        workspaceLabel(workspaces.of(ref.project, t)), t.verdict, t.links.joinToString(" "))
                    out.append("| ").append(cells.joinToString(" | ") { it.replace("|", "\\|").replace("\n", " ") }).append(" |\n")
                }
            }
        }
        mapOf("markdown" to out.toString().trimEnd())
    }

    // ----------------------------------------------------------------- views and helpers

    private fun boardView(ref: TaskBoardRef): Map<String, Any?> {
        val list = boards.list(ref)
        val workspaceBoard = ref.spec.workspaceBoard?.let { id -> boards.projects.canvasOf(ref.project.id)?.canvas?.value?.board(id)?.title }
        return mapOf(
            "id" to ref.board.id.value,
            "title" to ref.board.title,
            "prefix" to ref.prefix,
            "primary" to ref.spec.primary,
            "nextId" to ref.idOf(list.next),
            "open" to list.tasks.count { !it.state.closed },
            "closed" to list.tasks.count { it.state.closed },
            "workspaceBoard" to workspaceBoard,
        )
    }

    private fun taskRow(ref: TaskBoardRef, t: Task): Map<String, Any?> {
        val ws = workspaces.of(ref.project, t)
        return mapOf(
            "id" to ref.idOf(t),
            "title" to t.title,
            "state" to t.state.name.lowercase(),
            "note" to t.note.ifBlank { null },
            "closed" to t.closedAt?.let(::date),
            "verdict" to t.verdict.ifBlank { null },
            "links" to t.links,
            "assignee" to t.assignee.name.lowercase(),
            "investigated" to t.investigated,
            "workspace" to workspaceView(ws),
            "origin" to (t.origin.source?.let { mapOf("source" to it, "ref" to t.origin.ref) } ?: "manual"),
            "aliases" to t.aliases.ifEmpty { null },
            "deleted" to t.deletedAt?.let(::date),
        )
    }

    private fun workspaceView(ws: TaskWorkspace): Map<String, Any?>? = when (ws) {
        TaskWorkspace.None -> null
        is TaskWorkspace.OnCanvas -> mapOf(
            "id" to ws.workspace.id.value, "title" to ws.workspace.title, "board" to ws.board.title,
            "live" to ws.live, "status" to ws.label,
        )
        is TaskWorkspace.FolderOnly -> mapOf("status" to "folder exists, not on the canvas", "path" to ws.path)
        is TaskWorkspace.Gone -> mapOf("slug" to ws.slug, "status" to "none (closed or never made)")
    }

    private fun workspaceLabel(ws: TaskWorkspace): String = when (ws) {
        TaskWorkspace.None -> ""
        is TaskWorkspace.OnCanvas -> "${ws.workspace.title} (${ws.label})"
        is TaskWorkspace.FolderOnly -> "folder only"
        is TaskWorkspace.Gone -> "${ws.slug} (closed)"
    }

    private fun content(ref: TaskBoardRef): List<Map<String, Any?>> = boards.list(ref).blocks.map { b ->
        when (b) {
            is TaskText -> mapOf("block" to b.id, "text" to b.text)
            is TaskRow -> mapOf("task" to ref.idOf(b.task), "title" to b.task.title)
        }
    }

    private fun pastNote(p: PastNote) = mapOf("state" to p.state.name.lowercase(), "note" to p.note, "at" to p.at?.let(::date))

    private fun taskBoard(ref: String, projectRef: String?): TaskBoardRef {
        val project = projectOf(projectRef)
        val canvas = boards.projects.canvasOf(project.id)?.canvas?.value ?: throw AutomationException("Project '${project.name}' no longer exists.")
        val r = ref.trim()
        if (r.isEmpty()) {
            val primary = canvas.primaryTaskBoard ?: throw AutomationException(
                "No task board given, and ${project.name} has no primary task board (update_task_board primary=true marks one). Task boards: " +
                    canvas.taskBoards.joinToString { "'${it.title}' (${it.tasks!!.prefix})" }.ifEmpty { "none yet (create_task_board)" },
            )
            return TaskBoardRef(project, primary)
        }
        val board = canvas.taskBoards.firstOrNull { it.id.value == r }
            ?: canvas.taskBoards.firstOrNull { it.tasks!!.prefix.equals(r.removeSuffix("-"), ignoreCase = true) }
            ?: canvas.taskBoards.filter { it.title.equals(r, ignoreCase = true) }.singleOrNull()
            ?: canvas.taskBoards.filter { it.title.contains(r, ignoreCase = true) }.let {
                if (it.size > 1) throw AutomationException("Several task boards match '$r': " + it.joinToString { b -> "'${b.title}' (${b.tasks!!.prefix})" })
                it.singleOrNull()
            }
            ?: throw AutomationException(
                "No task board matches '$r' in ${project.name}. Task boards: " +
                    canvas.taskBoards.joinToString { "'${it.title}' (${it.tasks!!.prefix})" }.ifEmpty { "none yet (create_task_board)" },
            )
        return TaskBoardRef(project, board)
    }

    private fun task(ref: TaskBoardRef, taskRef: String): Task {
        val n = TaskList.numberIn(taskRef, ref.prefix)
            ?: throw AutomationException("'$taskRef' is not a task of “${ref.board.title}”: give its id (${ref.prefix}-7) or number.")
        return boards.list(ref).task(n) ?: throw AutomationException("There is no ${ref.idOf(n)} on “${ref.board.title}” (deleted, or not issued yet).")
    }

    /** A block named by a task id (`T-7`) or a text block id. */
    private fun blockKey(ref: TaskBoardRef, block: String): String =
        TaskList.numberIn(block, ref.prefix)?.takeIf { !block.trim().all(Char::isDigit) || boards.list(ref).task(it) != null }
            ?.let { TaskRow.keyOf(it) } ?: block.trim()

    private fun stateOf(name: String): TaskState =
        TaskState.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
            ?: throw AutomationException("Unknown state '$name'. Use: ${TaskState.entries.joinToString { it.name.lowercase() }}")

    private fun taskFrom(m: Map<*, *>, now: Long): Task {
        fun s(key: String) = (m[key] as? String)?.takeIf { it.isNotBlank() }
        fun strings(key: String) = (m[key] as? List<*>).orEmpty().map { it.toString() }
        fun time(key: String): Long? = when (val v = m[key]) {
            is Number -> v.toLong()
            is String -> v.takeIf { it.isNotBlank() }?.let(::parseTime)
            else -> null
        }
        val number = (m["number"] as? Number)?.toInt() ?: s("id")?.substringAfterLast('-')?.toIntOrNull()
            ?: throw AutomationException("Each task needs its number (or id like T-7).")
        val state = s("state")?.let { st ->
            when (st.lowercase()) {
                "done", "closed", "raised" -> TaskState.Done
                "parked", "dropped" -> TaskState.Parked
                "open" -> TaskState.Open
                else -> throw AutomationException("Task $number: unknown state '$st' (open, done, parked).")
            }
        } ?: TaskState.Open
        val added = time("added") ?: time("first_seen") ?: now
        return Task(
            number = number,
            title = s("title") ?: s("text") ?: throw AutomationException("Task $number has no title."),
            state = state,
            note = s("note").orEmpty(),
            noteHistory = (m["note_history"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map { h ->
                PastNote(TaskState.entries.firstOrNull { it.name.equals(h["state"] as? String, true) } ?: TaskState.Done, h["note"]?.toString().orEmpty(), (h["at"] as? Number)?.toLong())
            },
            closedAt = if (state.closed) time("closed_at") ?: now else null,
            added = added,
            firstSeen = time("first_seen") ?: added,
            lastSeen = time("last_seen") ?: added,
            origin = s("source")?.let { TaskOrigin(it, s("source_ref")) } ?: TaskOrigin.MANUAL,
            aliases = strings("aliases"),
            verdict = s("verdict").orEmpty(),
            links = TaskList.cleanLinks(strings("links")),
            assignee = if (s("assignee")?.lowercase() == "unassigned") Assignee.Unassigned else Assignee.Mine,
            investigated = m["investigated"] as? Boolean ?: false,
            slug = s("slug"),
            workedUnder = listOfNotNull(s("slug")),
        )
    }

    private fun parseTime(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDate.parse(text.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()

    private fun date(millis: Long): String = DATE.format(Instant.ofEpochMilli(millis))

    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: TaskException) {
        throw AutomationException(e.message ?: "Failed")
    }

    companion object {
        private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault())
    }
}
