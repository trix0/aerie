package app.aerie.ui.canvas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import app.aerie.ui.common.ScrollBar
import app.aerie.ui.common.openLink
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.Edges
import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.NoteCursor
import app.aerie.canvas.domain.NoteText
import app.aerie.canvas.domain.Workspace
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.isMac
import app.aerie.ui.common.onPrimaryClick
import app.aerie.ui.common.primaryModifierLabel

/** Callbacks from a note to the canvas screen, which maps them to use cases. Those that move the cursor return where. */
class NoteActions(
    /** Header drag: where the note's top-left would be without snapping. */
    val onDragTo: (WorldPoint) -> Unit,
    /** Edge/corner drag: start rectangle, moving edges, total movement. */
    val onResize: (WorldRect, Edges, Float, Float) -> Unit,
    val onGestureEnd: () -> Unit,
    val onFront: () -> Unit,
    /** Typing in the note's title. */
    val onRename: (String) -> Unit,
    /** Opens a task's details (title and description). */
    val onOpenDetails: (ChecklistItem) -> Unit,
    /** Typing in a text block or an item. */
    val onEditBlock: (NoteItemId, String) -> Unit,
    /** Turns lines first to last of a text block (with its current text) into items, one per line. */
    val onLineToItem: (NoteItemId, String, Int, Int) -> NoteCursor?,
    /** Turns an item back into a line of text; true: a bulleted one. */
    val onItemToText: (NoteItemId, Boolean) -> NoteCursor?,
    /** The same for several items (the selected tasks). */
    val onItemsToText: (List<NoteItemId>, Boolean) -> NoteCursor?,
    /** Enter on an item: a new empty item after it. */
    val onNewItemAfter: (NoteItemId) -> NoteItemId?,
    val onRemoveItem: (NoteItemId) -> NoteCursor?,
    /** Drag on a task's handle: it moves to that position among the note's tasks. */
    val onMoveItem: (NoteItemId, Int) -> Unit,
    val onToggleItem: (NoteItemId, Boolean) -> Unit,
    /** "Start" on an unlinked item: New workspace with the item's text as the task. */
    val onStartItem: (ChecklistItem) -> Unit,
    val onUnlinkItem: (NoteItemId) -> Unit,
    /** A linked item's status was clicked: bring its workspace on screen. */
    val onShowWorkspace: (TerminalId) -> Unit,
    val onDelete: () -> Unit,
    val onContextMenu: () -> Unit,
)

/**
 * Where the user last was in the note: a block, its text as typed, and the line of the cursor in it; [line] to
 * [lastLine] are the lines the selection covers (just the cursor's line when nothing is selected).
 */
private data class Caret(val block: NoteItemId, val isItem: Boolean, val text: String, val line: Int, val offset: Int, val lastLine: Int = line)

