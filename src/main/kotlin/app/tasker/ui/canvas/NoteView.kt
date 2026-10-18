package app.tasker.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.ChecklistItem
import app.tasker.canvas.domain.Edges
import app.tasker.canvas.domain.Note
import app.tasker.canvas.domain.Workspace
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick
import kotlinx.coroutines.delay

/** Callbacks from a note to the canvas screen, which maps them to use cases. */
class NoteActions(
    /** Header drag: where the note's top-left would be without snapping. */
    val onDragTo: (WorldPoint) -> Unit,
    /** Edge/corner drag: start rectangle, moving edges, total movement. */
    val onResize: (WorldRect, Edges, Float, Float) -> Unit,
    val onGestureEnd: () -> Unit,
    val onFront: () -> Unit,
    val onEditText: (String) -> Unit,
    val onAddItem: (String) -> Unit,
    val onEditItem: (NoteItemId, String) -> Unit,
    val onToggleItem: (NoteItemId, Boolean) -> Unit,
    val onRemoveItem: (NoteItemId) -> Unit,
    /** "Start" on an unlinked item: New workspace with the item's text as the task. */
    val onStartItem: (ChecklistItem) -> Unit,
    val onUnlinkItem: (NoteItemId) -> Unit,
    /** A linked item's status was clicked: bring its workspace on screen. */
    val onShowWorkspace: (TerminalId) -> Unit,
    val onDelete: () -> Unit,
    val onContextMenu: () -> Unit,
)

/**
 * A sticky note: header (drag to move, ✕ to delete), free text, and a checklist. Items linked to a workspace show its
 * live status instead of a tick box. Resize from any edge or corner.
 */
@Composable
fun NoteView(
    note: Note,
    /** The workspaces linked items point to, by id (missing ones are not on this canvas any more). */
    workspaces: Map<TerminalId, Workspace>,
    statuses: Map<TerminalId, StatusInfo>,
    actions: NoteActions,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(actions)
    val currentNote by rememberUpdatedState(note)
    var confirmDelete by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val waiting = note.items.any { item -> item.workspace?.let { statuses[it]?.status } == SessionStatus.NeedsInput }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(TaskerColors.note)
            .border(if (waiting) 2.dp else 1.dp, if (waiting) TaskerColors.needsInput else TaskerColors.noteBorder, shape)
            // Like boards: right-click opens the note's menu, presses never reach the canvas underneath.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press) {
                            if (event.buttons.isSecondaryPressed && event.changes.none { it.isConsumed }) current.onContextMenu()
                            if (!event.buttons.isSecondaryPressed) current.onFront()
                        }
                        event.changes.forEach { if (it.pressed != it.previousPressed) it.consume() }
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(HEADER_HEIGHT.dp)
                    .background(TaskerColors.noteHeader)
                    .pointerInput(Unit) {
                        var start = WorldPoint(0f, 0f)
                        var total = Offset.Zero
                        detectDragGestures(
                            onDragStart = {
                                start = currentNote.bounds.origin
                                total = Offset.Zero
                            },
                            onDragEnd = { current.onGestureEnd() },
                            onDragCancel = { current.onGestureEnd() },
                        ) { change, amount ->
                            change.consume()
                            total += amount
                            current.onDragTo(WorldPoint(start.x + total.x / density, start.y + total.y / density))
                        }
                    }
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val done = note.items.count { it.done }
                BasicText(
                    if (note.items.isEmpty()) "Note" else "Note · $done/${note.items.size} done",
                    Modifier.weight(1f),
                    style = TextStyle(color = TaskerColors.noteMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                CloseButton(if (confirmDelete) "Delete note?" else null) {
                    // An empty note goes at once; one with content asks for a second click.
                    if (confirmDelete || (note.text.isBlank() && note.items.isEmpty())) current.onDelete() else confirmDelete = true
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                NoteText(note.text) { current.onEditText(it) }
                note.items.forEach { item ->
                    key(item.id.value) {
                        val workspace = item.workspace?.let { workspaces[it] }
                        ChecklistRow(item, workspace, workspace?.let { statuses[it.id] }, current)
                    }
                }
                NewItemField { current.onAddItem(it) }
            }
        }

        var startRect by remember { mutableStateOf(note.bounds) }
        EdgeHandles(
            markColor = TaskerColors.noteMuted,
            onStart = { startRect = currentNote.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}

/** The note's free text. Typing is saved shortly after it stops, and when the field loses focus. */
@Composable
private fun NoteText(saved: String, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(saved) }
    var focused by remember { mutableStateOf(false) }
    val save by rememberUpdatedState(onSave)
    // Changes from elsewhere (e.g. the API) show up unless the user is typing here.
    LaunchedEffect(saved) { if (!focused) text = saved }
    LaunchedEffect(text) {
        if (text.trimEnd() == saved) return@LaunchedEffect
        delay(SAVE_DELAY_MS)
        save(text)
    }
    Box {
        if (text.isEmpty()) BasicText("Write something…", style = noteTextStyle.copy(color = TaskerColors.noteMuted))
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().onFocusChanged {
                if (focused && !it.isFocused && text.trimEnd() != saved) save(text)
                focused = it.isFocused
            },
            textStyle = noteTextStyle,
            cursorBrush = SolidColor(TaskerColors.accent),
        )
    }
}

