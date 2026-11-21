package app.aerie.ui.terminal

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
import app.aerie.sessions.domain.ScreenLine
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.StyledRun
import app.aerie.ui.common.AerieColors
import app.aerie.ui.settings.LocalTerminalFont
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
    /** Underline web links (the focused terminal, where they can be clicked). */
    showLinks: Boolean = false,
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val style = terminalTextStyle(fontSize)
    val cell = rememberCellSize(fontSize)
    val cache = remember(style) { LineLayoutCache(measurer, style) }
    val layouts = remember(snapshot, style) { cache.layout(snapshot.lines) }
    val rules = LocalLinkRules.current
    val links = remember(snapshot, showLinks, rules) { if (showLinks) snapshot.lines.map { linksOn(it, rules) } else emptyList() }
    // Where the terminal font puts its baseline in a cell. A line with a character the font lacks (Claude Code's `⏺`)
    // is laid out with a taller fallback font, which would push its text down over the link underline.
    val baseline = remember(style) {
        measurer.measure(AnnotatedString("W"), style, softWrap = false, maxLines = 1).firstBaseline
    }
    val background = terminalBackground

    Canvas(modifier.clipToBounds()) {
        drawRect(background)
        val naturalWidth = snapshot.size.columns * cell.width
        val naturalHeight = snapshot.size.rows * cell.height
        val factor = if (fit) min(size.width / naturalWidth, size.height / naturalHeight) else 1f
        withTransform({ scale(factor, factor, pivot = Offset.Zero) }) {
            selection?.let { drawSelection(it, snapshot, cell) }
            links.forEachIndexed { row, onRow ->
                for (link in onRow) {
                    val y = (row + 1) * cell.height - 1.5f
                    drawLine(
                        AerieColors.accent,
                        Offset(link.columns.first * cell.width, y),
                        Offset((link.columns.last + 1) * cell.width, y),
                        strokeWidth = 1.2f,
                    )
                }
            }
            layouts.forEachIndexed { row, pieces ->
                pieces?.forEach { piece ->
                    // A wide character is centred in its two cells, whatever width the font gives it.
                    val shift = if (piece.wide) (2 * cell.width - piece.layout.size.width) / 2 else 0f
                    val drop = baseline - piece.layout.firstBaseline
                    drawText(piece.layout, topLeft = Offset(piece.column * cell.width + shift, row * cell.height + drop))
                }
            }
            if (showCursor && snapshot.cursorVisible) {
                drawRect(
                    color = AerieColors.terminalForeground.copy(alpha = 0.7f),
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

/** The terminal font chosen in the settings ([LocalTerminalFont]), at [fontSize]. */
@Composable
private fun terminalTextStyle(fontSize: TextUnit) =
    TextStyle(fontFamily = LocalTerminalFont.current.family, fontSize = fontSize, color = AerieColors.terminalForeground)

/** Part of a line laid out on its own, starting at [column]; a [wide] piece is one character taking two cells. */
private class Piece(val column: Int, val layout: TextLayoutResult, val wide: Boolean = false)

/**
 * Reuses text layouts for lines that did not change between snapshots. A line is laid out in one piece; a line with
 * wide characters (CJK, emoji) in pieces placed at their cells, since fonts do not draw them exactly two cells wide.
 */
private class LineLayoutCache(private val measurer: TextMeasurer, private val style: TextStyle) {
    private var cache = HashMap<ScreenLine, List<Piece>>()

    fun layout(lines: List<ScreenLine>): List<List<Piece>?> {
        val next = HashMap<ScreenLine, List<Piece>>(lines.size * 2)
        val result = lines.map { line ->
            if (line.runs.isEmpty() || line.text.isBlank() && line.runs.all { it.background == DEFAULT_BG }) {
                null
            } else {
                (cache[line] ?: pieces(line)).also { next[line] = it }
            }
        }
        cache = next
        return result
    }

    private fun measure(text: AnnotatedString) = measurer.measure(text, style, softWrap = false, maxLines = 1)

    private fun pieces(line: ScreenLine): List<Piece> {
        if (!line.hasWideCharacters) return listOf(Piece(0, measure(annotate(line.runs.map { it to it.text }))))
        val pieces = ArrayList<Piece>()
        var narrow = ArrayList<Pair<StyledRun, String>>()
        var narrowStart = 0
        var column = 0
        fun flush() {
            if (narrow.isNotEmpty()) pieces += Piece(narrowStart, measure(annotate(narrow)))
            narrow = ArrayList()
        }
        for (run in line.runs) {
            val text = run.text
            var i = 0
            val chunk = StringBuilder()
            while (i < text.length) {
                val end = i + Character.charCount(text.codePointAt(i))
                val char = text.substring(i, end)
                if (char[0] == ScreenLine.WIDE_FILLER) {
                    i = end
                    continue
                }
                if (end < text.length && text[end] == ScreenLine.WIDE_FILLER) {
                    if (chunk.isNotEmpty()) narrow += run to chunk.toString()
                    chunk.clear()
                    flush()
                    pieces += Piece(column, measure(annotate(listOf(run to char))), wide = true)
                    column += 2
                    narrowStart = column
                } else {
                    if (narrow.isEmpty() && chunk.isEmpty()) narrowStart = column
                    chunk.append(char)
                    column += 1
                }
                i = end
            }
            if (chunk.isNotEmpty()) narrow += run to chunk.toString()
        }
        flush()
        return pieces
    }

    private fun annotate(parts: List<Pair<StyledRun, String>>): AnnotatedString = AnnotatedString.Builder().apply {
        for ((run, text) in parts) {
            val start = length
            append(text)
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

    /** The terminal scheme's own background: runs with it need no background drawn. */
    private val DEFAULT_BG get() = AerieColors.terminal.background
}
