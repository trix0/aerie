package app.aerie.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.sessions.application.SessionHandle
import app.aerie.sessions.domain.MouseInput
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.ui.canvas.PillButton
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.openLink
import app.aerie.ui.common.isMac
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt

/** A cell of a terminal's screen or history: [line] is absolute (see [ScreenSnapshot.firstLine]). */
data class CellPos(val line: Int, val column: Int) : Comparable<CellPos> {
    override fun compareTo(other: CellPos) = compareValuesBy(this, other, { it.line }, { it.column })
}

data class CellRange(val start: CellPos, val end: CellPos)

/** The text the user selected in an open terminal, kept by absolute line so it survives scrolling and new output. */
class TerminalSelection {
    private var anchor by mutableStateOf<CellPos?>(null)
    private var head by mutableStateOf<CellPos?>(null)

    /** The selected range, start before end; null when nothing (or a single click) is selected. */
    val range: CellRange?
        get() {
            val a = anchor ?: return null
            val h = head ?: return null
            if (a == h) return null
            return if (a <= h) CellRange(a, h) else CellRange(h, a)
        }

    internal fun start(at: CellPos) {
        anchor = at
        head = at
    }

    internal fun extend(to: CellPos) {
        head = to
    }

    internal fun select(line: Int, columns: IntRange) {
        anchor = CellPos(line, columns.first)
        head = CellPos(line, columns.last)
    }

    fun clear() {
        anchor = null
        head = null
    }

    /** Copies the selection of [handle]'s terminal to the clipboard and clears it; false when nothing is selected. */
    fun copy(handle: SessionHandle?): Boolean {
        val r = range ?: return false
        val text = handle?.text(r.start.line, r.start.column, r.end.line, r.end.column).orEmpty()
        if (text.isNotEmpty()) copyToClipboard(text)
        clear()
        return true
    }
}

/**
 * Whether [e] is the copy shortcut: Cmd+C on macOS; Ctrl+Shift+C, or Ctrl+C while text is selected, elsewhere (plain
 * Ctrl+C without a selection still interrupts the program, as in Windows Terminal).
 */
fun isCopy(e: KeyEvent, hasSelection: Boolean): Boolean =
    e.keyCode == KeyEvent.VK_C && if (isMac) e.isMetaDown else e.isControlDown && (e.isShiftDown || hasSelection)

/**
 * Shift+PgUp / Shift+PgDn: how many lines to scroll the history (up positive), a page less one line; null for other
 * keys. On the alternate screen (vim, less, TUIs) the program gets the keys instead.
 */
fun pageScroll(e: KeyEvent, view: ScreenSnapshot): Int? {
    if (!e.isShiftDown || e.isControlDown || e.isAltDown || e.isMetaDown || view.alternateScreen) return null
    val page = (view.size.rows - 1).coerceAtLeast(1)
    return when (e.keyCode) {
        KeyEvent.VK_PAGE_UP -> page
        KeyEvent.VK_PAGE_DOWN -> -page
        else -> null
    }
}

/** Shift, Ctrl, Alt, Cmd or AltGr pressed alone (the start of a shortcut). */
fun isModifierKey(e: KeyEvent): Boolean =
    e.keyCode == KeyEvent.VK_SHIFT || e.keyCode == KeyEvent.VK_CONTROL || e.keyCode == KeyEvent.VK_ALT ||
        e.keyCode == KeyEvent.VK_META || e.keyCode == KeyEvent.VK_ALT_GRAPH

