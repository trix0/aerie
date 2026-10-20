package app.tasker.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.ui.common.TaskerColors
import app.tasker.ui.common.primaryModifierLabel
import app.tasker.ui.common.swallowPointer

/** Where a project stands on the way to its first agent; each step is ticked when done. */
data class GetStartedProgress(val hasRepository: Boolean, val hasBoard: Boolean, val hasWorkspace: Boolean)

/**
 * The first steps on a canvas without workspaces: add a repository, make a board, start an agent. Each step has its
 * button and is ticked once done; [onHide] hides the card for good (it can come back from the settings).
 */
@Composable
fun GetStarted(
    progress: GetStartedProgress,
    defaultAgent: String,
    onAddProject: () -> Unit,
    onCreateBoard: () -> Unit,
    onStartAgent: () -> Unit,
    onShowShortcuts: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .width(460.dp)
            .swallowPointer()
            .clip(shape)
            .background(TaskerColors.board)
            .border(1.dp, TaskerColors.boardBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BasicText("Get started", style = TextStyle(color = TaskerColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
        BasicText(
            "Each task gets its own terminal on its own git branch, so agents never step on each other's files.",
            style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp),
        )
        Step(
            1, progress.hasRepository, "Add your repository",
            "Pick a folder inside a git repository. Its workspaces get their own branches and worktrees.",
            "Add project…", onAddProject,
        )
        Step(
            2, progress.hasBoard, "Create a board",
            "Boards are the steps your work goes through, e.g. Running, Questions, Review.",
            "Create “Running”", onCreateBoard,
        )
        Step(
            3, progress.hasWorkspace, "Start an agent",
            "Give it a task; it runs $defaultAgent" + (if (progress.hasRepository) " on a new branch" else "") + ". You are told when it needs you.",
            "New workspace…", onStartAgent, enabled = progress.hasBoard,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                "F1 or ${primaryModifierLabel}/ shows every shortcut",
                Modifier.weight(1f),
                style = TextStyle(color = TaskerColors.textMuted, fontSize = 11.sp),
            )
            PillButton("Shortcuts", onShowShortcuts, TaskerColors.textMuted)
            Spacer(Modifier.width(8.dp))
            PillButton("Hide", onHide, TaskerColors.textMuted)
        }
    }
}

@Composable
private fun Step(number: Int, done: Boolean, title: String, detail: String, action: String, onAction: () -> Unit, enabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (done) TaskerColors.working.copy(alpha = 0.2f) else TaskerColors.boardHeader),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                if (done) "✓" else "$number",
                style = TextStyle(color = if (done) TaskerColors.working else TaskerColors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                title + if (done) "  ·  done" else "",
                style = TextStyle(color = if (done) TaskerColors.textMuted else TaskerColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            )
            BasicText(detail, style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp))
            if (!done && enabled) Box(Modifier.padding(top = 2.dp)) { PillButton(action, onAction) }
        }
    }
}
