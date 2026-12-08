package app.aerie.ui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.aerie.app.AerieServices
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.SnapGuide
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.tasks.application.OpenTask
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import app.aerie.ui.common.NoticeKind

/** What opening a task asks the use case for, after the user answered a step. */
data class OpenRequest(
    val slug: String? = null,
    val workspaceBoard: BoardId? = null,
    val adopt: Boolean = false,
    val ignoreCandidates: Boolean = false,
)

/** The task board dialog that is open, if any. */
sealed interface TaskUi {
    data class NewBoard(val at: WorldPoint, val error: String? = null) : TaskUi
    data class Settings(val board: BoardId, val error: String? = null) : TaskUi
    data class Close(val board: BoardId, val number: Int) : TaskUi
    data class Details(val board: BoardId, val number: Int) : TaskUi

    /** Opening a task: [step] null while it runs without needing the user. */
    data class Open(val board: BoardId, val number: Int, val step: OpenStep?, val busy: Boolean = false, val request: OpenRequest = OpenRequest()) : TaskUi
}

/** Runs [block], turning a refused change (`TaskException`) into its message; null when it went through. */
inline fun tryTask(block: () -> Unit): String? = try {
    block()
    null
} catch (e: TaskException) {
    e.message ?: "That did not work."
}

/** A task board's callbacks, mapped to the task use cases. */
fun taskBoardActions(
    services: AerieServices,
    project: ProjectId,
    board: Board,
    @Suppress("UNUSED_PARAMETER") statuses: Map<TerminalId, StatusInfo>,
    snapThreshold: Float,
    onGuides: (List<SnapGuide>) -> Unit,
    onRenamed: () -> Unit,
    onDeleteBoard: () -> Unit,
    onMenu: () -> Unit,
    onDialog: (TaskUi) -> Unit,
    onOpen: (Task) -> Unit,
    onShowWorkspace: (TerminalId) -> Unit,
): TaskBoardActions {
    val id = board.id
    return TaskBoardActions(
        onDragTo = { origin -> onGuides(services.moveBoard.dragTo(id, origin, snapThreshold, project = project)) },
        onResize = { start, edges, dx, dy -> onGuides(services.resizeBoard.drag(id, start, edges, dx, dy, snapThreshold, project = project)) },
        onGestureEnd = { onGuides(emptyList()) },
        onFront = { services.moveBoard.bringToFront(id, project = project) },
        onRename = { services.renameBoard(id, it, project = project); onRenamed() },
        onDelete = onDeleteBoard,
        onContextMenu = onMenu,
        onSettings = { onDialog(TaskUi.Settings(id)) },
        onAddTask = { title -> tryTask { services.addTask(id, title, project = project) } },
        onAddText = { tryTask { services.editTaskText.add(id, "", project = project) } },
        onEditText = { block, text -> tryTask { services.editTaskText.change(id, block, text, project = project) } },
        onRemoveText = { block -> tryTask { services.editTaskText.remove(id, block, project = project) } },
        onOpenTask = onOpen,
        onCloseTask = { onDialog(TaskUi.Close(id, it.number)) },
        onReopenTask = { t -> tryTask { services.reopenTask(id, t.number, project = project) } },
        onDetails = { onDialog(TaskUi.Details(id, it.number)) },
        onDeleteTask = { t -> tryTask { services.deleteTask(id, t.number, project = project) } },
        onShowWorkspace = onShowWorkspace,
        onMoveBlock = { key, index -> tryTask { services.moveTaskBlock(id, key, index, project = project) } },
    )
}

/** Maps what opening a task came to onto the next dialog step, or null when there is nothing more to ask. */
fun openStepOf(
    result: OpenTask.Result,
    request: OpenRequest,
    onOpenTerminal: (TerminalId) -> Unit,
    onShowWorkspace: (TerminalId) -> Unit,
    /** No workspace yet: New workspace with the task (and this name proposed), as a note's task starts one. */
    onStartTask: (String?) -> Unit,
): OpenStep? =
    when (result) {
        is OpenTask.Result.NeedsName -> { onStartTask(result.proposal); null }
        OpenTask.Result.NeedsBoard -> { onStartTask(request.slug); null }
        is OpenTask.Result.Live -> { onOpenTerminal(result.workspace); null }
        is OpenTask.Result.Resumed -> { onOpenTerminal(result.workspace); null }
        is OpenTask.Result.Created -> { onShowWorkspace(result.workspace); null }
        is OpenTask.Result.NotReady -> OpenStep.Message("“${result.title}” was not opened: ${result.why}.", NoticeKind.Warning, result.workspace)
        is OpenTask.Result.Candidates -> OpenStep.Candidates(result.workspaces)
        is OpenTask.Result.FolderFound -> OpenStep.Folder(result.slug, result.path)
        is OpenTask.Result.SlugTaken -> OpenStep.Name(result.slug, "Taken: ${result.why}. Choose another name.")
        is OpenTask.Result.Failed -> OpenStep.Message(result.reason, NoticeKind.Error)
    }

