package app.tasker.automation.application

import app.tasker.canvas.application.AddWorkspace
import app.tasker.canvas.application.ArrangeBoard
import app.tasker.canvas.application.Canvases
import app.tasker.canvas.application.CreateBoard
import app.tasker.canvas.application.MoveWorkspace
import app.tasker.canvas.application.RemoveBoard
import app.tasker.canvas.application.RemoveWorkspace
import app.tasker.canvas.application.RenameBoard
import app.tasker.canvas.application.RenameWorkspace
import app.tasker.canvas.application.StyleBoardItems
import app.tasker.canvas.domain.Tint
import app.tasker.canvas.domain.Board
import app.tasker.canvas.domain.BoardLayout
import app.tasker.canvas.domain.Workspace
import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SendInput
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.StartSession
import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import kotlinx.coroutines.flow.StateFlow

/** A request the automation API cannot carry out; the message is shown to the caller (e.g. Claude). */
class AutomationException(message: String) : RuntimeException(message)

/**
 * Application service that lets an outside caller (Claude via MCP, scripts) do everything a user can do.
 * It only orchestrates existing use cases; it adds no rules of its own. Boards and terminals can be
 * referred to by id or by title ("Implementing", "group a").
 */
class TaskerAutomation(
    private val canvases: Canvases,
    private val createBoard: CreateBoard,
    private val renameBoard: RenameBoard,
    private val removeBoard: RemoveBoard,
    private val arrangeBoard: ArrangeBoard,
    private val styleItems: StyleBoardItems,
    private val addWorkspace: AddWorkspace,
    private val moveWorkspace: MoveWorkspace,
    private val renameWorkspace: RenameWorkspace,
    private val removeWorkspace: RemoveWorkspace,
    private val sessions: SessionRegistry,
    private val startSession: StartSession,
    private val sendInput: SendInput,
    private val statuses: StateFlow<Map<TerminalId, StatusInfo>>,
    private val clock: Clock,
) {
    // ----------------------------------------------------------------- queries

    fun canvas(): Map<String, Any?> = mapOf(
        "areas" to canvases.active.canvas.value.boards.map { boardView(it) },
    )

    fun readTerminal(terminalRef: String, lines: Int = 40): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        val screen = sessions[workspace.id]?.screen?.value?.lines?.map { it.text.trimEnd() }.orEmpty()
            .dropLastWhile { it.isBlank() }
            .takeLast(lines.coerceIn(1, 500))
        return terminalView(workspace) + ("screen" to screen.joinToString("\n"))
    }

    // ----------------------------------------------------------------- boards

    fun createBoard(title: String, x: Float? = null, y: Float? = null, autoArrange: Boolean = true): Map<String, Any?> {
        val at = if (x != null && y != null) WorldPoint(x, y) else nextFreeBoardSpot()
        val id = createBoard.invoke(at, title)
        if (!autoArrange) arrangeBoard.setAutoArrange(id, false)
        return boardView(canvases.active.canvas.value.board(id)!!)
    }

    fun renameBoard(boardRef: String, title: String): Map<String, Any?> {
        val board = resolveBoard(boardRef)
        renameBoard.invoke(board.id, title)
        return boardView(canvases.active.canvas.value.board(board.id)!!)
    }

    fun deleteBoard(boardRef: String): Map<String, Any?> {
        val board = resolveBoard(boardRef)
        removeBoard.invoke(board.id)
        return mapOf("deleted" to board.title, "closedTerminals" to board.workspaces.map { it.title })
    }

    fun arrangeBoard(boardRef: String, autoArrange: Boolean?): Map<String, Any?> {
        val board = resolveBoard(boardRef)
        if (autoArrange == null) arrangeBoard.now(board.id) else arrangeBoard.setAutoArrange(board.id, autoArrange)
        return boardView(canvases.active.canvas.value.board(board.id)!!)
    }

    // ----------------------------------------------------------------- terminals

    fun addWorkspace(
        boardRef: String,
        title: String?,
        command: String,
        workingDirectory: String?,
        environment: Map<String, String>,
    ): Map<String, Any?> {
        val board = resolveBoard(boardRef)
        val name = title?.takeIf { it.isNotBlank() } ?: command.trim().substringBefore(' ').ifBlank { "Shell" }
        val id = addWorkspace.invoke(
            AddWorkspace.Input(
                boardId = board.id,
                title = name,
                command = command,
                workingDirectory = workingDirectory?.takeIf { it.isNotBlank() } ?: board.defaultWorkingDirectory,
                environment = environment,
            ),
        ) ?: throw AutomationException("Could not add a terminal to '${board.title}'")
        return terminalView(canvases.active.canvas.value.findWorkspace(id)!!.second)
    }

    /**
     * Types [text] into a terminal, then presses Enter if [pressEnter], then sends [keys] in order.
     * Enter goes in separately after a short pause so TUIs (Claude Code) treat it as a key, not pasted text.
     */
    fun sendInput(terminalRef: String, text: String, pressEnter: Boolean, keys: List<String>): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        requireRunning(workspace)
        if (text.isNotEmpty()) sendInput.invoke(workspace.id, text)
        if (pressEnter) {
            if (text.isNotEmpty()) Thread.sleep(150)
            sendInput.invoke(workspace.id, "\r")
        }
        keys.forEach { key ->
            val bytes = KEYS[key.trim().lowercase()] ?: throw AutomationException(
                "Unknown key '$key'. Known keys: ${KEYS.keys.joinToString()}",
            )
            Thread.sleep(60)
            sendInput.invoke(workspace.id, bytes)
        }
        return mapOf("sent" to true, "terminal" to workspace.title)
    }

    fun moveWorkspace(terminalRef: String, toBoardRef: String): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        val target = resolveBoard(toBoardRef)
        // Drop at the end of the target: below its last workspace.
        val bottom = target.workspaces.maxOfOrNull { it.position.y + it.displaySize.height } ?: Board.CONTENT_TOP
        moveWorkspace.invoke(workspace.id, WorldPoint(target.bounds.x + Board.PADDING, target.bounds.y + bottom + Board.PADDING), workspace.displaySize)
        val (board, moved) = canvases.active.canvas.value.findWorkspace(workspace.id)!!
        return terminalView(moved) + ("area" to board.title)
    }

    /** Colours a canvas (board) or a workspace (terminal). [target] is tried as a board first, then as a terminal. */
    fun setColor(target: String, color: String?): Map<String, Any?> {
        val tint = parseTint(color)
        val board = runCatching { resolveBoard(target) }.getOrNull()
        if (board != null) {
            styleItems.tintBoard(board.id, tint)
            return boardView(canvases.active.canvas.value.board(board.id)!!)
        }
        val (_, workspace) = resolveWorkspace(target)
        styleItems.tintWorkspace(workspace.id, tint)
        return terminalView(canvases.active.canvas.value.findWorkspace(workspace.id)!!.second)
    }

    fun setCollapsed(terminalRef: String, collapsed: Boolean): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        styleItems.setCollapsed(workspace.id, collapsed)
        return terminalView(canvases.active.canvas.value.findWorkspace(workspace.id)!!.second)
    }

    private fun parseTint(color: String?): Tint? {
        if (color.isNullOrBlank() || color.equals("none", true) || color.equals("default", true)) return null
        return Tint.entries.firstOrNull { it.name.equals(color.trim(), ignoreCase = true) }
            ?: throw AutomationException("Unknown colour '$color'. Use one of: ${Tint.entries.joinToString { it.name.lowercase() }}, none")
    }

    fun renameWorkspace(terminalRef: String, title: String): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        renameWorkspace.invoke(workspace.id, title)
        return terminalView(canvases.active.canvas.value.findWorkspace(workspace.id)!!.second)
    }

    fun closeTerminal(terminalRef: String): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        removeWorkspace.invoke(workspace.id)
        return mapOf("closed" to workspace.title)
    }

    fun restartTerminal(terminalRef: String): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        if (!workspace.canRun) throw AutomationException("'${workspace.title}' cannot start yet: its worktree is ${setupName(workspace.setup)}.")
        startSession(workspace.id, workspace.config.command, workspace.config.workingDirectory, workspace.config.environment)
        return terminalView(workspace)
    }

    /**
     * Blocks until the terminal reaches one of [until] (and, if given, its screen contains [screenContains]),
     * or [timeoutSeconds] pass. Lets Claude orchestrate: start a job, wait for Needs input or Idle, read, answer.
     */
    fun waitForTerminal(terminalRef: String, until: Set<SessionStatus>, screenContains: String?, timeoutSeconds: Int): Map<String, Any?> {
        val (_, workspace) = resolveWorkspace(terminalRef)
        val deadline = clock.nowMillis() + timeoutSeconds.coerceIn(1, 600) * 1000L
        while (true) {
            val status = statuses.value[workspace.id]?.status
            val screenOk = screenContains.isNullOrEmpty() ||
                sessions[workspace.id]?.screen?.value?.lines?.any { it.text.contains(screenContains, ignoreCase = true) } == true
            if (status != null && status in until && screenOk) return readTerminal(workspace.id.value, 30) + ("timedOut" to false)
            if (clock.nowMillis() > deadline) return readTerminal(workspace.id.value, 30) + ("timedOut" to true)
            Thread.sleep(250)
        }
    }

    // ----------------------------------------------------------------- lookup

    fun resolveBoard(ref: String): Board {
        val boards = canvases.active.canvas.value.boards
        val r = ref.trim()
        boards.firstOrNull { it.id.value == r }?.let { return it }
        val exact = boards.filter { it.title.equals(r, ignoreCase = true) }
        if (exact.size == 1) return exact.single()
        val partial = boards.filter { it.title.contains(r, ignoreCase = true) }
        if (partial.size == 1) return partial.single()
        throw AutomationException(
            (if (exact.size + partial.size > 1) "Several areas match '$ref'" else "No area matches '$ref'") +
                ". Areas: " + boards.joinToString { "'${it.title}' (${it.id.value})" }.ifEmpty { "none yet" },
        )
    }

    fun resolveWorkspace(ref: String): Pair<Board, Workspace> {
        val canvas = canvases.active.canvas.value
        val r = ref.trim()
        canvas.findWorkspace(TerminalId(r))?.let { return it }
        val all = canvas.boards.flatMap { a -> a.workspaces.map { a to it } }
        val exact = all.filter { it.second.title.equals(r, ignoreCase = true) }
        if (exact.size == 1) return exact.single()
        val partial = all.filter { it.second.title.contains(r, ignoreCase = true) }
        if (partial.size == 1) return partial.single()
        throw AutomationException(
            (if (exact.size + partial.size > 1) "Several terminals match '$ref'; use its id" else "No terminal matches '$ref'") +
                ". Terminals: " + all.joinToString { "'${it.second.title}' in '${it.first.title}' (${it.second.id.value})" }.ifEmpty { "none yet" },
        )
    }

    // ----------------------------------------------------------------- views

    private fun boardView(board: Board): Map<String, Any?> = mapOf(
        "id" to board.id.value,
        "title" to board.title,
        "autoArrange" to (board.layout == BoardLayout.Grid),
        "color" to board.tint?.name?.lowercase(),
        "terminals" to board.workspaces.map { terminalView(it) },
    )

    private fun terminalView(workspace: Workspace): Map<String, Any?> {
        val status = statuses.value[workspace.id]
        return mapOf(
            "id" to workspace.id.value,
            "title" to workspace.title,
            "status" to (status?.status?.name ?: "Starting"),
            "exitCode" to status?.exitCode,
            "command" to workspace.config.command,
            "workingDirectory" to workspace.config.workingDirectory,
            "color" to workspace.tint?.name?.lowercase(),
            "collapsed" to workspace.collapsed,
            "branch" to workspace.code?.branch,
            "baseBranch" to workspace.code?.baseBranch,
            "setup" to setupName(workspace.setup),
        )
    }

    private fun setupName(setup: WorkspaceSetup): String = when (setup) {
        WorkspaceSetup.Preparing -> "preparing"
        WorkspaceSetup.Ready -> "ready"
        WorkspaceSetup.Missing -> "missing"
        is WorkspaceSetup.Failed -> "failed (${setup.reason})"
    }

    private fun requireRunning(workspace: Workspace) {
        val status = statuses.value[workspace.id]?.status
        if (status == SessionStatus.Exited || status == SessionStatus.Error || sessions[workspace.id] == null) {
            throw AutomationException("'${workspace.title}' is not running (status ${status?.name ?: "unknown"}). Use restart_terminal first.")
        }
    }

    private fun nextFreeBoardSpot(): WorldPoint {
        val boards = canvases.active.canvas.value.boards
        if (boards.isEmpty()) {
            val v = canvases.active.canvas.value.viewport
            return v.toWorld(40f, 80f)
        }
        return WorldPoint(boards.maxOf { it.bounds.x + it.bounds.width } + 48f, boards.minOf { it.bounds.y })
    }

    companion object {
        val KEYS: Map<String, String> = linkedMapOf(
            "enter" to "\r", "escape" to "\u001b", "tab" to "\t", "shift+tab" to "\u001b[Z", "backspace" to "\u007f",
            "up" to "\u001b[A", "down" to "\u001b[B", "right" to "\u001b[C", "left" to "\u001b[D", "space" to " ",
            "ctrl+c" to "\u0003", "ctrl+d" to "\u0004", "ctrl+z" to "\u001a", "ctrl+l" to "\u000c",
        )
    }
}
