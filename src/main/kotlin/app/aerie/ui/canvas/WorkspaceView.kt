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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusInfo
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.formatElapsed
import app.aerie.ui.common.onPrimaryClick
import app.aerie.ui.common.swallowPointer
import app.aerie.ui.terminal.TerminalCanvas

/**
 * A terminal tile: title bar (drag to move, double-click to rename, − to collapse, ✕ to close),
 * live preview (click to maximise). Right-click opens its menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WorkspaceView(
    workspace: Workspace,
    snapshot: ScreenSnapshot,
    status: StatusInfo?,
    now: Long,
    /** Shown in its own window: the preview says so, and a click brings that window to the front ([onOpen]). */
    inOwnWindow: Boolean,
    /** Being closed right now: says so instead of its status, and cannot be closed again. */
    deleting: Boolean,
    /** Chosen with the arrow keys (Enter opens it): a thick accent outline. */
    selected: Boolean,
    onOpen: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onRename: (String) -> Unit,
    onClose: () -> Unit,
    onRelaunch: () -> Unit,
    onRetrySetup: () -> Unit,
    onToggleCollapse: () -> Unit,
    onContextMenu: () -> Unit,
    /** Why the last try to delete it failed (it stays, its terminal running again); null: none. */
    closeFailure: String? = null,
    onDismissCloseFailure: () -> Unit = {},
) {
    val density = LocalDensity.current.density
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnMenu by rememberUpdatedState(onContextMenu)
    var editing by remember { mutableStateOf(false) }

    // A workspace whose code is not in place has no terminal; an old status would be misleading.
    val s = status?.status.takeIf { workspace.canRun }
    val setup = workspace.setup
    val tint = workspace.tint?.let(AerieColors::tint)
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when {
        selected -> AerieColors.accent
        s == SessionStatus.NeedsInput -> AerieColors.needsInput
        s == SessionStatus.Error -> AerieColors.error
        setup is WorkspaceSetup.Failed || setup == WorkspaceSetup.Missing -> AerieColors.error.copy(alpha = 0.6f)
        s == SessionStatus.Working -> AerieColors.working.copy(alpha = 0.55f)
        else -> tint?.copy(alpha = 0.6f) ?: AerieColors.workspaceBorder
    }
    val borderWidth = if (selected) 4.dp else if (s == SessionStatus.NeedsInput || s == SessionStatus.Error) 2.dp else 1.dp

    Column(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(AerieColors.workspace)
            .border(borderWidth, borderColor, shape)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            currentOnMenu()
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(Workspace.COLLAPSED_HEIGHT.dp)
                .background(tint?.copy(alpha = 0.18f)?.compositeOver(AerieColors.boardHeader) ?: AerieColors.boardHeader)
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { currentOnDragEnd() }, onDragCancel = { currentOnDragEnd() }) { change, amount ->
                        change.consume()
                        currentOnDrag(Offset(amount.x / density, amount.y / density))
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { editing = true }) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Colour stripe on the left edge.
            Box(Modifier.width(4.dp).fillMaxHeight().background(tint ?: Color.Transparent))
            Row(
                Modifier.weight(1f).padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(if (setup is WorkspaceSetup.Failed || setup == WorkspaceSetup.Missing) SessionStatus.Error else s)
                if (editing) {
                    InlineTitleEditor(workspace.title, Modifier.weight(1f), 13) { newTitle ->
                        editing = false
                        if (newTitle != null) onRename(newTitle)
                    }
                } else {
                    // Only the title; where it runs (branch, folder) shows when hovering it.
                    TooltipArea(
                        tooltip = { WorkspaceWhere(workspace) },
                        modifier = Modifier.weight(1f),
                        delayMillis = 400,
                    ) {
                        BasicText(
                            workspace.title,
                            style = TextStyle(color = AerieColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (deleting) {
                    Chip("Deleting…", AerieColors.error)
                } else {
                    if (s == SessionStatus.NeedsInput) Chip("Needs input", AerieColors.needsInput)
                    if (workspace.canRun) ProgressLabel(workspace.id, maxWidth = 160.dp)
                    BasicText(statusLabel(workspace, status, now), style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp), maxLines = 1)
                }
            }
            IconButton(if (workspace.collapsed) "▸" else "−", onToggleCollapse)
            CloseButton(null, onClose) // while deleting it opens the dialog with Force delete, in case closing is stuck
            Spacer(Modifier.width(4.dp))
        }
        if (deleting && !workspace.collapsed) {
            Box(Modifier.weight(1f).fillMaxWidth().background(AerieColors.canvas.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText("Deleting…", style = TextStyle(color = AerieColors.error, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                    BasicText(
                        if (workspace.code?.ownedByAerie == true) "Stopping the terminal, removing its worktree and branch" else "Stopping the terminal and cleaning up",
                        style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp),
                    )
                }
            }
            return@Column
        }
        if (!workspace.collapsed && !workspace.canRun) {
            SetupPanel(workspace, onRetrySetup, onClose, Modifier.weight(1f).fillMaxWidth())
        } else if (!workspace.collapsed) {
            ProgressStrip(workspace.id)
            Box(Modifier.weight(1f).fillMaxWidth().onPrimaryClick { currentOnOpen() }) {
                androidx.compose.runtime.CompositionLocalProvider(app.aerie.ui.terminal.LocalTerminalTint provides workspace.terminalTint) {
                    TerminalCanvas(snapshot, Modifier.fillMaxSize(), fit = true)
                }
                if (inOwnWindow) {
                    Box(Modifier.fillMaxSize().background(AerieColors.canvas.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                        Chip("⧉ In its own window · click to show", AerieColors.accent)
                    }
                }
                if (closeFailure != null) {
                    // Over the terminal (running again): why closing failed, with the way out.
                    Column(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().background(AerieColors.canvas.copy(alpha = 0.92f))
                            .border(1.dp, AerieColors.error).swallowPointer().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText("⚠ Could not delete it", style = TextStyle(color = AerieColors.error, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
                        BasicText(closeFailure, style = TextStyle(color = AerieColors.text, fontSize = 11.sp), maxLines = 8, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PillButton("Try again or force delete…", onClose)
                            PillButton("Dismiss", onDismissCloseFailure)
                        }
                    }
                }
                if (s == SessionStatus.Exited || s == SessionStatus.Error) {
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(AerieColors.canvas.copy(alpha = 0.8f)).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BasicText(
                            if (s == SessionStatus.Exited) "Process exited (code 0)" else "Process stopped (code ${status?.exitCode ?: "?"})",
                            style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                        )
                        Spacer(Modifier.height(6.dp))
                        PillButton("Relaunch", onRelaunch)
                    }
                }
            }
        }
    }
}

/** The hover card on a workspace's title: its full title, branch and folder. */
@Composable
private fun WorkspaceWhere(workspace: Workspace) {
    val code = workspace.code
    Column(
        Modifier.clip(RoundedCornerShape(6.dp)).background(AerieColors.boardHeader).border(1.dp, AerieColors.workspaceBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(workspace.title, style = TextStyle(color = AerieColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
        val muted = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp)
        if (code != null) {
            val owner = if (code.ownedByAerie) "" else if (code.slug != null) " · made by the project's script" else " · external"
            BasicText("⎇ " + code.branch.ifEmpty { code.slug.orEmpty() } + owner, style = muted)
            BasicText(code.worktreePath, style = muted)
        } else {
            BasicText(workspace.config.workingDirectory.ifBlank { "~" }, style = muted)
        }
    }
}

/** In place of the preview while the workspace's worktree is being made, could not be made, or is gone. */
@Composable
private fun SetupPanel(workspace: Workspace, onRetry: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    val code = workspace.code
    val external = code?.ownedByAerie == false
    val (headline, detail) = when (val setup = workspace.setup) {
        WorkspaceSetup.Preparing -> (if (code?.slug != null) "The repository's script is making it…" else if (external) "Checking the folder…" else "Preparing the worktree…") to
            code?.let { if (external) it.worktreePath else "Branch ${it.branch} from ${it.baseBranch}" }
        WorkspaceSetup.Missing -> (if (external) "The folder is gone" else "The worktree folder is gone") to code?.worktreePath
        is WorkspaceSetup.Failed -> (if (code?.slug != null) "The script could not make it" else if (external) "Could not use the folder" else "Could not create the worktree") to setup.reason
        WorkspaceSetup.Ready -> return
    }
    Column(
        modifier.background(AerieColors.canvas).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val failed = workspace.setup != WorkspaceSetup.Preparing
        BasicText(
            (if (failed) "⚠ " else "") + headline,
            style = TextStyle(color = if (failed) AerieColors.error else AerieColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        )
        detail?.let {
            BasicText(it, style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (failed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (workspace.setup == WorkspaceSetup.Missing && !external) "Recreate" else "Retry", onRetry)
                PillButton("Remove", onRemove, AerieColors.error)
            }
        }
    }
}

private fun statusLabel(workspace: Workspace, info: StatusInfo?, now: Long): String = when {
    workspace.setup == WorkspaceSetup.Preparing -> "Preparing"
    workspace.setup == WorkspaceSetup.Missing -> "Missing"
    workspace.setup is WorkspaceSetup.Failed -> "Failed"
    else -> statusLabel(info, now)
}

private fun statusLabel(info: StatusInfo?, now: Long): String = when (info?.status) {
    null -> "Starting"
    SessionStatus.Exited, SessionStatus.Error -> info.status.label
    else -> "${info.status.label} · ${formatElapsed(now - info.since)}"
}

/** A 26×26 icon button with a hover background. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun IconButton(glyph: String, onClick: () -> Unit, hoverColor: Color = AerieColors.textMuted) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered) hoverColor.copy(alpha = 0.22f) else Color.Transparent)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onPrimaryClick(onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(glyph, style = TextStyle(color = AerieColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    }
}

/** A large, easy-to-hit ✕. When [confirmLabel] is set it shows that text instead, asking to click again. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CloseButton(confirmLabel: String?, onClick: () -> Unit) {
    if (confirmLabel == null) {
        IconButton("✕", onClick, hoverColor = AerieColors.error)
    } else {
        BasicText(
            confirmLabel,
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(AerieColors.error.copy(alpha = 0.2f))
                .onPrimaryClick(onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            style = TextStyle(color = AerieColors.error, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        )
    }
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
fun PillButton(text: String, onClick: () -> Unit, color: Color = AerieColors.accent) {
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
        textStyle = TextStyle(color = AerieColors.text, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(AerieColors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