/** The open task board dialog over the canvas. [onOpenRequest] runs `OpenTask` (off the UI thread) for [TaskUi.Open]. */
@Composable
fun TaskBoardDialogs(
    services: AerieServices,
    project: ProjectId,
    canvas: Canvas,
    ui: TaskUi,
    onUi: (TaskUi?) -> Unit,
    onOpenRequest: (BoardId, Int, OpenRequest) -> Unit,
    onShowWorkspace: (TerminalId) -> Unit,
    onNewBoard: (BoardId) -> Unit,
) {
    val ordinaryBoards = canvas.boards.filter { !it.isTaskBoard }
    when (ui) {
        is TaskUi.NewBoard -> NewTaskBoardDialog(
            ui.error,
            onCreate = { title, prefix ->
                try {
                    onNewBoard(services.createTaskBoard(title, prefix, ui.at, project))
                    onUi(null)
                } catch (e: TaskException) {
                    onUi(ui.copy(error = e.message))
                }
            },
            onCancel = { onUi(null) },
        )
        is TaskUi.Settings -> {
            val board = canvas.board(ui.board) ?: return onUi(null)
            val tasks by services.taskStores.flow(project, board.id).collectAsState()
            TaskBoardSettingsDialog(
                board, ordinaryBoards, canChangePrefix = !tasks.hasIssued, error = ui.error,
                onSave = { prefix, target, primary ->
                    val error = tryTask {
                        services.changeTaskBoard(board.id, prefix, target?.id, clearWorkspaceBoard = target == null, project = project)
                        if (primary != board.tasks?.primary) services.setPrimaryTaskBoard(board.id, primary, project)
                    }
                    onUi(error?.let { ui.copy(error = it) })
                },
                onCancel = { onUi(null) },
                otherPrimary = canvas.primaryTaskBoard?.takeIf { it.id != board.id },
            )
        }
        is TaskUi.Close -> {
            val board = canvas.board(ui.board) ?: return onUi(null)
            val tasks by services.taskStores.flow(project, board.id).collectAsState()
            val task = tasks.task(ui.number) ?: return onUi(null)
            CloseTaskDialog(
                task.id(board.tasks!!.prefix), task,
                onClose = { state, note ->
                    tryTask { services.closeTask(board.id, task.number, state, note, project) }
                    onUi(null)
                },
                onCancel = { onUi(null) },
            )
        }
        is TaskUi.Details -> {
            val board = canvas.board(ui.board) ?: return onUi(null)
            val tasks by services.taskStores.flow(project, board.id).collectAsState()
            val task = tasks.task(ui.number) ?: return onUi(null)
            val brief = services.setTaskBrief.state(board.id, task.number, project)
            TaskDialog(
                task.id(board.tasks!!.prefix), task, brief,
                onSave = { edit, briefText ->
                    tryTask {
                        services.editTask(board.id, task.number, edit, project = project)
                        if (briefText != null) services.setTaskBrief(board.id, task.number, briefText, byHand = true, project = project)
                    }
                    onUi(null)
                },
                onCloseTask = { onUi(TaskUi.Close(board.id, task.number)) },
                onReopen = { tryTask { services.reopenTask(board.id, task.number, project) }; onUi(null) },
                onCancel = { onUi(null) },
            )
        }
        is TaskUi.Open -> {
            val step = ui.step ?: return // still running
            val board = canvas.board(ui.board) ?: return onUi(null)
            val tasks by services.taskStores.flow(project, board.id).collectAsState()
            val task = tasks.task(ui.number) ?: return onUi(null)
            val spec = board.tasks!!
            OpenTaskDialog(
                task.id(spec.prefix), task, step, ordinaryBoards,
                defaultBoard = ordinaryBoards.firstOrNull { it.id == spec.workspaceBoard },
                busy = ui.busy,
                onCreate = { slug, target, keep ->
                    if (keep && spec.workspaceBoard == null) tryTask { services.changeTaskBoard(board.id, workspaceBoard = target.id, project = project) }
                    onOpenRequest(board.id, task.number, ui.request.copy(slug = slug, workspaceBoard = target.id, ignoreCandidates = true))
                },
                onLink = { w ->
                    tryTask { services.linkTaskWorkspace(board.id, task.number, w.id, project) }
                    onUi(null)
                    onOpenRequest(board.id, task.number, OpenRequest())
                },
                onMakeNew = { onOpenRequest(board.id, task.number, ui.request.copy(ignoreCandidates = true)) },
                onAdopt = { slug, target -> onOpenRequest(board.id, task.number, ui.request.copy(slug = slug, workspaceBoard = target.id, adopt = true, ignoreCandidates = true)) },
                onShowWorkspace = { onUi(null); onShowWorkspace(it) },
                onCancel = { onUi(null) },
            )
        }
    }
}
