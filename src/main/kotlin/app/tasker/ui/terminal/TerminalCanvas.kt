package app.tasker.ui.terminal

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.tasker.sessions.domain.ScreenLine
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.ui.common.TaskerColors
import kotlin.math.min

/** Size of one character cell for a font size, in px. */
@Composable
fun rememberCellSize(fontSize: TextUnit): Size {
    val measurer = rememberTextMeasurer()
    val style = terminalTextStyle(fontSize)
    return remember(style) {
        val sample = measurer.measure(AnnotatedString("W".repeat(20)), style, softWrap = false, maxLines = 1)
        Size(sample.size.width / 20f, sample.size.height.toFloat())
    }
}

/**
 * Draws a terminal screen on one Compose canvas. The same renderer serves the small canvas preview
 * ([fit] = scale the whole screen into the workspace) and the focused terminal ([fit] = false, 1:1).
 * Each line is laid out once and reused while it stays unchanged.
 */
@Composable
fun TerminalCanvas(
    snapshot: ScreenSnapshot,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.sp,
    fit: Boolean = true,
    showCursor: Boolean = false,
    /** Selected cells, by absolute line (see [ScreenSnapshot.firstLine]), start before end. */
    selection: CellRange? = null,
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val style = terminalTextStyle(fontSize)
    val cell = rememberCellSize(fontSize)
    val cache = remember(style) { LineLayoutCache(measurer, style) }
    val layouts = remember(snapshot, style) { cache.layout(snapshot.lines) }

    Canvas(modifier.clipToBounds()) {
        drawRect(TaskerColors.terminalBackground)
        val naturalWidth = snapshot.size.columns * cell.width
        val naturalHeight = snapshot.size.rows * cell.height
        val factor = if (fit) min(size.width / naturalWidth, size.height / naturalHeight) else 1f
        withTransform({ scale(factor, factor, pivot = Offset.Zero) }) {
            selection?.let { drawSelection(it, snapshot, cell) }
            layouts.forEachIndexed { row, layout ->
                if (layout != null) drawText(layout, topLeft = Offset(0f, row * cell.height))
            }
            if (showCursor && snapshot.cursorVisible) {
                drawRect(
                    color = Color(0xB3E7EAF0),
                    topLeft = Offset(snapshot.cursorColumn * cell.width, snapshot.cursorRow * cell.height),
                    size = cell,
                )
            }
        }
    }
}

/** A translucent band over each selected row part. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSelection(range: CellRange, snapshot: ScreenSnapshot, cell: Size) {
    for (row in 0 until snapshot.lines.size) {
        val line = snapshot.firstLine + row
        if (line < range.start.line || line > range.end.line) continue
        val from = if (line == range.start.line) range.start.column else 0
        val to = if (line == range.end.line) range.end.column else snapshot.size.columns - 1
        if (to < from) continue
        drawRect(SELECTION, Offset(from * cell.width, row * cell.height), Size((to - from + 1) * cell.width, cell.height))
    }
}

private val SELECTION = Color(0x664C8DF6)

private fun terminalTextStyle(fontSize: TextUnit) =
    TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize, color = TaskerColors.terminalForeground)

/** Reuses text layouts for lines that did not change between snapshots. */
private class LineLayoutCache(private val measurer: TextMeasurer, private val style: TextStyle) {
    private var cache = HashMap<ScreenLine, TextLayoutResult>()

    fun layout(lines: List<ScreenLine>): List<TextLayoutResult?> {
        val next = HashMap<ScreenLine, TextLayoutResult>(lines.size * 2)
        val result = lines.map { line ->
            if (line.runs.isEmpty() || line.text.isBlank() && line.runs.all { it.background == DEFAULT_BG }) {
                null
            } else {
                (cache[line] ?: measurer.measure(annotate(line), style, softWrap = false, maxLines = 1))
                    .also { next[line] = it }
            }
        }
        cache = next
        return result
    }

    private fun annotate(line: ScreenLine): AnnotatedString = AnnotatedString.Builder().apply {
        for (run in line.runs) {
            val start = length
            append(run.text)
            addStyle(
                SpanStyle(
                    color = Color(run.foreground),
                    background = if (run.background == DEFAULT_BG) Color.Unspecified else Color(run.background),
                    fontWeight = if (run.bold) FontWeight.Bold else null,
                    fontStyle = if (run.italic) FontStyle.Italic else null,
                    textDecoration = if (run.underline) TextDecoration.Underline else null,
                ),
                start,
                length,
            )
        }
    }.toAnnotatedString()

    private companion object {
        val DEFAULT_BG = TaskerColors.terminalBackground.toArgb()
    }
}
