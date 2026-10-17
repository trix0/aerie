package app.tasker.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.Board
import app.tasker.canvas.domain.Canvas
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.monitoring.domain.StatusSummary
import app.tasker.projects.domain.Project
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.TerminalId
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.onPrimaryClick

/**
 * The left sidebar: the project switcher on top, then the active project's boards with how many workspaces each
 * holds and what they are doing. Collapses to a narrow strip.
 */
@Composable
fun Sidebar(
    project: Project,
    canvas: Canvas,
    statuses: Map<TerminalId, StatusInfo>,
    collapsed: Boolean,
    notice: String?,
    onToggle: () -> Unit,
    onOpenProjectMenu: (Offset) -> Unit,
    onOpenSettings: () -> Unit,
    onShowBoard: (BoardId) -> Unit,
    onNewBoard: () -> Unit,
) {
    val summaries = canvas.boards.associate { board -> board.id to StatusSummary.of(board.workspaces.map { statuses[it.id]?.status }) }
    if (collapsed) {
        val waiting = summaries.values.sumOf { it.needsInput }
        Column(
            Modifier.width(44.dp).fillMaxHeight().background(TaskerColors.board).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton("»", onToggle)
            if (waiting > 0) {
                BasicText(
                    "$waiting",
                    Modifier.clip(RoundedCornerShape(8.dp)).background(TaskerColors.needsInput.copy(alpha = 0.2f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = TextStyle(color = TaskerColors.needsInput, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }
        return
    }

    Column(Modifier.width(SIDEBAR_WIDTH).fillMaxHeight().background(TaskerColors.board)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ProjectSwitcher(project, Modifier.weight(1f), onOpenProjectMenu)
            IconButton("⚙", onOpenSettings)
            IconButton("«", onToggle)
        }
        if (notice != null) {
            BasicText(
                notice,
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = TextStyle(color = TaskerColors.needsInput, fontSize = 12.sp),
            )
        }
        Divider()
        BasicText(
            "BOARDS",
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
            style = TextStyle(color = TaskerColors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
        )
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            canvas.boards.forEach { board -> BoardRow(board, summaries.getValue(board.id)) { onShowBoard(board.id) } }
        }
        HoverRow(onNewBoard) {
            BasicText("+  New board", style = TextStyle(color = TaskerColors.textMuted, fontSize = 13.sp))
        }
    }
}

@Composable
private fun ProjectSwitcher(project: Project, modifier: Modifier, onOpen: (Offset) -> Unit) {
    var below by remember { mutableStateOf(Offset.Zero) }
    HoverBox(
        modifier.onGloballyPositioned { below = it.boundsInWindow().bottomLeft }.clip(RoundedCornerShape(8.dp)),
        onClick = { onOpen(below) },
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    project.name,
                    Modifier.weight(1f, fill = false),
                    style = TextStyle(color = TaskerColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText("  ▾", style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp))
            }
            BasicText(
                if (project.repoPath == null) "No repository" else project.baseBranch?.let { "Base branch: $it" } ?: "No base branch",
                style = TextStyle(color = TaskerColors.textMuted, fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BoardRow(board: Board, summary: StatusSummary, onClick: () -> Unit) {
    HoverRow(onClick) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(board.tint?.let(TaskerColors::tint) ?: TaskerColors.textMuted))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            BasicText(
                board.title,
                style = TextStyle(color = TaskerColors.text, fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                summary.text,
                style = TextStyle(
                    color = summary.headline?.let(TaskerColors::of) ?: TaskerColors.textMuted,
                    fontSize = 11.sp,
                    fontWeight = if (summary.needsInput > 0) FontWeight.SemiBold else FontWeight.Normal,
                ),
            )
        }
        BasicText("${summary.total}", style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp))
    }
}

@Composable
private fun HoverRow(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    HoverBox(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(6.dp)), onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun IconButton(symbol: String, onClick: () -> Unit) {
    HoverBox(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)), onClick) {
        BasicText(symbol, Modifier.align(Alignment.Center), style = TextStyle(color = TaskerColors.textMuted, fontSize = 16.sp))
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HoverBox(modifier: Modifier, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        modifier
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .background(if (hovered) TaskerColors.accent.copy(alpha = 0.15f) else Color.Transparent)
            .onPrimaryClick(onClick),
        content = content,
    )
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(TaskerColors.boardBorder))

private val SIDEBAR_WIDTH = 248.dp