/**
 * A sticky note: an optional title, then free text with checklist items (tasks) anywhere in it. Header: drag to move,
 * "☐ Task" turns the current line (or the selected lines) into items, or an item back; "• List" toggles bullets on the
 * selected lines, or turns a task into a bulleted line; ✕ deletes. Items linked to a
 * workspace show its live status instead of a tick box; ≡ next to every task (highlighted when it has a description)
 * opens its title and description. Resize from any edge or corner.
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
    var editingTitle by remember { mutableStateOf(false) }
    var caret by remember { mutableStateOf<Caret?>(null) }
    var focusRequest by remember { mutableStateOf<NoteCursor?>(null) }
    var bulletRequest by remember { mutableStateOf<NoteItemId?>(null) }
    val shape = RoundedCornerShape(10.dp)
    val waiting = note.items.any { item -> item.workspace?.let { statuses[it]?.status } == SessionStatus.NeedsInput }

    fun lastSpot(): Caret {
        val last = currentNote.blocks.last()
        val text = last.text
        return Caret(last.id, last is ChecklistItem, text, text.count { it == '\n' }, text.length)
    }

    // The block may have changed since (e.g. it was split), so only use the caret while its block still exists.
    fun spot(): Caret = caret?.takeIf { c -> currentNote.block(c.block) != null } ?: lastSpot()

    // Tasks picked with Shift+click (in note order); ☐ Task and • List then act on all of them.
    var picked by remember { mutableStateOf(emptySet<NoteItemId>()) }
    var pickAnchor by remember { mutableStateOf<NoteItemId?>(null) }
    fun pickedInOrder() = currentNote.items.map { it.id }.filter { it in picked }

    /** Shift+click on a task: selects the tasks from the last one clicked (or the one being edited) to [item]. */
    fun pickTo(item: NoteItemId) {
        val ids = currentNote.items.map { it.id }
        val from = (pickAnchor ?: caret?.takeIf { it.isItem }?.block)?.takeIf { it in ids } ?: item
        val (a, b) = ids.indexOf(from) to ids.indexOf(item)
        picked = ids.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
        pickAnchor = from
    }

    fun convertPicked(bullet: Boolean) {
        val ids = pickedInOrder()
        picked = emptySet()
        pickAnchor = null
        focusRequest = current.onItemsToText(ids, bullet)
    }

    fun toggleTask() {
        if (pickedInOrder().isNotEmpty()) return convertPicked(bullet = false)
        val c = spot()
        focusRequest = if (c.isItem) current.onItemToText(c.block, false) else current.onLineToItem(c.block, c.text, c.line, c.lastLine)
    }

    // Selected tasks, or a task: bulleted lines. On text: bullets on the selected lines (or off, when they all have one).
    fun toggleBullet() {
        if (pickedInOrder().isNotEmpty()) return convertPicked(bullet = true)
        val c = spot()
        if (c.isItem) focusRequest = current.onItemToText(c.block, true) else bulletRequest = c.block
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(AerieColors.note)
            .border(if (waiting) 2.dp else 1.dp, if (waiting) AerieColors.needsInput else AerieColors.noteBorder, shape)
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
                    .background(AerieColors.noteHeader)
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
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // The title sits where a workspace has its title: double-click to rename (a click when there is none).
                if (editingTitle) {
                    InlineTitleEditor(note.title, Modifier.weight(1f), 13) { title ->
                        editingTitle = false
                        if (title != null) current.onRename(title)
                    }
                } else {
                    BasicText(
                        note.title.ifEmpty { "Untitled · click to name" },
                        Modifier.weight(1f).pointerInput(note.title.isEmpty()) {
                            detectTapGestures(
                                onTap = { if (currentNote.title.isEmpty()) editingTitle = true },
                                onDoubleTap = { editingTitle = true },
                            )
                        },
                        style = TextStyle(
                            color = if (note.title.isEmpty()) AerieColors.noteMuted else AerieColors.text,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val done = note.items.count { it.done }
                val pickedCount = note.items.count { it.id in picked }
                if (note.items.isNotEmpty()) {
                    BasicText(
                        if (pickedCount > 0) "$pickedCount selected" else "$done/${note.items.size} done",
                        style = TextStyle(color = AerieColors.noteMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
                ToolbarButton("☐ Task", "Turn the line, or the selected lines, into tasks, or tasks back into text (${primaryModifierLabel}Shift+L; Shift+click selects tasks)") { toggleTask() }
                ToolbarButton("• List", "Bullets on the line or the selected lines, or turn tasks into bulleted lines (Shift+click selects tasks)") { toggleBullet() }
                CloseButton(if (confirmDelete) "Delete note?" else null) {
                    // An empty note goes at once; one with content asks for a second click.
                    if (confirmDelete || note.isEmpty) current.onDelete() else confirmDelete = true
                }
            }
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize()
                    // A click in the content without Shift ends a selection of tasks (the toolbar keeps it, to act on it).
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && !event.keyboardModifiers.isShiftPressed) {
                                    picked = emptySet()
                                    pickAnchor = null
                                }
                            }
                        }
                    }
                    .verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val keys = BlockKeys(
                    onCaret = { caret = it },
                    focusRequest = focusRequest,
                    onFocusDone = { focusRequest = null },
                    onToggleTask = { c -> caret = c; toggleTask() },
                )
                note.blocks.forEach { block ->
                    key(block.id.value) {
                        when (block) {
                            is NoteText -> TextBlock(
                                block,
                                placeholder = note.isEmpty && note.blocks.size == 1,
                                keys = keys,
                                bullet = bulletRequest == block.id,
                                onBulletDone = { bulletRequest = null },
                                onEdit = { current.onEditBlock(block.id, it) },
                                onTypedCheckbox = { text, line -> focusRequest = current.onLineToItem(block.id, text, line, line) },
                            )
                            is ChecklistItem -> {
                                val workspace = block.workspace?.let { workspaces[it] }
                                ChecklistRow(
                                    block, workspace, workspace?.let { statuses[it.id] }, keys, current,
                                    indexNow = { currentNote.items.indexOfFirst { it.id == block.id } },
                                    picked = block.id in picked,
                                    onShiftClick = { pickTo(block.id) },
                                    onMoveCursor = { focusRequest = it },
                                )
                            }
                        }
                    }
                }
                // Clicking below the content puts the cursor at the end.
                Spacer(
                    Modifier.fillMaxWidth().height(40.dp).onPrimaryClick {
                        val last = currentNote.blocks.last()
                        focusRequest = NoteCursor(last.id, last.text.length)
                    },
                )
            }
            ScrollBar(scroll, Modifier.matchParentSize())
            }
        }

        var startRect by remember { mutableStateOf(note.bounds) }
        EdgeHandles(
            markColor = AerieColors.noteMuted,
            onStart = { startRect = currentNote.bounds; current.onFront() },
            onDrag = { edges, dx, dy -> current.onResize(startRect, edges, dx, dy) },
            onEnd = { current.onGestureEnd() },
        )
    }
}