/** One checklist line: tick box (or the linked workspace's status), text (click to edit), and hover actions. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChecklistRow(item: ChecklistItem, workspace: Workspace?, status: StatusInfo?, actions: NoteActions) {
    var hovered by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.04f) else Color.Transparent)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (workspace != null) {
            // Linked: the workspace's live status, never a tick. Click to bring the workspace on screen.
            val s = status?.status.takeIf { workspace.canRun }
            Row(
                Modifier.clip(RoundedCornerShape(4.dp)).onPrimaryClick { actions.onShowWorkspace(workspace.id) }.padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusDot(s, 9.dp)
                BasicText(
                    if (workspace.canRun) s?.label ?: "Starting" else "Preparing",
                    style = TextStyle(color = TaskerColors.of(s), fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        } else {
            BasicText(
                if (item.done) "☑" else "☐",
                Modifier.onPrimaryClick { actions.onToggleItem(item.id, !item.done) },
                style = TextStyle(color = if (item.done) TaskerColors.working else TaskerColors.noteMuted, fontSize = 15.sp),
            )
        }
        if (editing) {
            ItemEditor(item.text, Modifier.weight(1f)) { text ->
                editing = false
                if (text != null) actions.onEditItem(item.id, text)
            }
        } else {
            BasicText(
                item.text,
                Modifier.weight(1f).pointerInput(Unit) { detectTapGestures(onTap = { editing = true }) },
                style = noteTextStyle.copy(
                    color = if (item.done) TaskerColors.noteMuted else TaskerColors.text,
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hovered && !editing) {
            if (workspace == null) {
                SmallAction("Start", TaskerColors.accent) { actions.onStartItem(item) }
            } else {
                SmallAction("Unlink", TaskerColors.textMuted) { actions.onUnlinkItem(item.id) }
            }
            SmallAction("✕", TaskerColors.error) { actions.onRemoveItem(item.id) }
        }
    }
}

/** Edits an item in place: Enter or leaving the field saves; an empty text keeps the old one. */
@Composable
private fun ItemEditor(initial: String, modifier: Modifier, onDone: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!finished) {
            finished = true
            onDone(text.trim().takeIf { it.isNotEmpty() && it != initial })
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
        textStyle = noteTextStyle,
        cursorBrush = SolidColor(TaskerColors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** "+ Add an item": Enter adds the line and keeps the field ready for the next one. */
@Composable
private fun NewItemField(onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val add = {
        if (text.isNotBlank()) onAdd(text)
        text = ""
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText("+", style = TextStyle(color = TaskerColors.noteMuted, fontSize = 15.sp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) BasicText("Add an item…", style = noteTextStyle.copy(color = TaskerColors.noteMuted))
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = noteTextStyle,
                cursorBrush = SolidColor(TaskerColors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
        }
    }
}

@Composable
private fun SmallAction(label: String, color: Color, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.18f)).onPrimaryClick(onClick)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
    )
}

private val noteTextStyle = TextStyle(color = TaskerColors.text, fontSize = 13.sp, lineHeight = 18.sp)
private const val HEADER_HEIGHT = 30
private const val SAVE_DELAY_MS = 500L
