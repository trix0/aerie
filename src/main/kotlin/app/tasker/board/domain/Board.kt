package app.tasker.board.domain

import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize

/** How a card's session is launched; owned by the board so it survives restarts. */
data class TerminalConfig(
    val command: String,
    val workingDirectory: String,
    val environment: Map<String, String> = emptyMap(),
)

/** A terminal tile. [position] is relative to its area's top-left corner. */
data class TerminalCard(
    val id: TerminalId,
    val title: String,
    val position: WorldPoint,
    val size: WorldSize,
    val config: TerminalConfig,
    val tint: Tint? = null,
    /** Collapsed cards show only their title bar, like a closed folder. */
    val collapsed: Boolean = false,
) {
    /** The size the card takes on the board right now. */
    val displaySize: WorldSize get() = if (collapsed) WorldSize(size.width, COLLAPSED_HEIGHT) else size

    companion object {
        const val COLLAPSED_HEIGHT = 36f
    }
}

/** How cards are placed in an area: anywhere (Free) or kept in tidy rows automatically (Grid). */
enum class AreaLayout { Free, Grid }

/** A titled box on the board, like a column on a Jira board. */
data class Area(
    val id: AreaId,
    val title: String,
    val bounds: WorldRect,
    val cards: List<TerminalCard> = emptyList(),
    val defaultWorkingDirectory: String = "~",
    val defaultCommand: String = "",
    val layout: AreaLayout = AreaLayout.Grid,
    val tint: Tint? = null,
) {
    /** A card's rectangle in board coordinates. */
    fun worldRectOf(card: TerminalCard) =
        WorldRect(bounds.x + card.position.x, bounds.y + card.position.y, card.displaySize.width, card.displaySize.height)

    /** Smallest size this area can take without cutting through its cards. */
    internal val minimumSize: WorldSize
        get() = WorldSize(
            maxOf(MIN_SIZE.width, (cards.maxOfOrNull { it.size.width } ?: 0f) + 2 * PADDING),
            MIN_SIZE.height,
        )

    /** Keeps a card inside the area's body (below the header). */
    internal fun clampCardPosition(position: WorldPoint, size: WorldSize): WorldPoint = WorldPoint(
        x = position.x.coerceIn(PADDING, (bounds.width - size.width - PADDING).coerceAtLeast(PADDING)),
        y = position.y.coerceIn(CONTENT_TOP, (bounds.height - size.height - PADDING).coerceAtLeast(CONTENT_TOP)),
    )

    /** Next free slot for a new card, filling rows left to right. */
    internal fun nextCardSlot(size: WorldSize): WorldPoint {
        val perRow = ((bounds.width - PADDING) / (size.width + PADDING)).toInt().coerceAtLeast(1)
        val index = cards.size
        return WorldPoint(
            x = PADDING + (index % perRow) * (size.width + PADDING),
            y = CONTENT_TOP + (index / perRow) * (size.height + PADDING),
        )
    }

    private fun columns(cellWidth: Float) = ((bounds.width - PADDING) / (cellWidth + PADDING)).toInt().coerceAtLeast(1)

    /**
     * Lays [order] out in rows, left to right, as many per row as the area's width allows. Each row is as tall
     * as its tallest card, so collapsed cards take little room. The area grows if needed (never below [minHeight]).
     */
    internal fun arranged(order: List<TerminalCard> = readingOrder(), minHeight: Float = bounds.height): Area {
        if (order.isEmpty()) {
            return copy(cards = order, bounds = bounds.resizedTo(WorldSize(bounds.width, maxOf(minHeight, MIN_SIZE.height))))
        }
        val columnWidth = order.maxOf { it.size.width }
        val cols = columns(columnWidth)
        val placed = ArrayList<TerminalCard>(order.size)
        var y = CONTENT_TOP
        for (row in order.chunked(cols)) {
            row.forEachIndexed { i, card ->
                placed += card.copy(position = WorldPoint(PADDING + i * (columnWidth + PADDING), y))
            }
            y += row.maxOf { it.displaySize.height } + PADDING
        }
        val width = maxOf(bounds.width, columnWidth + 2 * PADDING)
        return copy(cards = placed, bounds = bounds.resizedTo(WorldSize(width, maxOf(minHeight, y, MIN_SIZE.height))))
    }

    /** Cards top-to-bottom, then left-to-right, the order a person reads them. */
    internal fun readingOrder(): List<TerminalCard> =
        cards.sortedWith(compareBy({ (it.position.y / ROW_TOLERANCE).toInt() }, { it.position.x }))

    /** Which slot (index into [others], arranged as a grid) a card dropped with its top-left at [relative] takes. */
    internal fun gridIndexAt(relative: WorldPoint, cardHeight: Float, others: List<TerminalCard>): Int {
        if (others.isEmpty()) return 0
        val columnWidth = others.maxOf { it.size.width }
        val cols = columns(columnWidth)
        val col = ((relative.x - PADDING) / (columnWidth + PADDING) + 0.5f).toInt().coerceIn(0, cols - 1)
        // Find the row whose band contains the dropped card's middle.
        val middle = relative.y + minOf(cardHeight, 120f) / 2f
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

    /** Re-applies the grid after a change, if this area keeps itself arranged. */
    internal fun tidy(): Area = if (layout == AreaLayout.Grid) arranged() else this

    companion object {
        const val HEADER_HEIGHT = 52f
        const val PADDING = 16f
        /** Where the first row of cards starts (just under the header). */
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

/** The result of a change to the board: the new state plus what happened. */
data class BoardChange(val board: Board, val events: List<BoardEvent>) {
    companion object {
        fun none(board: Board) = BoardChange(board, emptyList())
    }
}

/**
 * Aggregate root. Every change goes through a method here so the invariants hold:
 * titles are never blank, a card belongs to exactly one area and stays inside it, areas keep a minimum size.
 */
data class Board(val areas: List<Area> = emptyList(), val viewport: Viewport = Viewport()) {

    fun area(id: AreaId): Area? = areas.firstOrNull { it.id == id }

    fun findCard(id: TerminalId): Pair<Area, TerminalCard>? =
        areas.firstNotNullOfOrNull { area -> area.cards.firstOrNull { it.id == id }?.let { area to it } }

    val allCards: List<TerminalCard> get() = areas.flatMap { it.cards }

    /** The area under a board point, ignoring [except]. Later areas are drawn on top, so they win. */
    fun areaAt(point: WorldPoint, except: AreaId? = null): Area? =
        areas.lastOrNull { it.id != except && point in it.bounds }

    fun createArea(id: AreaId, title: String, at: WorldPoint, size: WorldSize = Area.DEFAULT_SIZE): BoardChange {
        val area = Area(id, cleanTitle(title, "New board"), WorldRect(at.x, at.y, size.width, size.height))
        return BoardChange(copy(areas = areas + area), listOf(BoardEvent.AreaCreated(id)))
    }

    fun renameArea(id: AreaId, title: String): BoardChange =
        updateArea(id) { it.copy(title = cleanTitle(title, it.title)) }?.let {
            BoardChange(it, listOf(BoardEvent.AreaRenamed(id)))
        } ?: BoardChange.none(this)

    fun moveArea(id: AreaId, to: WorldPoint): BoardChange =
        updateArea(id) { it.copy(bounds = it.bounds.movedTo(to)) }?.let { BoardChange(it, emptyList()) }
            ?: BoardChange.none(this)

    /** Moves by a delta against the current state, so fast drags never lose movement. */
    fun moveAreaBy(id: AreaId, dx: Float, dy: Float): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        return moveArea(id, WorldPoint(area.bounds.x + dx, area.bounds.y + dy))
    }

    fun resizeAreaBy(id: AreaId, dw: Float, dh: Float): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        return resizeArea(id, WorldSize(area.bounds.width + dw, area.bounds.height + dh))
    }

    /** Lays the area's cards out in tidy rows once, keeping their reading order. */
    fun arrangeArea(id: AreaId): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        return BoardChange(replace(area.arranged()), emptyList())
    }

    /** Switches between free placement and auto-arranged rows. Switching to Grid arranges immediately. */
    fun setAreaLayout(id: AreaId, layout: AreaLayout): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        return BoardChange(replace(area.copy(layout = layout).tidy()), emptyList())
    }

    /**
     * Sets an area's rectangle (used when dragging any edge or corner). Cards keep their place on the board
     * when the top or left edge moves; grid areas reflow; an area never cuts through its cards.
     */
    fun setAreaBounds(id: AreaId, rect: WorldRect): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        val min = area.minimumSize
        val target = WorldRect(rect.x, rect.y, maxOf(rect.width, min.width), maxOf(rect.height, min.height))
        if (area.layout == AreaLayout.Grid) {
            val reflowed = area.copy(bounds = target.resizedTo(WorldSize(target.width, area.bounds.height))).arranged(minHeight = target.height)
            return BoardChange(replace(reflowed), emptyList())
        }
        // Free layout: keep cards fixed on the board, then grow back out if an edge would cut through one.
        val shiftX = target.x - area.bounds.x
        val shiftY = target.y - area.bounds.y
        val cards = area.cards.map { it.copy(position = WorldPoint(it.position.x - shiftX, it.position.y - shiftY)) }
        var l = target.x
        var t = target.y
        var r = target.x + target.width
        var b = target.y + target.height
        for (c in cards) {
            l = minOf(l, target.x + c.position.x - Area.PADDING)
            t = minOf(t, target.y + c.position.y - CONTENT_TOP_GAP)
            r = maxOf(r, target.x + c.position.x + c.displaySize.width + Area.PADDING)
            b = maxOf(b, target.y + c.position.y + c.displaySize.height + Area.PADDING)
        }
        val fixed = cards.map { it.copy(position = WorldPoint(it.position.x + (target.x - l), it.position.y + (target.y - t))) }
        return BoardChange(replace(area.copy(bounds = WorldRect(l, t, r - l, b - t), cards = fixed)), emptyList())
    }

    fun setAreaTint(id: AreaId, tint: Tint?): BoardChange =
        updateArea(id) { it.copy(tint = tint) }?.let { BoardChange(it, emptyList()) } ?: BoardChange.none(this)

    fun setTerminalTint(id: TerminalId, tint: Tint?): BoardChange = updateCard(id) { it.copy(tint = tint) }

    /** Collapses a card to its title bar or opens it again; grid areas re-tidy so the space is reclaimed. */
    fun setTerminalCollapsed(id: TerminalId, collapsed: Boolean): BoardChange = updateCard(id) { it.copy(collapsed = collapsed) }

    private fun updateCard(id: TerminalId, transform: (TerminalCard) -> TerminalCard): BoardChange {
        val (area, card) = findCard(id) ?: return BoardChange.none(this)
        val updated = area.copy(cards = area.cards.map { if (it.id == card.id) transform(it) else it })
        return BoardChange(replace(updated.tidy()), emptyList())
    }

    fun resizeArea(id: AreaId, size: WorldSize): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        if (area.layout == AreaLayout.Grid) {
            // Cards reflow into as many columns as fit; the area keeps room for every row.
            val minW = maxOf(Area.MIN_SIZE.width, (area.cards.maxOfOrNull { it.size.width } ?: 0f) + 2 * Area.PADDING)
            val resized = area.copy(bounds = area.bounds.resizedTo(WorldSize(maxOf(size.width, minW), area.bounds.height)))
            return BoardChange(replace(resized.arranged(minHeight = maxOf(size.height, Area.MIN_SIZE.height))), emptyList())
        }
        // A free area may not shrink below its minimum or cut through its cards.
        val needW = area.cards.maxOfOrNull { it.position.x + it.displaySize.width + Area.PADDING } ?: 0f
        val needH = area.cards.maxOfOrNull { it.position.y + it.displaySize.height + Area.PADDING } ?: 0f
        val w = maxOf(size.width, Area.MIN_SIZE.width, needW)
        val h = maxOf(size.height, Area.MIN_SIZE.height, needH)
        return BoardChange(updateArea(id) { it.copy(bounds = it.bounds.resizedTo(WorldSize(w, h))) }!!, emptyList())
    }

    fun removeArea(id: AreaId): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        return BoardChange(
            copy(areas = areas - area),
            listOf(BoardEvent.AreaRemoved(id, area.cards.map { it.id })),
        )
    }

    /** Brings an area to the front so it draws above the others. */
    fun bringToFront(id: AreaId): Board {
        val area = area(id) ?: return this
        return if (areas.last() == area) this else copy(areas = areas - area + area)
    }

    fun addTerminal(
        areaId: AreaId,
        id: TerminalId,
        title: String,
        config: TerminalConfig,
        size: WorldSize = DEFAULT_CARD_SIZE,
    ): BoardChange {
        val area = area(areaId) ?: return BoardChange.none(this)
        require(findCard(id) == null) { "Terminal $id already on the board" }
        val card = TerminalCard(id, cleanTitle(title, "Terminal"), area.nextCardSlot(size), size, config)
        // Grow the area if the new card does not fit.
        val grown = area.copy(
            cards = area.cards + card,
            bounds = area.bounds.resizedTo(
                WorldSize(
                    maxOf(area.bounds.width, card.position.x + size.width + Area.PADDING),
                    maxOf(area.bounds.height, card.position.y + size.height + Area.PADDING),
                ),
            ),
        )
        return BoardChange(replace(grown.tidy()), listOf(BoardEvent.TerminalAdded(areaId, card)))
    }

    /**
     * Moves a card to [toArea] (which may be its current area) at [worldTopLeft].
     * Moving never touches the session: only the card's place changes.
     */
    fun moveTerminal(id: TerminalId, toArea: AreaId, worldTopLeft: WorldPoint): BoardChange {
        val (from, card) = findCard(id) ?: return BoardChange.none(this)
        val target = area(toArea) ?: return BoardChange.none(this)
        val relative = worldTopLeft - target.bounds.origin
        val sameArea = from.id == target.id

        val board = if (target.layout == AreaLayout.Grid) {
            // Insert at the slot under the drop point; the rest of the row shifts along.
            val others = (if (sameArea) target.readingOrder() else target.cards).filter { it.id != id }
            val index = target.gridIndexAt(relative, card.displaySize.height, others)
            val order = others.toMutableList().apply { add(index, card) }
            val withoutSource = if (sameArea) this else replace(from.copy(cards = from.cards - card).tidy())
            withoutSource.replace(withoutSource.area(toArea)!!.arranged(order))
        } else {
            val snapped = WorldPoint(Math.round(relative.x / Snapping.GRID) * Snapping.GRID, Math.round(relative.y / Snapping.GRID) * Snapping.GRID)
            val moved = card.copy(position = target.clampCardPosition(snapped, card.displaySize))
            if (sameArea) {
                replace(from.copy(cards = from.cards.map { if (it.id == id) moved else it }))
            } else {
                replace(from.copy(cards = from.cards - card).tidy()).let { b ->
                    val t = b.area(toArea)!!
                    b.replace(t.copy(cards = t.cards + moved))
                }
            }
        }
        val events = if (sameArea) emptyList() else listOf(BoardEvent.TerminalMoved(id, from.id, target.id))
        return BoardChange(board, events)
    }

    fun renameTerminal(id: TerminalId, title: String): BoardChange {
        val (area, card) = findCard(id) ?: return BoardChange.none(this)
        val renamed = card.copy(title = cleanTitle(title, card.title))
        return BoardChange(
            replace(area.copy(cards = area.cards.map { if (it.id == id) renamed else it })),
            listOf(BoardEvent.TerminalRenamed(id)),
        )
    }

    fun removeTerminal(id: TerminalId): BoardChange {
        val (area, card) = findCard(id) ?: return BoardChange.none(this)
        return BoardChange(replace(area.copy(cards = area.cards - card).tidy()), listOf(BoardEvent.TerminalRemoved(id)))
    }

    fun withViewport(viewport: Viewport) = copy(viewport = viewport)

    private fun updateArea(id: AreaId, transform: (Area) -> Area): Board? {
        if (area(id) == null) return null
        return copy(areas = areas.map { if (it.id == id) transform(it) else it })
    }

    private fun replace(area: Area) = copy(areas = areas.map { if (it.id == area.id) area else it })

    private fun cleanTitle(title: String, fallback: String) = title.trim().ifEmpty { fallback }.take(80)

    companion object {
        val DEFAULT_CARD_SIZE = WorldSize(440f, 290f)
        private const val CONTENT_TOP_GAP = Area.CONTENT_TOP
    }
}