/** What every block field shares: reporting the caret, taking focus when asked, and the task shortcut. */
private class BlockKeys(
    val onCaret: (Caret) -> Unit,
    val focusRequest: NoteCursor?,
    val onFocusDone: () -> Unit,
    val onToggleTask: (Caret) -> Unit,
)

/**
 * The text of a block as the user is editing it. It follows [saved] whenever the saved text changed for another
 * reason than this field's own typing (a split, a merge, the API), and takes focus when [keys] asks for this block.
 */
@Composable
private fun rememberBlockValue(id: NoteItemId, saved: String, keys: BlockKeys, focus: FocusRequester, normalize: (String) -> String): BlockValue {
    val state = remember { BlockValue(TextFieldValue(saved), saved) }
    if (saved != state.sent) {
        state.value = TextFieldValue(saved, TextRange(state.value.selection.start.coerceAtMost(saved.length)))
        state.sent = saved
    }
    state.normalize = normalize
    LaunchedEffect(keys.focusRequest) {
        val request = keys.focusRequest ?: return@LaunchedEffect
        if (request.block != id) return@LaunchedEffect
        state.value = state.value.copy(selection = TextRange(request.offset.coerceIn(0, state.value.text.length)))
        focus.requestFocus()
        keys.onFocusDone()
    }
    return state
}

private class BlockValue(initial: TextFieldValue, var sent: String) {
    var value by mutableStateOf(initial)
    var normalize: (String) -> String = { it }

    /** Takes [new] as typed; returns true when the text changed (to be saved). */
    fun take(new: TextFieldValue): Boolean {
        val changed = new.text != value.text
        value = new
        if (changed) sent = normalize(new.text)
        return changed
    }
}

private fun lineOf(text: String, offset: Int) = text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' }

