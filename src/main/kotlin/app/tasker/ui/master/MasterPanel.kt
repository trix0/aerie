package app.tasker.ui.master

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SessionHandle
import app.tasker.sessions.domain.MouseInput
import app.tasker.sessions.domain.TerminalSize
import app.tasker.ui.canvas.Chip
import app.tasker.ui.canvas.PillButton
import app.tasker.ui.canvas.StatusDot
import app.tasker.ui.canvas.rememberView
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.settings.LocalTerminalFont
import app.tasker.ui.common.primaryModifierLabel
import app.tasker.ui.common.swallowPointer
import app.tasker.ui.terminal.CaptureTerminalKeys
import app.tasker.ui.terminal.InteractiveTerminal
import app.tasker.ui.terminal.TerminalSelection
import app.tasker.ui.terminal.isCopy
import app.tasker.ui.terminal.isModifierKey
import app.tasker.ui.terminal.pageScroll
import app.tasker.ui.terminal.isPrimary
import app.tasker.ui.terminal.rememberCellSize
import java.awt.Cursor
import java.awt.event.KeyEvent

/**
 * The project's master terminal, docked at the right edge of the window. Clicking into the terminal gives it the
 * keyboard ([hasKeyboard]: every key goes to it, Esc included) until the user clicks anywhere else. Its left edge can
 * be dragged to change its [width]. While it is shown, its PTY has the panel's size ([onResize]); [onUndock] is called
 * when it is hidden.
 */
@Composable
fun MasterPanel(
    projectName: String,
    presetName: String,
    handle: SessionHandle?,
    status: StatusInfo?,
    width: Dp,
    hasKeyboard: Boolean,
    onTakeKeyboard: () -> Unit,
    onSend: (String) -> Unit,
    onPaste: (String) -> Unit,
    onResize: (TerminalSize) -> Unit,
    /** Scrolls the history by this many lines (up positive). */
    onScroll: (Int) -> Unit,
    onLive: () -> Unit,
    /** Clicks, drags and the wheel for a program that asked for the mouse. */
    onMouse: (MouseInput) -> Unit,
    onWidthChange: (Dp) -> Unit,
    onRestart: () -> Unit,
    onHide: () -> Unit,
    /** Opens the master in its own window (e.g. on another monitor); the panel makes way meanwhile. */
    onPopOut: () -> Unit,
    onUndock: () -> Unit,
) {
    val view by rememberView(handle)
    val selection = remember(handle) { TerminalSelection() }
    val currentUndock by rememberUpdatedState(onUndock)
    val currentTakeKeyboard by rememberUpdatedState(onTakeKeyboard)
    DisposableEffect(Unit) { onDispose { currentUndock() } }
    if (hasKeyboard) {
        CaptureTerminalKeys(handle ?: Unit, onSend, onPaste) { e ->
            when {
                isCopy(e, selection.range != null) -> { selection.copy(handle); true }
                pageScroll(e, view) != null -> { onScroll(pageScroll(e, view)!!); true }
                isMasterShortcut(e) -> { onHide(); true }
                else -> { if (!isModifierKey(e)) selection.clear(); false }
            }
        }
    }

    Row(Modifier.width(width).fillMaxHeight().swallowPointer()) {
        ResizeEdge(width, onWidthChange)
        Column(
            Modifier.weight(1f).fillMaxHeight().background(TaskerColors.board).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusDot(status?.status, 10.dp)
                Column(Modifier.weight(1f)) {
                    BasicText(
                        "Master · $projectName",
                        style = TextStyle(color = TaskerColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        if (hasKeyboard) "Typing goes here · click outside to stop" else "Click the terminal to type · $presetName",
                        style = TextStyle(color = if (hasKeyboard) TaskerColors.accent else TaskerColors.textMuted, fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                status?.let { Chip(it.status.label, TaskerColors.of(it.status)) }
                PillButton("Restart", onRestart)
                PillButton("New window", onPopOut)
                PillButton("Hide", onHide)
            }
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, if (hasKeyboard) TaskerColors.accent else TaskerColors.boardBorder, RoundedCornerShape(8.dp))
                    .background(TaskerColors.terminalBackground)
                    .pointerInput(Unit) {
                        // Main pass: after the window's handler, which gives the keyboard back on every press.
                        awaitPointerEventScope {
                            while (true) {
                                if (awaitPointerEvent(PointerEventPass.Main).type == PointerEventType.Press) currentTakeKeyboard()
                            }
                        }
                    }
                    .padding(8.dp),
            ) {
                val fontSize = LocalTerminalFont.current.smaller
                val cell = rememberCellSize(fontSize)
                val columns = (constraints.maxWidth / cell.width).toInt().coerceAtLeast(20)
                val rows = (constraints.maxHeight / cell.height).toInt().coerceAtLeast(5)
                LaunchedEffect(handle, columns, rows) { onResize(TerminalSize(columns, rows)) }
                InteractiveTerminal(view, handle, selection, fontSize, showCursor = hasKeyboard, onScroll, onLive, onPaste, Modifier.fillMaxSize(), onMouse = onMouse)
            }
        }
    }
}

/**
 * [MASTER_SHORTCUT] shows and hides the master terminal. A letter key, since punctuation keys differ between
 * keyboard layouts.
 */
fun isMasterShortcut(e: KeyEvent): Boolean = isPrimary(e, KeyEvent.VK_M) && e.isShiftDown

val MASTER_SHORTCUT = "${primaryModifierLabel}Shift+M"

/** The panel's left edge: dragging it to the left makes the panel wider. */
@Composable
private fun ResizeEdge(width: Dp, onWidthChange: (Dp) -> Unit) {
    val density = LocalDensity.current
    val currentWidth by rememberUpdatedState(width)
    val currentChange by rememberUpdatedState(onWidthChange)
    Box(
        Modifier
            .width(5.dp)
            .fillMaxHeight()
            .background(TaskerColors.boardBorder)
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(Unit) {
                // Absolute: the width at drag start minus the total movement, never "old + delta" from a stale state.
                var start = 0.dp
                var moved = 0f
                detectHorizontalDragGestures(onDragStart = { start = currentWidth; moved = 0f }) { change, dx ->
                    change.consume()
                    moved += dx
                    currentChange(start - with(density) { moved.toDp() })
                }
            },
    )
}

/** The panel's narrowest and first width. */
val MASTER_MIN_WIDTH = 360.dp
val MASTER_DEFAULT_WIDTH = 560.dp
