package app.tasker.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Stops presses on this element from reaching the canvas underneath (so they never create a board).
 * Only press/release changes are consumed: consuming moves would cancel taps on child buttons.
 */
fun Modifier.swallowPointer(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
        }
    }
}