/** Free text between items. Enter continues a bulleted line, typing `[] ` at the start of a line makes it a task. */
@Composable
private fun TextBlock(
    block: NoteText,
    placeholder: Boolean,
    keys: BlockKeys,
    bullet: Boolean,
    onBulletDone: () -> Unit,
    onEdit: (String) -> Unit,
    onTypedCheckbox: (String, Int) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val state = rememberBlockValue(block.id, block.text, keys, focus) { it.take(Note.MAX_TEXT) }
    val links = rememberNoteLinks()
    var focused by remember { mutableStateOf(false) }

    fun caret() = state.value.let { v ->
        val lines = selectedLines(v.text, v.selection.start, v.selection.end)
        Caret(block.id, false, v.text, lines.first, v.selection.start, lines.last)
    }

    fun update(new: TextFieldValue) {
        if (state.take(new)) onEdit(new.text)
        if (focused) keys.onCaret(caret())
    }

    LaunchedEffect(bullet) {
        if (!bullet) return@LaunchedEffect
        val v = state.value
        val edit = toggleBullets(v.text, v.selection.start, v.selection.end)
        update(TextFieldValue(edit.text, TextRange(edit.start, edit.end)))
        runCatching { focus.requestFocus() } // the toolbar click may have taken it
        onBulletDone()
    }

    Box {
        if (placeholder && state.value.text.isEmpty()) {
            BasicText("Write something… (☐ Task for a checklist)", style = noteTextStyle.copy(color = AerieColors.noteMuted))
        }
        BasicTextField(
            value = state.value,
            onValueChange = { new ->
                val line = lineOf(new.text, new.selection.start)
                val lineText = new.text.split('\n').getOrElse(line) { "" }
                val box = CHECKBOX_PREFIXES.firstOrNull { lineText.startsWith(it) }
                when {
                    box != null && new.text.length > state.value.text.length -> {
                        val start = new.text.split('\n').take(line).sumOf { it.length + 1 }
                        val text = new.text.removeRange(start, start + box.length)
                        state.take(new.copy(text = text))
                        onTypedCheckbox(text, line)
                    }
                    lineText == "- " && new.text.length > state.value.text.length -> {
                        // "- " at the start of a line becomes a bullet.
                        val start = new.selection.start - 2
                        update(TextFieldValue(new.text.replaceRange(start, start + 2, BULLET), TextRange(start + BULLET.length)))
                    }
                    else -> update(new)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .noteLinkClicks(links, state.value.text)
                .focusRequester(focus)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) keys.onCaret(caret())
                }
                .onPreviewKeyEvent { e ->
                    when {
                        e.isTaskShortcut() -> { keys.onToggleTask(caret()); true }
                        e.type == KeyEventType.KeyDown && e.key == Key.Enter && !e.isShiftPressed -> {
                            val next = continueBullet(state.value) ?: return@onPreviewKeyEvent false
                            update(next)
                            true
                        }
                        else -> false
                    }
                },
            textStyle = noteTextStyle,
            visualTransformation = links.transformation,
            onTextLayout = { links.layout = it },
            cursorBrush = SolidColor(AerieColors.accent),
        )
    }
}

