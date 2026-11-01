package app.aerie.ui.canvas

/** How a board shows while a workspace from another board is dragged. */
enum class BoardDrop {
    /** No workspace is being dragged, or it is this board's own. */
    None,
    /** A workspace could be dropped here. */
    Available,
    /** The dragged workspace is over this board: releasing moves it here. */
    Target,
}
