package app.tasker.shared.kernel

/** Canvas coordinates in world units (1 unit = 1 dp at 100% zoom). */
data class WorldPoint(val x: Float, val y: Float) {
    operator fun plus(other: WorldPoint) = WorldPoint(x + other.x, y + other.y)
    operator fun minus(other: WorldPoint) = WorldPoint(x - other.x, y - other.y)
}

data class WorldSize(val width: Float, val height: Float)

data class WorldRect(val x: Float, val y: Float, val width: Float, val height: Float) {
    val origin get() = WorldPoint(x, y)
    val size get() = WorldSize(width, height)
    val center get() = WorldPoint(x + width / 2f, y + height / 2f)

    operator fun contains(p: WorldPoint): Boolean =
        p.x >= x && p.x <= x + width && p.y >= y && p.y <= y + height

    fun movedTo(p: WorldPoint) = copy(x = p.x, y = p.y)
    fun resizedTo(s: WorldSize) = copy(width = s.width, height = s.height)
}
