package app.tasker.canvas.domain

import app.tasker.shared.kernel.WorldRect
import kotlin.math.abs

/** Which sides of a rectangle a resize drag moves. */
data class Edges(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {

    /** The rectangle after dragging these edges by (dx, dy) from [start], never smaller than [min]. */
    fun resize(start: WorldRect, dx: Float, dy: Float, minWidth: Float, minHeight: Float): WorldRect {
        var l = start.x
        var t = start.y
        var r = start.x + start.width
        var b = start.y + start.height
        if (left) l = minOf(l + dx, r - minWidth)
        if (right) r = maxOf(r + dx, l + minWidth)
        if (top) t = minOf(t + dy, b - minHeight)
        if (bottom) b = maxOf(b + dy, t + minHeight)
        return WorldRect(l, t, r - l, b - t)
    }

    companion object {
        val MOVE = Edges(left = true, top = true, right = true, bottom = true)
    }
}

/** A line to draw while an edge is snapped, in canvas coordinates. */
data class SnapGuide(val vertical: Boolean, val at: Float, val from: Float, val to: Float)

data class SnapResult(val rect: WorldRect, val guides: List<SnapGuide>)

/**
 * Magnetic snapping for boards: edges stick to other boards' edges (aligned, or side by side with a
 * standard gap) when within [threshold]; otherwise positions snap to an 8-unit grid.
 */
object Snapping {
    const val GAP = 32f
    const val GRID = 8f

    /** Snaps a rectangle being moved as a whole. */
    fun move(rect: WorldRect, others: List<WorldRect>, threshold: Float): SnapResult {
        val (dx, gx) = bestShift(listOf(rect.x, rect.x + rect.width), xTargets(others), threshold)
            ?: (gridShift(rect.x) to null)
        val (dy, gy) = bestShift(listOf(rect.y, rect.y + rect.height), yTargets(others), threshold)
            ?: (gridShift(rect.y) to null)
        val snapped = rect.copy(x = rect.x + dx, y = rect.y + dy)
        return SnapResult(snapped, guides(snapped, gx, gy, others))
    }

    /** Snaps only the edges a resize is moving; the opposite edges stay put. */
    fun resize(rect: WorldRect, edges: Edges, others: List<WorldRect>, threshold: Float, minWidth: Float, minHeight: Float): SnapResult {
        var l = rect.x
        var t = rect.y
        var r = rect.x + rect.width
        var b = rect.y + rect.height
        var gx: Float? = null
        var gy: Float? = null

        fun snapX(value: Float): Float {
            val hit = bestShift(listOf(value), xTargets(others), threshold)
            return if (hit != null) { gx = value + hit.first; value + hit.first } else value + gridShift(value)
        }
        fun snapY(value: Float): Float {
            val hit = bestShift(listOf(value), yTargets(others), threshold)
            return if (hit != null) { gy = value + hit.first; value + hit.first } else value + gridShift(value)
        }

        if (edges.left) l = minOf(snapX(l), r - minWidth)
        if (edges.right) r = maxOf(snapX(r), l + minWidth)
        if (edges.top) t = minOf(snapY(t), b - minHeight)
        if (edges.bottom) b = maxOf(snapY(b), t + minHeight)
        val snapped = WorldRect(l, t, r - l, b - t)
        return SnapResult(snapped, guides(snapped, gx, gy, others))
    }

    private fun xTargets(others: List<WorldRect>) = others.flatMap { o ->
        listOf(o.x, o.x + o.width, o.x - GAP, o.x + o.width + GAP)
    }

    private fun yTargets(others: List<WorldRect>) = others.flatMap { o ->
        listOf(o.y, o.y + o.height, o.y - GAP, o.y + o.height + GAP)
    }

    /** The smallest shift (within threshold) that puts one of [edges] on one of [targets], and where it lands. */
    private fun bestShift(edges: List<Float>, targets: List<Float>, threshold: Float): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null
        for (e in edges) for (t in targets) {
            val d = t - e
            if (abs(d) <= threshold && (best == null || abs(d) < abs(best.first))) best = d to t
        }
        return best
    }

    private fun gridShift(v: Float): Float = Math.round(v / GRID) * GRID - v

    private fun guides(r: WorldRect, gx: Float?, gy: Float?, others: List<WorldRect>): List<SnapGuide> {
        val out = ArrayList<SnapGuide>()
        if (gx != null) {
            val near = others.filter { o -> listOf(o.x, o.x + o.width, o.x - GAP, o.x + o.width + GAP).any { abs(it - gx) < 0.5f } }
            val top = (near.map { it.y } + r.y).min()
            val bottom = (near.map { it.y + it.height } + (r.y + r.height)).max()
            out += SnapGuide(vertical = true, at = gx, from = top, to = bottom)
        }
        if (gy != null) {
            val near = others.filter { o -> listOf(o.y, o.y + o.height, o.y - GAP, o.y + o.height + GAP).any { abs(it - gy) < 0.5f } }
            val left = (near.map { it.x } + r.x).min()
            val right = (near.map { it.x + it.width } + (r.x + r.width)).max()
            out += SnapGuide(vertical = false, at = gy, from = left, to = right)
        }
        return out
    }
}
