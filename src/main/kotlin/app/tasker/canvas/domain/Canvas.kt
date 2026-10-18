package app.tasker.canvas.domain

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize

/** How a workspace's session is launched; owned by the canvas so it survives restarts. */
data class TerminalConfig(
    val command: String,
    val workingDirectory: String,
    val environment: Map<String, String> = emptyMap(),
    /**
     * Run instead of [command] on the terminal's first start only, e.g. `claude 'fix the bug'` with the workspace's
     * task. Restarts and relaunches run [command], so an agent does not start its task over.
     */
    val firstCommand: String? = null,
) {
    fun commandFor(firstStart: Boolean): String = if (firstStart) firstCommand ?: command else command
}

/**
 * One task: exactly one terminal, optionally in its own git worktree ([code]). [position] is relative to its
 * board's top-left corner. A workspace and its terminal session share the id.
 */
data class Workspace(
    val id: TerminalId,
    val title: String,
    val position: WorldPoint,
    val size: WorldSize,
    val config: TerminalConfig,
    val tint: Tint? = null,
    /** Collapsed workspaces show only their title bar, like a closed folder. */
    val collapsed: Boolean = false,
    /** Null for a plain workspace that runs in a folder without its own worktree. */
    val code: WorkspaceCode? = null,
    val setup: WorkspaceSetup = WorkspaceSetup.Ready,
) {
    /** The size the workspace takes on the canvas right now. */
    val displaySize: WorldSize get() = if (collapsed) WorldSize(size.width, COLLAPSED_HEIGHT) else size

    /** Whether its terminal may be started (the code is in place). */
    val canRun: Boolean get() = setup == WorkspaceSetup.Ready

    companion object {
        const val COLLAPSED_HEIGHT = 36f
    }
}

/** How workspaces are placed in a board: anywhere (Free) or kept in tidy rows automatically (Grid). */
enum class BoardLayout { Free, Grid }

