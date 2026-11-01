package app.aerie.canvas.domain

import app.aerie.shared.kernel.TerminalId
import kotlin.math.abs

/** An arrow key's direction on the canvas. */
enum class Direction { Left, Right, Up, Down }

/**
 * The workspace to go to from [from] with an arrow key: the nearest one whose centre lies that way, across every
 * board. Distance along the arrow counts once, sideways distance twice, so the one straight ahead wins over a nearer
 * one off to the side. Null when nothing lies that way (or [from] is not on this canvas).
 */
fun Canvas.workspaceToward(from: TerminalId, direction: Direction): TerminalId? {
    val centres = boards.flatMap { board -> board.workspaces.map { it.id to board.worldRectOf(it).let { r -> r.x + r.width / 2 to r.y + r.height / 2 } } }
    val (x, y) = centres.firstOrNull { it.first == from }?.second ?: return null
    return centres.asSequence()
        .filter { it.first != from }
        .mapNotNull { (id, c) ->
            val dx = c.first - x
            val dy = c.second - y
            val (ahead, aside) = when (direction) {
                Direction.Right -> dx to dy
                Direction.Left -> -dx to dy
                Direction.Down -> dy to dx
                Direction.Up -> -dy to dx
            }
            if (ahead <= 1f) null else id to ahead + 2 * abs(aside)
        }
        .minByOrNull { it.second }?.first
}
