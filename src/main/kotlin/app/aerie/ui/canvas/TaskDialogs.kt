package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.canvas.domain.Workspace
import app.aerie.git.domain.WorkspaceNaming
import app.aerie.tasks.application.BriefState
import app.aerie.tasks.domain.Assignee
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskEdit
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskState
import app.aerie.ui.common.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** "New task board": its title and the prefix of its tasks' ids. [error] is why the last try failed. */
@Composable
fun NewTaskBoardDialog(error: String?, onCreate: (title: String, prefix: String) -> Unit, onCancel: () -> Unit) {
    var title by remember { mutableStateOf("Working tasks") }
    var prefix by remember { mutableStateOf("T") }
    val clean = TaskBoardSpec.cleanPrefix(prefix)
    val focus = remember { FocusRequester() }
    val submit = { if (clean != null) onCreate(title, prefix) }
    DialogFrame(
        "New task board", onCancel, onSubmit = submit, width = 460.dp,
        subtitle = "A board of numbered tasks and free text. Opening a task makes its workspace in another board.",
        footer = {
            QuietButton("Cancel", onCancel)
            PrimaryButton("Create task board", submit, enabled = clean != null)
        },
    ) {
        Field(title, { title = it }, "Title", fieldModifier = Modifier.focusRequester(focus), placeholder = "e.g. Working tasks, Bring-up")
        Field(
            prefix, { prefix = it }, "Id prefix", mono = true,
            help = if (clean != null) "Tasks get the ids $clean-1, $clean-2, … Numbers are never used twice." else null,
            error = if (clean == null) "Letters and digits, starting with a letter, e.g. T, B or INT." else null,
        )
        error?.let { Notice(NoticeKind.Error, it) }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A task board's settings: its prefix (only before it issued a number) and the board its tasks' workspaces go to. */
@Composable
fun TaskBoardSettingsDialog(
    board: Board,
    /** The ordinary boards of the canvas. */
    boards: List<Board>,
    canChangePrefix: Boolean,
    error: String?,
    onSave: (prefix: String, workspaceBoard: Board?, primary: Boolean) -> Unit,
    onCancel: () -> Unit,
    /** The canvas's primary task board now, if another one is. */
    otherPrimary: Board? = null,
) {
    val spec = board.tasks ?: return
    var prefix by remember { mutableStateOf(spec.prefix) }
    var target by remember { mutableStateOf(boards.firstOrNull { it.id == spec.workspaceBoard }) }
    var primary by remember { mutableStateOf(spec.primary) }
    val clean = TaskBoardSpec.cleanPrefix(prefix)
    DialogFrame(
        "Task board settings", onCancel, onSubmit = { if (clean != null) onSave(prefix, target, primary) }, width = 480.dp,
        subtitle = board.title,
        footer = {
            QuietButton("Cancel", onCancel)
            PrimaryButton("Save", { onSave(prefix, target, primary) }, enabled = clean != null)
        },
    ) {
        CheckRow(
            primary, { primary = it }, "Primary task board",
            "The canvas's main task list: Claude uses it when no task board is named. One per canvas" +
                (otherPrimary?.let { if (primary) ": “${it.title}” stops being primary." else "; now “${it.title}”." } ?: "."),
        )
        Field(
            prefix, { prefix = it }, "Id prefix", mono = true, enabled = canChangePrefix,
            help = if (canChangePrefix) "Tasks get the ids ${clean ?: "?"}-1, ${clean ?: "?"}-2, …"
            else "It has issued ${spec.prefix} numbers already, so its prefix stays: ids written down elsewhere stay valid.",
            error = if (clean == null) "Letters and digits, starting with a letter." else null,
        )
        Picker(
            "Workspaces go to", listOf<Board?>(null) + boards, target, "Ask each time",
            text = { it?.title ?: "Ask each time" },
            help = "Where Open makes a task's workspace. A task board never holds workspaces.",
        ) { target = it }
        error?.let { Notice(NoticeKind.Error, it) }
    }
}

/** Closes a task as done or parked, with its note; on a closed task it updates the note (the old one is kept). */
@Composable
fun CloseTaskDialog(taskId: String, task: Task, onClose: (TaskState, String) -> Unit, onCancel: () -> Unit) {
    var state by remember { mutableStateOf(if (task.state.closed) task.state else TaskState.Done) }
    var note by remember { mutableStateOf(task.note) }
    val focus = remember { FocusRequester() }
    DialogFrame(
        if (task.state.closed) "Update $taskId" else "Close $taskId", onCancel, width = 560.dp, scrollable = true,
        subtitle = task.title,
        footer = {
            QuietButton("Cancel", onCancel)
            PrimaryButton(if (state == TaskState.Done) "Mark done" else "Park it", { onClose(state, note) })
        },
    ) {
        Segmented(listOf(TaskState.Done, TaskState.Parked), state, { it.label }, { state = it })
        Field(
            note, { note = it }, state.noteLabel, singleLine = false, minLines = 5, fieldModifier = Modifier.focusRequester(focus),
            placeholder = if (state == TaskState.Done) "What was done, what is left, what was decided not to do" else "Reassigned, overtaken by events, dropped by a decision…",
            help = if (task.note.isNotBlank()) "Its current note is kept in its history." else null,
        )
        if (note.isBlank()) {
            Notice(NoticeKind.Warning, "Without a note, a closed task says little in a month: what was done and what was decided not to do is the part worth keeping.")
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/**
 * A task's details: its own fields, its brief (the agent's opening prompt; edited here by hand), its closing note and
 * every earlier one, and where it was worked.
 */
@Composable
fun TaskDialog(
    taskId: String,
    task: Task,
    brief: BriefState,
    onSave: (TaskEdit, brief: String?) -> Unit,
    onCloseTask: () -> Unit,
    onReopen: () -> Unit,
    onCancel: () -> Unit,
) {
    var title by remember { mutableStateOf(task.title) }
    var verdict by remember { mutableStateOf(task.verdict) }
    var links by remember { mutableStateOf(task.links.joinToString("\n")) }
    var assignee by remember { mutableStateOf(task.assignee) }
    var investigated by remember { mutableStateOf(task.investigated) }
    var briefText by remember { mutableStateOf(brief.text.orEmpty()) }
    val canSave = TaskList.cleanTitle(title).isNotEmpty()
    fun save() = onSave(
        TaskEdit(title, verdict, links.lines(), assignee, investigated),
        briefText.takeIf { it != brief.text.orEmpty() },
    )
    DialogFrame(
        taskId, onCancel, width = 680.dp, scrollable = true,
        subtitle = listOfNotNull(
            task.state.label,
            task.origin.source?.let { "from $it" + (task.origin.ref?.let { r -> " ($r)" } ?: "") },
            "added ${date(task.added)}",
            task.closedAt?.let { "closed ${date(it)}" },
        ).joinToString(" · "),
        footer = {
            if (task.state.closed) QuietButton("Reopen", onReopen)
            QuietButton(if (task.state.closed) "Update note…" else "Close task…", onCloseTask)
            QuietButton("Cancel", onCancel)
            PrimaryButton("Save", { save() }, enabled = canSave)
        },
    ) {
        Field(title, { title = it }, "Task", error = if (canSave) null else "A task needs a title.")
        Field(
            verdict, { verdict = it }, "Verdict",
            placeholder = "One line: what the investigation concluded",
            help = "Leave it empty when nobody concluded anything: an honest empty is better than a guess.",
        )
        Field(links, { links = it }, "Links", singleLine = false, minLines = 2, mono = true, placeholder = "One per line: Jira, GitHub, Slack…")
        Row(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.CenterVertically) {
            Segmented(Assignee.entries, assignee, { it.label }, { assignee = it })
            CheckRow(investigated, { investigated = it }, "Investigated")
        }
        if (task.state.closed || task.noteHistory.isNotEmpty()) {
            SectionHeader("Closing note")
            if (task.state.closed) BodyText(task.note.ifBlank { "(closed without a note)" }, color = if (task.note.isBlank()) AerieColors.textMuted else AerieColors.text)
            task.noteHistory.reversed().forEach { past ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HelpText("Earlier: ${past.state.label}" + (past.at?.let { " · ${date(it)}" } ?: ""))
                    BodyText(past.note.ifBlank { "(no note)" }, color = AerieColors.textMuted)
                }
            }
        }
        SectionHeader(
            "Brief",
            "The agent's opening prompt when the task is opened in a new workspace. Not given again when it resumes.",
        )
        if (brief.exists && brief.editedByHand) Notice(NoticeKind.Info, "Edited by hand: tools will not write over it without asking.")
        Field(briefText, { briefText = it }, null, singleLine = false, minLines = 8, mono = true, placeholder = "No brief yet. Write one, or let an agent write it (set_task_brief).")
        HelpText(brief.path)
        if (task.workedUnder.isNotEmpty()) {
            SectionHeader("Worked under")
            BodyText(task.workedUnder.joinToString(", "), color = AerieColors.textMuted)
        }
    }
}

/** One step of opening a task in its workspace that needs the user (see `OpenTask.Result`). */
sealed interface OpenStep {
    /** A name for the new workspace (proposed), and the board it goes to. [error]: why the last try was refused. */
    data class Name(val proposal: String, val error: String? = null) : OpenStep
    data class Candidates(val workspaces: List<Workspace>) : OpenStep
    data class Folder(val slug: String, val path: String) : OpenStep
    data class Message(val text: String, val kind: NoticeKind, val workspace: app.aerie.shared.kernel.TerminalId? = null) : OpenStep
}

/** Asks what opening a task needs: a confirmed name and board, a choice between look-alikes, adopting a folder. */
@Composable
fun OpenTaskDialog(
    taskId: String,
    task: Task,
    step: OpenStep,
    boards: List<Board>,
    defaultBoard: Board?,
    busy: Boolean,
    onCreate: (slug: String, board: Board, remember: Boolean) -> Unit,
    onLink: (Workspace) -> Unit,
    onMakeNew: () -> Unit,
    onAdopt: (slug: String, board: Board) -> Unit,
    onShowWorkspace: (app.aerie.shared.kernel.TerminalId) -> Unit,
    onCancel: () -> Unit,
) {
    var board by remember { mutableStateOf(defaultBoard ?: boards.firstOrNull()) }
    when (step) {
        is OpenStep.Name -> {
            var slug by remember(step.proposal) { mutableStateOf(step.proposal) }
            var keep by remember { mutableStateOf(defaultBoard == null) }
            val clean = WorkspaceNaming.slug(slug)
            val ok = slug.isNotBlank() && board != null && !busy
            DialogFrame(
                "Open $taskId", onCancel, onSubmit = { if (ok) onCreate(slug, board!!, keep) }, width = 520.dp,
                subtitle = task.title,
                footer = {
                    QuietButton("Cancel", onCancel)
                    PrimaryButton(if (busy) "Making it…" else "Make workspace", { onCreate(slug, board!!, keep) }, enabled = ok)
                },
            ) {
                Field(
                    slug, { slug = it }, "Workspace name", mono = true,
                    help = "Becomes its branch and folder ($clean) and is pushed: it never changes later. Made from the Jira key or the topic; check it.",
                    error = step.error,
                )
                if (boards.isEmpty()) {
                    Notice(NoticeKind.Warning, "There is no ordinary board for the workspace: create one first.")
                } else {
                    Picker("Board", boards, board, "Choose a board", text = { it.title }) { board = it }
                    if (defaultBoard == null) CheckRow(keep, { keep = it }, "Always use this board for this task board's workspaces")
                }
                HelpText("The agent starts with the task's brief (or its title and links when it has none).")
            }
        }
        is OpenStep.Candidates -> DialogFrame(
            "Is one of these $taskId's workspace?", onCancel, width = 560.dp,
            subtitle = "They look like it (its id or Jira key in their name) but are not linked to it.",
            footer = {
                QuietButton("Cancel", onCancel)
                SecondaryButton("None: make a new one", onMakeNew)
            },
        ) {
            step.workspaces.forEach { w ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Column(Modifier.weight(1f)) {
                        BodyText(w.title)
                        w.code?.let { HelpText(it.branch.ifBlank { it.worktreePath }) }
                    }
                    PrimaryButton("Link it", { onLink(w) })
                }
            }
        }
        is OpenStep.Folder -> DialogFrame(
            "A folder named ${step.slug} exists", onCancel, width = 540.dp,
            subtitle = "It is in the project's workspaces folder but not on the canvas.",
            footer = {
                QuietButton("Cancel", onCancel)
                PrimaryButton("Import it", { board?.let { onAdopt(step.slug, it) } }, enabled = board != null && !busy)
            },
        ) {
            HelpText(step.path)
            Picker("Board", boards, board, "Choose a board", text = { it.title }) { board = it }
            BodyText("Importing it makes it $taskId's workspace; nothing in the folder changes.", color = AerieColors.textMuted)
        }
        is OpenStep.Message -> DialogFrame(
            "Open $taskId", onCancel, onSubmit = onCancel, width = 500.dp,
            footer = {
                step.workspace?.let { id -> SecondaryButton("Show it", { onShowWorkspace(id) }) }
                PrimaryButton("Close", onCancel)
            },
        ) { Notice(step.kind, step.text) }
    }
}

private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy").withZone(ZoneId.systemDefault())

private fun date(millis: Long): String = DATE.format(Instant.ofEpochMilli(millis))