/** A titled box on the canvas, like a column on a Jira canvas. */
data class Board(
    val id: BoardId,
    val title: String,
    val bounds: WorldRect,
    val workspaces: List<Workspace> = emptyList(),
    val defaultWorkingDirectory: String = "~",
    val layout: BoardLayout = BoardLayout.Grid,
    val tint: Tint? = null,
) {
    /** A workspace's rectangle in canvas coordinates. */
    fun worldRectOf(workspace: Workspace) =
        WorldRect(bounds.x + workspace.position.x, bounds.y + workspace.position.y, workspace.displaySize.width, workspace.displaySize.height)

    /** Smallest size this board can take without cutting through its workspaces. */
    internal val minimumSize: WorldSize
        get() = WorldSize(
            maxOf(MIN_SIZE.width, (workspaces.maxOfOrNull { it.size.width } ?: 0f) + 2 * PADDING),
            MIN_SIZE.height,
        )

    /** Keeps a workspace inside the board's body (below the header). */
    internal fun clampWorkspacePosition(position: WorldPoint, size: WorldSize): WorldPoint = WorldPoint(
        x = position.x.coerceIn(PADDING, (bounds.width - size.width - PADDING).coerceAtLeast(PADDING)),
        y = position.y.coerceIn(CONTENT_TOP, (bounds.height - size.height - PADDING).coerceAtLeast(CONTENT_TOP)),
    )

    /** Next free slot for a new workspace, filling rows left to right. */
    internal fun nextWorkspaceSlot(size: WorldSize): WorldPoint {
        val perRow = ((bounds.width - PADDING) / (size.width + PADDING)).toInt().coerceAtLeast(1)
        val index = workspaces.size
        return WorldPoint(
            x = PADDING + (index % perRow) * (size.width + PADDING),
            y = CONTENT_TOP + (index / perRow) * (size.height + PADDING),
        )
    }

    private fun columns(cellWidth: Float) = ((bounds.width - PADDING) / (cellWidth + PADDING)).toInt().coerceAtLeast(1)

    /**
     * Lays [order] out in rows, left to right, as many per row as the board's width allows. Each row is as tall
     * as its tallest workspace, so collapsed workspaces take little room. The board grows if needed (never below [minHeight]).
     */
    internal fun arranged(order: List<Workspace> = readingOrder(), minHeight: Float = bounds.height): Board {
        if (order.isEmpty()) {
            return copy(workspaces = order, bounds = bounds.resizedTo(WorldSize(bounds.width, maxOf(minHeight, MIN_SIZE.height))))
        }
        val columnWidth = order.maxOf { it.size.width }
        val cols = columns(columnWidth)
        val placed = ArrayList<Workspace>(order.size)
        var y = CONTENT_TOP
        for (row in order.chunked(cols)) {
            row.forEachIndexed { i, workspace ->
                placed += workspace.copy(position = WorldPoint(PADDING + i * (columnWidth + PADDING), y))
            }
            y += row.maxOf { it.displaySize.height } + PADDING
        }
        val width = maxOf(bounds.width, columnWidth + 2 * PADDING)
        return copy(workspaces = placed, bounds = bounds.resizedTo(WorldSize(width, maxOf(minHeight, y, MIN_SIZE.height))))
    }

    /** Workspaces top-to-bottom, then left-to-right, the order a person reads them. */
    internal fun readingOrder(): List<Workspace> =
        workspaces.sortedWith(compareBy({ (it.position.y / ROW_TOLERANCE).toInt() }, { it.position.x }))

    /** Which slot (index into [others], arranged as a grid) a workspace dropped with its top-left at [relative] takes. */
    internal fun gridIndexAt(relative: WorldPoint, workspaceHeight: Float, others: List<Workspace>): Int {
        if (others.isEmpty()) return 0
        val columnWidth = others.maxOf { it.size.width }
        val cols = columns(columnWidth)
        val col = ((relative.x - PADDING) / (columnWidth + PADDING) + 0.5f).toInt().coerceIn(0, cols - 1)
        // Find the row whose band contains the dropped workspace's middle.
        val middle = relative.y + minOf(workspaceHeight, 120f) / 2f
        var rowTop = CONTENT_TOP
        var row = 0
        for (r in others.chunked(cols)) {
            val bottom = rowTop + r.maxOf { it.displaySize.height } + PADDING
            if (middle < bottom) break
            rowTop = bottom
            row++
        }
        return (row * cols + col).coerceIn(0, others.size)
    }

    /** Re-applies the grid after a change, if this board keeps itself arranged. */
    internal fun tidy(): Board = if (layout == BoardLayout.Grid) arranged() else this

    companion object {
        const val HEADER_HEIGHT = 52f
        const val PADDING = 16f
        /** Where the first row of workspaces starts (just under the header). */
        const val CONTENT_TOP = HEADER_HEIGHT + 12f
        private const val ROW_TOLERANCE = 40f
        val DEFAULT_SIZE = WorldSize(960f, 640f)
        val MIN_SIZE = WorldSize(320f, 220f)
    }
}

data class Viewport(val panX: Float = 0f, val panY: Float = 0f, val zoom: Float = 1f) {
    fun toWorld(screenX: Float, screenY: Float) = WorldPoint((screenX - panX) / zoom, (screenY - panY) / zoom)

    /** Zooms around a fixed screen point (the cursor). */
    fun zoomedAt(screenX: Float, screenY: Float, factor: Float): Viewport {
        val newZoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val world = toWorld(screenX, screenY)
        return Viewport(screenX - world.x * newZoom, screenY - world.y * newZoom, newZoom)
    }

    fun pannedBy(dx: Float, dy: Float) = copy(panX = panX + dx, panY = panY + dy)

    companion object {
        const val MIN_ZOOM = 0.1f
        const val MAX_ZOOM = 4f
    }
}

/** The result of a change to the canvas: the new state plus what happened. */
data class CanvasChange(val canvas: Canvas, val events: List<CanvasEvent>) {
    companion object {
        fun none(canvas: Canvas) = CanvasChange(canvas, emptyList())
    }
}

/**
 * Aggregate root. Every change goes through a method here so the invariants hold:
 * titles are never blank, a workspace belongs to exactly one board and stays inside it, boards and notes keep a
 * minimum size, and a checklist item is only linked to a workspace that is on the canvas.
 */
