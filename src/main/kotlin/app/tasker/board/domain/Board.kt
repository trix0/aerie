package app.tasker.board.domain

import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize

/** How a card's session is launched; owned by the board so it survives restarts. */
data class TerminalConfig(val command: String, val workingDirectory: String)

/** A terminal tile. [position] is relative to its area's top-left corner. */
data class TerminalCard(
    val id: TerminalId,
    val title: String,
    val position: WorldPoint,
    val size: WorldSize,
    val config: TerminalConfig,
)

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
) {
    /** A card's rectangle in board coordinates. */
    fun worldRectOf(card: TerminalCard) =
        WorldRect(bounds.x + card.position.x, bounds.y + card.position.y, card.size.width, card.size.height)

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

    private val cell: WorldSize
        get() = WorldSize(
            cards.maxOfOrNull { it.size.width } ?: Board.DEFAULT_CARD_SIZE.width,
            cards.maxOfOrNull { it.size.height } ?: Board.DEFAULT_CARD_SIZE.height,
        )

    private fun columns(cellWidth: Float) = ((bounds.width - PADDING) / (cellWidth + PADDING)).toInt().coerceAtLeast(1)

    /**
     * Lays [order] out in rows, left to right, as many per row as the area's width allows.
     * The area grows taller if the rows need it (never shorter than [minHeight]).
     */
    internal fun arranged(order: List<TerminalCard> = readingOrder(), minHeight: Float = bounds.height): Area {
        if (order.isEmpty()) return copy(cards = order)
        val c = WorldSize(order.maxOf { it.size.width }, order.maxOf { it.size.height })
        val cols = columns(c.width)
        val placed = order.mapIndexed { i, card ->
            card.copy(position = WorldPoint(PADDING + (i % cols) * (c.width + PADDING), CONTENT_TOP + (i / cols) * (c.height + PADDING)))
        }
        val rows = (order.size + cols - 1) / cols
        val neededHeight = CONTENT_TOP + rows * (c.height + PADDING)
        val width = maxOf(bounds.width, c.width + 2 * PADDING)
        return copy(cards = placed, bounds = bounds.resizedTo(WorldSize(width, maxOf(minHeight, neededHeight, MIN_SIZE.height))))
    }

    /** Cards top-to-bottom, then left-to-right, the order a person reads them. */
    internal fun readingOrder(): List<TerminalCard> {
        val rowHeight = cell.height + PADDING
        return cards.sortedWith(compareBy({ ((it.position.y - CONTENT_TOP) / rowHeight + 0.5f).toInt() }, { it.position.x }))
    }

    /** Which grid slot a card dropped with its top-left at [relative] should take. */
    internal fun gridIndexAt(relative: WorldPoint, count: Int): Int {
        val c = cell
        val cols = columns(c.width)
        val col = ((relative.x - PADDING) / (c.width + PADDING) + 0.5f).toInt().coerceIn(0, cols - 1)
        val row = ((relative.y - CONTENT_TOP) / (c.height + PADDING) + 0.5f).toInt().coerceAtLeast(0)
        return (row * cols + col).coerceIn(0, count)
    }

    /** Re-applies the grid after a change, if this area keeps itself arranged. */
    internal fun tidy(): Area = if (layout == AreaLayout.Grid) arranged() else this

    companion object {
        const val HEADER_HEIGHT = 52f
        const val PADDING = 16f
        /** Where the first row of cards starts (just under the header). */
        const val CONTENT_TOP = HEADER_HEIGHT + 12f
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
        val area = Area(id, cleanTitle(title, "New area"), WorldRect(at.x, at.y, size.width, size.height))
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

    fun resizeArea(id: AreaId, size: WorldSize): BoardChange {
        val area = area(id) ?: return BoardChange.none(this)
        if (area.layout == AreaLayout.Grid) {
            // Cards reflow into as many columns as fit; the area keeps room for every row.
            val minW = maxOf(Area.MIN_SIZE.width, (area.cards.maxOfOrNull { it.size.width } ?: 0f) + 2 * Area.PADDING)
            val resized = area.copy(bounds = area.bounds.resizedTo(WorldSize(maxOf(size.width, minW), area.bounds.height)))
            return BoardChange(replace(resized.arranged(minHeight = maxOf(size.height, Area.MIN_SIZE.height))), emptyList())
        }
        // A free area may not shrink below its minimum or cut through its cards.
        val needW = area.cards.maxOfOrNull { it.position.x + it.size.width + Area.PADDING } ?: 0f
        val needH = area.cards.maxOfOrNull { it.position.y + it.size.height + Area.PADDING } ?: 0f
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
            val index = target.gridIndexAt(relative, others.size)
            val order = others.toMutableList().apply { add(index, card) }
            val withoutSource = if (sameArea) this else replace(from.copy(cards = from.cards - card).tidy())
            withoutSource.replace(withoutSource.area(toArea)!!.arranged(order))
        } else {
            val moved = card.copy(position = target.clampCardPosition(relative, card.size))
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
    }
}