/** One checklist item: tick box (or the linked workspace's status), its editable text, and hover actions. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChecklistRow(
    item: ChecklistItem,
    workspace: Workspace?,
    status: StatusInfo?,
    keys: BlockKeys,
    actions: NoteActions,
    /** Where this task is among the note's tasks right now. */
    indexNow: () -> Int,
    /** Selected with Shift+click, for ☐ Task or • List on several tasks. */
    picked: Boolean,
    onShiftClick: () -> Unit,
    onMoveCursor: (NoteCursor?) -> Unit,
) {
    val currentShiftClick by rememberUpdatedState(onShiftClick)
    var hovered by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var rowHeight by remember { mutableStateOf(1) }
    val focus = remember { FocusRequester() }
    val state = rememberBlockValue(item.id, item.text, keys, focus, Note::cleanItemText)
    val links = rememberNoteLinks()
    var focused by remember { mutableStateOf(false) }
    val currentActions by rememberUpdatedState(actions)
    val currentIndex by rememberUpdatedState(indexNow)

    fun caret() = Caret(item.id, true, state.value.text, 0, state.value.selection.start)

    Row(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { rowHeight = it.height.coerceAtLeast(1) }
            .clip(RoundedCornerShape(4.dp))
            .background(
                when {
                    moving -> AerieColors.accent.copy(alpha = 0.14f)
                    picked -> AerieColors.accent.copy(alpha = 0.22f)
                    hovered -> Color.White.copy(alpha = 0.04f)
                    else -> Color.Transparent
                },
            )
            // Shift+click anywhere on the task selects it (and the ones up to it), before its text field sees the click.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press && event.buttons.isPrimaryPressed && event.keyboardModifiers.isShiftPressed) {
                            event.changes.forEach { it.consume() }
                            currentShiftClick()
                        }
                    }
                }
            }
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Drag handle: up or down moves the task, one place per row height (from where the drag started).
        BasicText(
            "⠿",
            Modifier
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(item.id) {
                    // Positions are relative to this row, which itself moves as the task moves: the summed movement
                    // is the pointer's movement minus the row's, so the target is counted from where the row is now.
                    var total = 0f
                    var placed = -1
                    detectDragGestures(
                        onDragStart = { placed = currentIndex(); total = 0f; moving = true },
                        onDragEnd = { moving = false },
                        onDragCancel = { moving = false },
                    ) { change, amount ->
                        change.consume()
                        total += amount.y
                        val now = currentIndex()
                        val target = (now + (total / rowHeight).roundToInt()).coerceAtLeast(0)
                        if (target != now && target != placed) {
                            placed = target
                            currentActions.onMoveItem(item.id, target)
                        }
                    }
                },
            style = TextStyle(color = AerieColors.noteMuted.copy(alpha = if (hovered || moving) 1f else 0.5f), fontSize = 13.sp),
        )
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
                    style = TextStyle(color = AerieColors.of(s), fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        } else {
            BasicText(
                if (item.done) "☑" else "☐",
                Modifier.onPrimaryClick { actions.onToggleItem(item.id, !item.done) },
                style = TextStyle(color = if (item.done) AerieColors.working else AerieColors.noteMuted, fontSize = 15.sp),
            )
        }
        BasicTextField(
            value = state.value,
            onValueChange = { new ->
                if (state.take(new)) actions.onEditBlock(item.id, new.text)
                if (focused) keys.onCaret(caret())
            },
            modifier = Modifier
                .weight(1f)
                .width(10.dp)
                .noteLinkClicks(links, state.value.text)
                .focusRequester(focus)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) keys.onCaret(caret())
                }
                .onPreviewKeyEvent { e ->
                    if (e.isTaskShortcut()) {
                        keys.onToggleTask(caret())
                        return@onPreviewKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val v = state.value
                    when {
                        // Enter starts the next task; on an empty task it ends the list.
                        e.key == Key.Enter -> {
                            if (v.text.isBlank()) onMoveCursor(actions.onItemToText(item.id, false))
                            else onMoveCursor(actions.onNewItemAfter(item.id)?.let { NoteCursor(it, 0) })
                            true
                        }
                        // Backspace on an empty task removes it; at the start of one it turns it into text.
                        e.key == Key.Backspace && v.text.isEmpty() -> { onMoveCursor(actions.onRemoveItem(item.id)); true }
                        e.key == Key.Backspace && v.selection.collapsed && v.selection.start == 0 -> {
                            onMoveCursor(actions.onItemToText(item.id, false))
                            true
                        }
                        else -> false
                    }
                },
            singleLine = true,
            visualTransformation = links.transformation,
            onTextLayout = { links.layout = it },
            textStyle = noteTextStyle.copy(
                color = if (item.done) AerieColors.noteMuted else AerieColors.text,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
            ),
            cursorBrush = SolidColor(AerieColors.accent),
        )
        if (item.url.isNotBlank()) {
            SmallAction("↗", AerieColors.accent, "Open ${item.url}") { openLink(item.url) }
        }
        if (item.text.isNotBlank()) {
            // Always there and always the same, so the details are easy to find; brighter when they hold something.
            val hasDetails = item.description.isNotBlank() || item.result.isNotBlank() || item.url.isNotBlank()
            SmallAction("ⓘ", if (hasDetails) AerieColors.accent else AerieColors.noteMuted, "Details: description, link, result") {
                actions.onOpenDetails(item)
            }
        }
        if (hovered) {
            if (workspace == null) {
                if (item.text.isNotBlank()) SmallAction("Start", AerieColors.accent) { actions.onStartItem(item) }
            } else {
                SmallAction("Unlink", AerieColors.textMuted) { actions.onUnlinkItem(item.id) }
            }
            SmallAction("✕", AerieColors.error) { onMoveCursor(actions.onRemoveItem(item.id)) }
        }
    }
}

private fun KeyEvent.isTaskShortcut(): Boolean =
    type == KeyEventType.KeyDown && key == Key.L && isShiftPressed && (if (isMac) isMetaPressed else isCtrlPressed)

/** Enter on a bulleted line: the next line gets a bullet too; on an empty bulleted line the bullet goes instead. */
private fun continueBullet(v: TextFieldValue): TextFieldValue? {
    if (!v.selection.collapsed) return null
    val start = v.text.lastIndexOf('\n', v.selection.start - 1) + 1
    val line = v.text.substring(start).substringBefore('\n')
    if (!line.startsWith(BULLET)) return null
    if (line == BULLET) {
        return TextFieldValue(v.text.removeRange(start, start + BULLET.length), TextRange(start))
    }
    val at = v.selection.start
    return TextFieldValue(v.text.substring(0, at) + "\n" + BULLET + v.text.substring(at), TextRange(at + 1 + BULLET.length))
}