/**
 * An open terminal the user works in: the mouse wheel scrolls its history ([onScroll], lines up), dragging selects
 * text ([selection]; held above or below the terminal it scrolls), a double-click selects a word, links are underlined: a
 * click asks before opening one, Ctrl+click (Cmd+click) opens it at once; a right-click copies the selection or else pastes ([onPaste]). While scrolled up, a bar tells
 * how far and leads back to the live screen ([onLive]). When the program asked for the mouse (htop, vim with mouse=a)
 * clicks, drags and the wheel go to it instead ([onMouse]); with Shift held they work as above.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InteractiveTerminal(
    view: ScreenSnapshot,
    handle: SessionHandle?,
    selection: TerminalSelection,
    fontSize: TextUnit,
    showCursor: Boolean,
    onScroll: (Int) -> Unit,
    onLive: () -> Unit,
    onPaste: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Clicks, drags and the wheel for a program that asked for the mouse ([ScreenSnapshot.mouseReporting]). */
    onMouse: (MouseInput) -> Unit = {},
) {
    val cell = rememberCellSize(fontSize)
    val currentView by rememberUpdatedState(view)
    val currentHandle by rememberUpdatedState(handle)
    val currentScroll by rememberUpdatedState(onScroll)
    val currentPaste by rememberUpdatedState(onPaste)
    val currentMouse by rememberUpdatedState(onMouse)
    val currentRules by rememberUpdatedState(LocalLinkRules.current)
    var wheel by remember { mutableStateOf(0f) }
    var lastClick by remember { mutableStateOf(Click(0, CellPos(-1, -1))) }
    var pendingLink by remember { mutableStateOf<String?>(null) }
    var overLink by remember { mutableStateOf(false) }

    /** The screen cell under [p], for the program (rows from the top of the screen). */
    fun mouseInput(action: MouseInput.Action, p: Offset, button: MouseInput.Button, modifiers: PointerKeyboardModifiers) = MouseInput(
        action,
        column = (p.x / cell.width).toInt().coerceIn(0, currentView.size.columns - 1),
        row = (p.y / cell.height).toInt().coerceIn(0, currentView.size.rows - 1),
        button = button,
        alt = modifiers.isAltPressed,
        ctrl = modifiers.isCtrlPressed,
    )

    fun cellAt(p: Offset, view: ScreenSnapshot) = CellPos(
        line = view.firstLine + (p.y / cell.height).toInt().coerceIn(0, view.size.rows - 1),
        column = (p.x / cell.width).toInt().coerceIn(0, view.size.columns - 1),
    )

    Box(modifier) {
        TerminalCanvas(
            view,
            Modifier
                .fillMaxSize()
                .onPointerEvent(PointerEventType.Scroll) { e ->
                    // A wheel notch is 1; touchpads send fractions, so they add up until a whole line (or notch, for a program).
                    val change = e.changes.first()
                    val reporting = currentView.mouseReporting && !e.keyboardModifiers.isShiftPressed
                    wheel += -change.scrollDelta.y * (if (reporting) 1f else LINES_PER_NOTCH)
                    val steps = wheel.roundToInt()
                    if (steps != 0) {
                        wheel -= steps
                        if (reporting) {
                            val action = if (steps > 0) MouseInput.Action.WheelUp else MouseInput.Action.WheelDown
                            repeat(abs(steps)) { currentMouse(mouseInput(action, change.position, MouseInput.Button.Left, e.keyboardModifiers)) }
                        } else {
                            currentScroll(steps)
                        }
                    }
                    e.changes.forEach { it.consume() }
                }
                .pointerInput(cell) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val buttons = currentEvent.buttons
                        val modifiers = currentEvent.keyboardModifiers
                        // The program asked for the mouse: it gets clicks and drags (Shift+drag still selects, as in xterm).
                        if (currentView.mouseReporting && !modifiers.isShiftPressed) {
                            // Except on a link (Claude Code takes the mouse too): a click there asks, Ctrl/Cmd+click opens.
                            val at = cellAt(down.position, currentView)
                            val link = linkAt(currentView.lines.getOrNull(at.line - currentView.firstLine)?.text.orEmpty(), at.column, currentRules)
                            if (link != null && buttons.isPrimaryPressed) {
                                if (if (isMac) modifiers.isMetaPressed else modifiers.isCtrlPressed) {
                                    openLink(link)
                                    return@awaitEachGesture
                                }
                                val up = waitForUpOrCancellation()
                                if (up != null && (up.position - down.position).getDistance() < CLICK_SLOP_PX) pendingLink = link
                                return@awaitEachGesture
                            }
                            val button = when {
                                buttons.isPrimaryPressed -> MouseInput.Button.Left
                                buttons.isSecondaryPressed -> MouseInput.Button.Right
                                buttons.isTertiaryPressed -> MouseInput.Button.Middle
                                else -> return@awaitEachGesture
                            }
                            currentMouse(mouseInput(MouseInput.Action.Press, down.position, button, modifiers))
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    currentMouse(mouseInput(MouseInput.Action.Release, change.position, button, modifiers))
                                    break
                                }
                                if (change.position != change.previousPosition) {
                                    currentMouse(mouseInput(MouseInput.Action.Drag, change.position, button, modifiers))
                                }
                            }
                            return@awaitEachGesture
                        }
                        if (buttons.isSecondaryPressed) {
                            if (!selection.copy(currentHandle)) clipboardText()?.let { currentPaste(it) }
                            return@awaitEachGesture
                        }
                        if (!buttons.isPrimaryPressed) return@awaitEachGesture
                        val at = cellAt(down.position, currentView)
                        val lineText = currentView.lines.getOrNull(at.line - currentView.firstLine)?.text.orEmpty()
                        // Ctrl+click (Cmd+click on macOS) opens a link, as in other terminals.
                        if (if (isMac) currentEvent.keyboardModifiers.isMetaPressed else currentEvent.keyboardModifiers.isCtrlPressed) {
                            linkAt(lineText, at.column, currentRules)?.let { openLink(it); return@awaitEachGesture }
                        }
                        // A second click on the same spot soon after the first selects the word there.
                        val now = down.uptimeMillis
                        if (now - lastClick.time < DOUBLE_CLICK_MILLIS && at == lastClick.cell) {
                            lastClick = Click(0, at)
                            wordAt(lineText, at.column)?.let { selection.select(at.line, it) }
                            return@awaitEachGesture
                        }
                        lastClick = Click(now, at)
                        selection.start(at)
                        var position = down.position
                        while (true) {
                            // Held above or below the terminal, the history scrolls on its own and the selection follows.
                            val event = withTimeoutOrNull(EDGE_SCROLL_MILLIS) { awaitPointerEvent() }
                            if (event != null) {
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                position = change.position
                            }
                            when {
                                position.y < 0 -> currentScroll(1)
                                position.y > size.height -> currentScroll(-1)
                                event == null -> continue
                            }
                            selection.extend(cellAt(position, currentView))
                        }
                        // A plain click (no drag) on a link asks before opening it.
                        if ((position - down.position).getDistance() < CLICK_SLOP_PX) {
                            linkAt(lineText, at.column, currentRules)?.let { url ->
                                selection.clear()
                                pendingLink = url
                            }
                        }
                    }
                }
                .onPointerEvent(PointerEventType.Move) { e ->
                    val p = e.changes.first().position
                    val at = cellAt(p, currentView)
                    overLink = linkAt(currentView.lines.getOrNull(at.line - currentView.firstLine)?.text.orEmpty(), at.column, currentRules) != null
                }
                .pointerHoverIcon(if (overLink) PointerIcon.Hand else PointerIcon.Text),
            fontSize = fontSize,
            fit = false,
            showCursor = showCursor,
            showLinks = true,
            selection = selection.range,
        )
        if (view.scrolledBack > 0) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(8.dp))
                    .background(AerieColors.boardHeader).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(
                    "↑ ${view.scrolledBack} lines up · scroll down or type to return",
                    style = TextStyle(color = AerieColors.textMuted, fontSize = 12.sp),
                )
                PillButton("Back to live", onLive)
            }
        }
        pendingLink?.let { url ->
            LinkConfirmation(
                url,
                onOpen = { openLink(url); pendingLink = null },
                onCopy = { copyToClipboard(url); pendingLink = null },
                onCancel = { pendingLink = null },
            )
        }
    }
}

/** Over the terminal: "Open this link?" with the address, Cancel, Copy link and Open. A click beside the card cancels. */
@Composable
private fun LinkConfirmation(url: String, onOpen: () -> Unit, onCopy: () -> Unit, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(AerieColors.canvas.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(10.dp)).background(AerieColors.boardHeader)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText("Open this link in your browser?", style = TextStyle(color = AerieColors.text, fontSize = 14.sp))
            BasicText(url, style = TextStyle(color = AerieColors.accent, fontSize = 12.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Cancel", onCancel, AerieColors.textMuted)
                PillButton("Copy link", onCopy)
                PillButton("Open ↗", onOpen)
            }
        }
    }
}

private const val LINES_PER_NOTCH = 3f
private const val DOUBLE_CLICK_MILLIS = 400L
private const val EDGE_SCROLL_MILLIS = 60L
private const val CLICK_SLOP_PX = 6f

private data class Click(val time: Long, val cell: CellPos)

fun copyToClipboard(text: String) {
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    } catch (_: Exception) {
        // The clipboard is busy (another app holds it); nothing to do.
    }
}