data class Canvas(
    val boards: List<Board> = emptyList(),
    val viewport: Viewport = Viewport(),
    /** Sticky notes, back to front. */
    val notes: List<Note> = emptyList(),
) {

    fun board(id: BoardId): Board? = boards.firstOrNull { it.id == id }

    fun findWorkspace(id: TerminalId): Pair<Board, Workspace>? =
        boards.firstNotNullOfOrNull { board -> board.workspaces.firstOrNull { it.id == id }?.let { board to it } }

    val allWorkspaces: List<Workspace> get() = boards.flatMap { it.workspaces }

    /** The board under a canvas point, ignoring [except]. Later boards are drawn on top, so they win. */
    fun boardAt(point: WorldPoint, except: BoardId? = null): Board? =
        boards.lastOrNull { it.id != except && point in it.bounds }

    fun createBoard(id: BoardId, title: String, at: WorldPoint, size: WorldSize = Board.DEFAULT_SIZE): CanvasChange {
        val board = Board(id, cleanTitle(title, "New board"), WorldRect(at.x, at.y, size.width, size.height))
        return CanvasChange(copy(boards = boards + board), listOf(CanvasEvent.BoardCreated(id)))
    }

    /** Where a board created without a click position goes: right of all others, level with the topmost. */
    fun freeSpotForBoard(): WorldPoint {
        if (boards.isEmpty()) return WorldPoint(0f, 0f)
        return WorldPoint(boards.maxOf { it.bounds.x + it.bounds.width } + BOARD_GAP, boards.minOf { it.bounds.y })
    }

    fun renameBoard(id: BoardId, title: String): CanvasChange =
        updateBoard(id) { it.copy(title = cleanTitle(title, it.title)) }?.let {
            CanvasChange(it, listOf(CanvasEvent.BoardRenamed(id)))
        } ?: CanvasChange.none(this)

    fun moveBoard(id: BoardId, to: WorldPoint): CanvasChange =
        updateBoard(id) { it.copy(bounds = it.bounds.movedTo(to)) }?.let { CanvasChange(it, emptyList()) }
            ?: CanvasChange.none(this)

    /** Moves by a delta against the current state, so fast drags never lose movement. */
    fun moveBoardBy(id: BoardId, dx: Float, dy: Float): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        return moveBoard(id, WorldPoint(board.bounds.x + dx, board.bounds.y + dy))
    }

    fun resizeBoardBy(id: BoardId, dw: Float, dh: Float): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        return resizeBoard(id, WorldSize(board.bounds.width + dw, board.bounds.height + dh))
    }

    /** Lays the board's workspaces out in tidy rows once, keeping their reading order. */
    fun arrangeBoard(id: BoardId): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        return CanvasChange(replace(board.arranged()), emptyList())
    }

    /** Switches between free placement and auto-arranged rows. Switching to Grid arranges immediately. */
    fun setBoardLayout(id: BoardId, layout: BoardLayout): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        return CanvasChange(replace(board.copy(layout = layout).tidy()), emptyList())
    }

    /**
     * Sets a board's rectangle (used when dragging any edge or corner). Workspaces keep their place on the canvas
     * when the top or left edge moves; grid boards reflow; a board never cuts through its workspaces.
     */
    fun setBoardBounds(id: BoardId, rect: WorldRect): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        val min = board.minimumSize
        val target = WorldRect(rect.x, rect.y, maxOf(rect.width, min.width), maxOf(rect.height, min.height))
        if (board.layout == BoardLayout.Grid) {
            val reflowed = board.copy(bounds = target.resizedTo(WorldSize(target.width, board.bounds.height))).arranged(minHeight = target.height)
            return CanvasChange(replace(reflowed), emptyList())
        }
        // Free layout: keep workspaces fixed on the canvas, then grow back out if an edge would cut through one.
        val shiftX = target.x - board.bounds.x
        val shiftY = target.y - board.bounds.y
        val workspaces = board.workspaces.map { it.copy(position = WorldPoint(it.position.x - shiftX, it.position.y - shiftY)) }
        var l = target.x
        var t = target.y
        var r = target.x + target.width
        var b = target.y + target.height
        for (c in workspaces) {
            l = minOf(l, target.x + c.position.x - Board.PADDING)
            t = minOf(t, target.y + c.position.y - CONTENT_TOP_GAP)
            r = maxOf(r, target.x + c.position.x + c.displaySize.width + Board.PADDING)
            b = maxOf(b, target.y + c.position.y + c.displaySize.height + Board.PADDING)
        }
        val fixed = workspaces.map { it.copy(position = WorldPoint(it.position.x + (target.x - l), it.position.y + (target.y - t))) }
        return CanvasChange(replace(board.copy(bounds = WorldRect(l, t, r - l, b - t), workspaces = fixed)), emptyList())
    }

    fun setBoardTint(id: BoardId, tint: Tint?): CanvasChange =
        updateBoard(id) { it.copy(tint = tint) }?.let { CanvasChange(it, emptyList()) } ?: CanvasChange.none(this)

    fun setWorkspaceTint(id: TerminalId, tint: Tint?): CanvasChange = updateWorkspace(id) { it.copy(tint = tint) }

    /** Collapses a workspace to its title bar or opens it again; grid boards re-tidy so the space is reclaimed. */
    fun setWorkspaceCollapsed(id: TerminalId, collapsed: Boolean): CanvasChange = updateWorkspace(id) { it.copy(collapsed = collapsed) }

    /** The worktree is in place (created, or recreated after going missing): the terminal may start. */
    fun markWorkspaceReady(id: TerminalId): CanvasChange {
        val (_, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        if (workspace.setup != WorkspaceSetup.Preparing && workspace.setup != WorkspaceSetup.Missing) return CanvasChange.none(this)
        val change = updateWorkspace(id) { it.copy(setup = WorkspaceSetup.Ready) }
        val firstStart = workspace.setup == WorkspaceSetup.Preparing
        return change.copy(events = listOf(CanvasEvent.WorkspaceReady(change.canvas.findWorkspace(id)!!.second, firstStart)))
    }

    /** Creating the worktree did not work; the workspace stays so the user sees why. */
    fun markWorkspaceFailed(id: TerminalId, reason: String): CanvasChange {
        val (_, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        if (workspace.setup != WorkspaceSetup.Preparing) return CanvasChange.none(this)
        return updateWorkspace(id) { it.copy(setup = WorkspaceSetup.Failed(reason.trim().ifEmpty { "Unknown error" })) }
    }

    /** The worktree folder of a ready workspace has disappeared. Plain workspaces are never missing. */
    fun markWorkspaceMissing(id: TerminalId): CanvasChange {
        val (_, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        if (workspace.code == null || workspace.setup != WorkspaceSetup.Ready) return CanvasChange.none(this)
        return updateWorkspace(id) { it.copy(setup = WorkspaceSetup.Missing) }
    }

    /** Tries again: a failed setup (Retry) or a missing worktree (Recreate) goes back to Preparing. */
    fun prepareWorkspaceAgain(id: TerminalId): CanvasChange {
        val (_, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        if (workspace.code == null || (workspace.setup !is WorkspaceSetup.Failed && workspace.setup != WorkspaceSetup.Missing)) {
            return CanvasChange.none(this)
        }
        return updateWorkspace(id) { it.copy(setup = WorkspaceSetup.Preparing) }
    }

    private fun updateWorkspace(id: TerminalId, transform: (Workspace) -> Workspace): CanvasChange {
        val (board, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        val updated = board.copy(workspaces = board.workspaces.map { if (it.id == workspace.id) transform(it) else it })
        return CanvasChange(replace(updated.tidy()), emptyList())
    }

    fun resizeBoard(id: BoardId, size: WorldSize): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        if (board.layout == BoardLayout.Grid) {
            // Workspaces reflow into as many columns as fit; the board keeps room for every row.
            val minW = maxOf(Board.MIN_SIZE.width, (board.workspaces.maxOfOrNull { it.size.width } ?: 0f) + 2 * Board.PADDING)
            val resized = board.copy(bounds = board.bounds.resizedTo(WorldSize(maxOf(size.width, minW), board.bounds.height)))
            return CanvasChange(replace(resized.arranged(minHeight = maxOf(size.height, Board.MIN_SIZE.height))), emptyList())
        }
        // A free board may not shrink below its minimum or cut through its workspaces.
        val needW = board.workspaces.maxOfOrNull { it.position.x + it.displaySize.width + Board.PADDING } ?: 0f
        val needH = board.workspaces.maxOfOrNull { it.position.y + it.displaySize.height + Board.PADDING } ?: 0f
        val w = maxOf(size.width, Board.MIN_SIZE.width, needW)
        val h = maxOf(size.height, Board.MIN_SIZE.height, needH)
        return CanvasChange(updateBoard(id) { it.copy(bounds = it.bounds.resizedTo(WorldSize(w, h))) }!!, emptyList())
    }

    fun removeBoard(id: BoardId): CanvasChange {
        val board = board(id) ?: return CanvasChange.none(this)
        val removed = board.workspaces.map { it.id }
        return copy(boards = boards - board).unlinkItems(removed.toSet(), listOf(CanvasEvent.BoardRemoved(id, removed)))
    }

    /** Brings a board to the front so it draws above the others. */
    fun bringToFront(id: BoardId): Canvas {
        val board = board(id) ?: return this
        return if (boards.last() == board) this else copy(boards = boards - board + board)
    }

    /**
     * Adds a workspace to a board. With [code] it starts out [WorkspaceSetup.Preparing] and its terminal runs in
     * the worktree once [markWorkspaceReady] is called; without, it is ready at once.
     */
    fun addWorkspace(
        boardId: BoardId,
        id: TerminalId,
        title: String,
        config: TerminalConfig,
        size: WorldSize = DEFAULT_CARD_SIZE,
        code: WorkspaceCode? = null,
    ): CanvasChange {
        val board = board(boardId) ?: return CanvasChange.none(this)
        require(findWorkspace(id) == null) { "Terminal $id already on the board" }
        val workspace = Workspace(
            id = id,
            title = cleanTitle(title, "Terminal"),
            position = board.nextWorkspaceSlot(size),
            size = size,
            // A workspace with its own worktree always runs there.
            config = code?.let { config.copy(workingDirectory = it.worktreePath) } ?: config,
            code = code,
            setup = if (code == null) WorkspaceSetup.Ready else WorkspaceSetup.Preparing,
        )
        // Grow the board if the new workspace does not fit.
        val grown = board.copy(
            workspaces = board.workspaces + workspace,
            bounds = board.bounds.resizedTo(
                WorldSize(
                    maxOf(board.bounds.width, workspace.position.x + size.width + Board.PADDING),
                    maxOf(board.bounds.height, workspace.position.y + size.height + Board.PADDING),
                ),
            ),
        )
        return CanvasChange(replace(grown.tidy()), listOf(CanvasEvent.WorkspaceAdded(boardId, workspace)))
    }

    /**
     * Moves a workspace to [toBoard] (which may be its current board) at [worldTopLeft].
     * Moving never touches the session: only the workspace's place changes.
     */
    fun moveWorkspace(id: TerminalId, toBoard: BoardId, worldTopLeft: WorldPoint): CanvasChange {
        val (from, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        val target = board(toBoard) ?: return CanvasChange.none(this)
        val relative = worldTopLeft - target.bounds.origin
        val sameBoard = from.id == target.id

        val canvas = if (target.layout == BoardLayout.Grid) {
            // Insert at the slot under the drop point; the rest of the row shifts along.
            val others = (if (sameBoard) target.readingOrder() else target.workspaces).filter { it.id != id }
            val index = target.gridIndexAt(relative, workspace.displaySize.height, others)
            val order = others.toMutableList().apply { add(index, workspace) }
            val withoutSource = if (sameBoard) this else replace(from.copy(workspaces = from.workspaces - workspace).tidy())
            withoutSource.replace(withoutSource.board(toBoard)!!.arranged(order))
        } else {
            val snapped = WorldPoint(Math.round(relative.x / Snapping.GRID) * Snapping.GRID, Math.round(relative.y / Snapping.GRID) * Snapping.GRID)
            val moved = workspace.copy(position = target.clampWorkspacePosition(snapped, workspace.displaySize))
            if (sameBoard) {
                replace(from.copy(workspaces = from.workspaces.map { if (it.id == id) moved else it }))
            } else {
                replace(from.copy(workspaces = from.workspaces - workspace).tidy()).let { b ->
                    val t = b.board(toBoard)!!
                    b.replace(t.copy(workspaces = t.workspaces + moved))
                }
            }
        }
        val events = if (sameBoard) emptyList() else listOf(CanvasEvent.WorkspaceMoved(id, from.id, target.id))
        return CanvasChange(canvas, events)
    }

    fun renameWorkspace(id: TerminalId, title: String): CanvasChange {
        val (board, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        val renamed = workspace.copy(title = cleanTitle(title, workspace.title))
        return CanvasChange(
            replace(board.copy(workspaces = board.workspaces.map { if (it.id == id) renamed else it })),
            listOf(CanvasEvent.WorkspaceRenamed(id)),
        )
    }

    fun removeWorkspace(id: TerminalId): CanvasChange {
        val (board, workspace) = findWorkspace(id) ?: return CanvasChange.none(this)
        return replace(board.copy(workspaces = board.workspaces - workspace).tidy())
            .unlinkItems(setOf(id), listOf(CanvasEvent.WorkspaceRemoved(id)))
    }

    fun note(id: NoteId): Note? = notes.firstOrNull { it.id == id }

    fun createNote(id: NoteId, at: WorldPoint, text: String = "", size: WorldSize = Note.DEFAULT_SIZE): CanvasChange {
        require(note(id) == null) { "Note $id already on the canvas" }
        val bounds = WorldRect(at.x, at.y, maxOf(size.width, Note.MIN_SIZE.width), maxOf(size.height, Note.MIN_SIZE.height))
        val note = Note(id, bounds, cleanNoteText(text))
        return CanvasChange(copy(notes = notes + note), listOf(CanvasEvent.NoteCreated(id)))
    }

    /** Where a note created without a position goes: right of all boards and notes, level with the topmost. */
    fun freeSpotForNote(): WorldPoint {
        val rects = boards.map { it.bounds } + notes.map { it.bounds }
        if (rects.isEmpty()) return WorldPoint(0f, 0f)
        return WorldPoint(rects.maxOf { it.x + it.width } + BOARD_GAP, rects.minOf { it.y })
    }

    fun moveNote(id: NoteId, to: WorldPoint): CanvasChange =
        updateNote(id, edited = false) { it.copy(bounds = it.bounds.movedTo(to)) }

    /** Sets a note's rectangle (dragging an edge or corner); it never gets smaller than [Note.MIN_SIZE]. */
    fun setNoteBounds(id: NoteId, rect: WorldRect): CanvasChange = updateNote(id, edited = false) {
        it.copy(bounds = WorldRect(rect.x, rect.y, maxOf(rect.width, Note.MIN_SIZE.width), maxOf(rect.height, Note.MIN_SIZE.height)))
    }

    fun editNoteText(id: NoteId, text: String): CanvasChange = updateNote(id) { it.copy(text = cleanNoteText(text)) }

    /** Brings a note to the front so it draws above the other notes. */
    fun bringNoteToFront(id: NoteId): Canvas {
        val note = note(id) ?: return this
        return if (notes.last() == note) this else copy(notes = notes - note + note)
    }

    fun removeNote(id: NoteId): CanvasChange {
        val note = note(id) ?: return CanvasChange.none(this)
        return CanvasChange(copy(notes = notes - note), listOf(CanvasEvent.NoteRemoved(id)))
    }

    /** Adds a checklist item at [index] (default: the end). A blank text adds nothing. */
    fun addNoteItem(noteId: NoteId, itemId: NoteItemId, text: String, index: Int? = null): CanvasChange {
        val note = note(noteId) ?: return CanvasChange.none(this)
        require(note.item(itemId) == null) { "Item $itemId already on note $noteId" }
        val clean = cleanItemText(text) ?: return CanvasChange.none(this)
        val at = (index ?: note.items.size).coerceIn(0, note.items.size)
        return updateNote(noteId) { it.copy(items = it.items.toMutableList().apply { add(at, ChecklistItem(itemId, clean)) }) }
    }

    /** Changes an item's text; a blank text keeps the old one. */
    fun editNoteItem(noteId: NoteId, itemId: NoteItemId, text: String): CanvasChange {
        val clean = cleanItemText(text) ?: return CanvasChange.none(this)
        return updateItem(noteId, itemId) { it.copy(text = clean) }
    }

    fun setNoteItemDone(noteId: NoteId, itemId: NoteItemId, done: Boolean): CanvasChange =
        updateItem(noteId, itemId) { it.copy(done = done) }

    fun removeNoteItem(noteId: NoteId, itemId: NoteItemId): CanvasChange {
        val item = note(noteId)?.item(itemId) ?: return CanvasChange.none(this)
        return updateNote(noteId) { it.copy(items = it.items - item) }
    }

    /** Links an item to a workspace on this canvas, so it shows the workspace's live status. */
    fun linkNoteItem(noteId: NoteId, itemId: NoteItemId, workspace: TerminalId): CanvasChange {
        val item = note(noteId)?.item(itemId) ?: return CanvasChange.none(this)
        if (findWorkspace(workspace) == null || item.workspace == workspace) return CanvasChange.none(this)
        val change = updateItem(noteId, itemId) { it.copy(workspace = workspace) }
        return change.copy(events = change.events + CanvasEvent.NoteItemLinked(noteId, itemId, workspace))
    }

    fun unlinkNoteItem(noteId: NoteId, itemId: NoteItemId): CanvasChange {
        val item = note(noteId)?.item(itemId) ?: return CanvasChange.none(this)
        val workspace = item.workspace ?: return CanvasChange.none(this)
        val change = updateItem(noteId, itemId) { it.copy(workspace = null) }
        return change.copy(events = change.events + CanvasEvent.NoteItemUnlinked(noteId, itemId, workspace))
    }

    /** Items linked to a removed workspace lose the link (their text and tick stay). */
    private fun unlinkItems(removed: Set<TerminalId>, events: List<CanvasEvent>): CanvasChange {
        val unlinked = notes.flatMap { note ->
            note.items.filter { it.workspace in removed }.map { CanvasEvent.NoteItemUnlinked(note.id, it.id, it.workspace!!) }
        }
        if (unlinked.isEmpty()) return CanvasChange(this, events)
        val cleaned = notes.map { note ->
            note.copy(items = note.items.map { if (it.workspace in removed) it.copy(workspace = null) else it })
        }
        return CanvasChange(copy(notes = cleaned), events + unlinked)
    }

    /** Changes a note; [edited] says whether its content changed (moves and resizes are not edits). */
    private fun updateNote(id: NoteId, edited: Boolean = true, transform: (Note) -> Note): CanvasChange {
        val note = note(id) ?: return CanvasChange.none(this)
        val updated = transform(note)
        if (updated == note) return CanvasChange.none(this)
        val events = if (edited) listOf(CanvasEvent.NoteEdited(id)) else emptyList()
        return CanvasChange(copy(notes = notes.map { if (it.id == id) updated else it }), events)
    }

    private fun updateItem(noteId: NoteId, itemId: NoteItemId, transform: (ChecklistItem) -> ChecklistItem): CanvasChange {
        if (note(noteId)?.item(itemId) == null) return CanvasChange.none(this)
        return updateNote(noteId) { note -> note.copy(items = note.items.map { if (it.id == itemId) transform(it) else it }) }
    }

    fun withViewport(viewport: Viewport) = copy(viewport = viewport)

    private fun updateBoard(id: BoardId, transform: (Board) -> Board): Canvas? {
        if (board(id) == null) return null
        return copy(boards = boards.map { if (it.id == id) transform(it) else it })
    }

    private fun replace(board: Board) = copy(boards = boards.map { if (it.id == board.id) board else it })

    private fun cleanTitle(title: String, fallback: String) = title.trim().ifEmpty { fallback }.take(80)

    private fun cleanNoteText(text: String) = text.trimEnd().take(Note.MAX_TEXT)

    /** Items are one line each; null when nothing is left. */
    private fun cleanItemText(text: String) =
        text.replace(LINE_BREAKS, " ").trim().take(Note.MAX_ITEM_TEXT).ifEmpty { null }

    companion object {
        val DEFAULT_CARD_SIZE = WorldSize(440f, 290f)
        private const val CONTENT_TOP_GAP = Board.CONTENT_TOP
        private const val BOARD_GAP = 60f
        private val LINE_BREAKS = Regex("\\s*[\\r\\n]+\\s*")
    }
}