/** Text after an edit, with the selection ([start] to [end]; equal: just the cursor). */
internal data class TextEdit(val text: String, val start: Int, val end: Int)

/** The range in [text] of the lines a selection from [selStart] to [selEnd] covers (one ending at a line's start leaves it out). */
private fun lineSpan(text: String, selStart: Int, selEnd: Int): Pair<Int, Int> {
    val lo = minOf(selStart, selEnd).coerceIn(0, text.length)
    var hi = maxOf(selStart, selEnd).coerceIn(0, text.length)
    if (hi > lo && text[hi - 1] == '\n') hi -= 1
    val first = text.lastIndexOf('\n', lo - 1) + 1
    val end = text.indexOf('\n', hi).let { if (it < 0) text.length else it }
    return first to end
}

/** The numbers (from 0) of the lines a selection from [selStart] to [selEnd] covers. */
internal fun selectedLines(text: String, selStart: Int, selEnd: Int): IntRange {
    val (first, end) = lineSpan(text, selStart, selEnd)
    val from = text.substring(0, first).count { it == '\n' }
    return from..from + text.substring(first, end).count { it == '\n' }
}

/**
 * "• List" on the lines a selection covers: when all of them (blank lines aside) have a bullet it goes, otherwise each
 * gets one. Just a cursor keeps its place in the line; a selection then spans the changed lines.
 */
internal fun toggleBullets(text: String, selStart: Int, selEnd: Int): TextEdit {
    val (first, end) = lineSpan(text, selStart, selEnd)
    val lines = text.substring(first, end).split('\n')
    val single = lines.size == 1
    val targets = lines.filter { single || it.isNotBlank() }
    val remove = targets.isNotEmpty() && targets.all { it.startsWith(BULLET) }
    val joined = lines.joinToString("\n") { line ->
        when {
            !single && line.isBlank() -> line
            remove -> line.removePrefix(BULLET)
            line.startsWith(BULLET) -> line
            else -> BULLET + line
        }
    }
    val result = text.substring(0, first) + joined + text.substring(end)
    if (single && selStart == selEnd) {
        val at = (selStart + if (remove) -BULLET.length else BULLET.length).coerceIn(first, first + joined.length)
        return TextEdit(result, at, at)
    }
    return TextEdit(result, first, first + joined.length)
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ToolbarButton(label: String, hint: String, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    TooltipArea(
        tooltip = {
            BasicText(
                hint,
                Modifier.clip(RoundedCornerShape(5.dp)).background(AerieColors.boardHeader).padding(horizontal = 8.dp, vertical = 4.dp),
                style = TextStyle(color = AerieColors.text, fontSize = 11.sp),
            )
        },
    ) { ToolbarLabel(label, hovered, { hovered = it }, onClick) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ToolbarLabel(label: String, hovered: Boolean, onHover: (Boolean) -> Unit, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (hovered) AerieColors.noteMuted.copy(alpha = 0.25f) else AerieColors.noteMuted.copy(alpha = 0.1f))
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Exit) { onHover(false) }
            .onPrimaryClick(onClick)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        style = TextStyle(color = AerieColors.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SmallAction(label: String, color: Color, hint: String? = null, onClick: () -> Unit) {
    val button = @Composable {
        BasicText(
            label,
            Modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.18f)).onPrimaryClick(onClick)
                .padding(horizontal = 6.dp, vertical = 1.dp),
            style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
    if (hint == null) button() else TooltipArea(tooltip = { Hint(hint) }) { button() }
}

@Composable
private fun Hint(text: String) {
    BasicText(
        text,
        Modifier.clip(RoundedCornerShape(5.dp)).background(AerieColors.boardHeader).padding(horizontal = 8.dp, vertical = 4.dp),
        style = TextStyle(color = AerieColors.text, fontSize = 11.sp),
    )
}

internal val noteTextStyle = TextStyle(color = AerieColors.text, fontSize = 13.sp, lineHeight = 18.sp)
private const val HEADER_HEIGHT = 30
private const val BULLET = Note.BULLET
private val CHECKBOX_PREFIXES = listOf("[] ", "[ ] ")
