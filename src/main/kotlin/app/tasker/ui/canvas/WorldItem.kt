package app.tasker.ui.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import app.tasker.canvas.domain.Viewport
import app.tasker.shared.kernel.WorldRect
import kotlin.math.roundToInt

/**
 * Places canvas content at its world rectangle under the current pan/zoom. The content is laid out
 * at world size (1 unit = 1 dp) and scaled as a layer, so pointer input inside it receives
 * world-sized deltas and hit testing matches what is drawn.
 */
@Composable
fun WorldItem(rect: WorldRect, viewport: Viewport, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    Box(
        modifier
            .offset {
                IntOffset(
                    ((rect.x * viewport.zoom + viewport.panX) * density).roundToInt(),
                    ((rect.y * viewport.zoom + viewport.panY) * density).roundToInt(),
                )
            }
            .layout { measurable, _ ->
                val w = (rect.width * density).roundToInt()
                val h = (rect.height * density).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout((w * viewport.zoom).roundToInt().coerceAtLeast(1), (h * viewport.zoom).roundToInt().coerceAtLeast(1)) {
                    placeable.placeWithLayer(0, 0) {
                        scaleX = viewport.zoom
                        scaleY = viewport.zoom
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            },
    ) { content() }
}
