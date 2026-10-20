package app.tasker.canvas.domain

/**
 * What is drawn behind the boards: a [pattern] that moves with the canvas, on a base tinted with [tint] (null: plain
 * dark), over an optional [picture] (a name the picture store gave it; it stays put while the canvas moves).
 */
data class CanvasBackground(val pattern: Pattern = Pattern.Dots, val tint: Tint? = null, val picture: String? = null) {
    enum class Pattern(val label: String) { Dots("Dots"), Grid("Grid lines"), Plain("Plain") }
}
