package app.aerie.ui.canvas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.monitoring.domain.Progress
import app.aerie.shared.kernel.TerminalId
import app.aerie.ui.common.AerieColors

/** How far each workspace's agent says it is (`report_progress`), for the cards and terminal headers of a window. */
val LocalWorkspaceProgress = compositionLocalOf<Map<TerminalId, Progress>> { emptyMap() }

/** "3/7 · Writing tests" (a check mark once done); the whole step shows when hovering. Nothing if none was reported. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgressLabel(id: TerminalId, maxWidth: Dp = 180.dp, fontSize: Int = 11) {
    val progress = LocalWorkspaceProgress.current[id] ?: return
    val text = buildString {
        if (progress.finished) append("✓ ")
        append(progress.label)
        if (progress.step.isNotEmpty()) append(" · ").append(progress.step)
    }
    TooltipArea(tooltip = { ProgressTooltip(progress) }, delayMillis = 400) {
        BasicText(
            text,
            Modifier.widthIn(max = maxWidth),
            style = TextStyle(color = if (progress.finished) AerieColors.working else AerieColors.accent, fontSize = fontSize.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A thin bar filled to the share of steps done. */
@Composable
fun ProgressStrip(id: TerminalId, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    val progress = LocalWorkspaceProgress.current[id] ?: return
    Box(modifier.fillMaxWidth().height(height).background(AerieColors.workspaceBorder.copy(alpha = 0.5f))) {
        Box(
            Modifier.fillMaxWidth(progress.fraction.coerceIn(0f, 1f)).fillMaxHeight()
                .background(if (progress.finished) AerieColors.working else AerieColors.accent),
        )
    }
}

@Composable
private fun ProgressTooltip(progress: Progress) {
    Column(
        Modifier.clip(RoundedCornerShape(6.dp)).background(AerieColors.boardHeader)
            .border(1.dp, AerieColors.workspaceBorder, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        BasicText(
            "${progress.done} of ${progress.total} steps done",
            style = TextStyle(color = AerieColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        )
        if (progress.step.isNotEmpty()) BasicText(progress.step, style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp))
    }
}
