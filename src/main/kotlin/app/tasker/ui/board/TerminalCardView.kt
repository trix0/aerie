package app.tasker.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.board.domain.TerminalCard
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.formatElapsed
import app.tasker.ui.common.onPrimaryClick
import app.tasker.ui.terminal.TerminalCanvas

/** A terminal tile: title bar (drag to move, double-click to rename), live preview (click to maximise). */
@Composable
fun TerminalCardView(
    card: TerminalCard,
    snapshot: ScreenSnapshot,
    status: StatusInfo?,
    now: Long,
    onOpen: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onRename: (String) -> Unit,
    onClose: () -> Unit,
    onRelaunch: () -> Unit,
) {
    val density = LocalDensity.current.density
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    var editing by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }

    val s = status?.status
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when (s) {
        SessionStatus.NeedsInput -> TaskerColors.needsInput
        SessionStatus.Error -> TaskerColors.error
        SessionStatus.Working -> TaskerColors.working.copy(alpha = 0.55f)
        else -> TaskerColors.cardBorder
    }
    val borderWidth = if (s == SessionStatus.NeedsInput || s == SessionStatus.Error) 2.dp else 1.dp

    Column(Modifier.fillMaxSize().clip(shape).background(TaskerColors.card).border(borderWidth, borderColor, shape)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .background(TaskerColors.areaHeader)
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { currentOnDragEnd() }, onDragCancel = { currentOnDragEnd() }) { change, amount ->
                        change.consume()
                        currentOnDrag(Offset(amount.x / density, amount.y / density))
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { editing = true }) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(s)
            if (editing) {
                InlineTitleEditor(card.title, Modifier.weight(1f), 13) { newTitle ->
                    editing = false
                    if (newTitle != null) onRename(newTitle)
                }
            } else {
                BasicText(
                    card.title,
                    Modifier.weight(1f),
                    style = TextStyle(color = TaskerColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (s == SessionStatus.NeedsInput) Chip("Needs input", TaskerColors.needsInput)
            BasicText(
                statusLabel(status, now),
                style = TextStyle(color = TaskerColors.textMuted, fontSize = 11.sp),
                maxLines = 1,
            )
            BasicText(
                if (confirmClose) "Close?" else "✕",
                Modifier.onPrimaryClick { if (confirmClose) onClose() else confirmClose = true }.padding(start = 4.dp),
                style = TextStyle(color = if (confirmClose) TaskerColors.error else TaskerColors.textMuted, fontSize = 12.sp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().onPrimaryClick { currentOnOpen() }) {
            TerminalCanvas(snapshot, Modifier.fillMaxSize(), fit = true)
            if (s == SessionStatus.Exited || s == SessionStatus.Error) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC0E1014)).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        if (s == SessionStatus.Exited) "Process exited (code 0)" else "Process stopped (code ${status?.exitCode ?: "?"})",
                        style = TextStyle(color = TaskerColors.text, fontSize = 12.sp),
                    )
                    Spacer(Modifier.height(6.dp))
                    PillButton("Relaunch", onRelaunch)
                }
            }
        }
    }
}

private fun statusLabel(info: StatusInfo?, now: Long): String = when (info?.status) {
    null -> "Starting"
    SessionStatus.Exited, SessionStatus.Error -> info.status.label
    else -> "${info.status.label} · ${formatElapsed(now - info.since)}"
}

@Composable
fun Chip(text: String, color: Color) {
    BasicText(
        text,
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun PillButton(text: String, onClick: () -> Unit, color: Color = TaskerColors.accent) {
    BasicText(
        text,
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.2f))
            .onPrimaryClick(onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    )
}

/** Single-line title editor: Enter saves, losing focus saves, empty input cancels. */
@Composable
fun InlineTitleEditor(initial: String, modifier: Modifier, fontSize: Int, onDone: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!finished) {
            finished = true
            onDone(text.trim().ifEmpty { null })
        }
    }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        modifier = modifier
            .width(10.dp)
            .focusRequester(focus)
            .onFocusChanged { if (it.isFocused) hadFocus = true else if (hadFocus) finish() },
        singleLine = true,
        textStyle = TextStyle(color = TaskerColors.text, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(TaskerColors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
