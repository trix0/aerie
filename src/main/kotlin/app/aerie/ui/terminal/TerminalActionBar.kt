package app.aerie.ui.terminal

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.projects.domain.TerminalAction
import app.aerie.shared.kernel.TerminalId
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.onPrimaryClick
import app.aerie.workspaces.application.RunTerminalAction

/** The project's terminal actions for the terminals drawn below, which are running, and how to press one. */
class TerminalActions(
    val actions: List<TerminalAction>,
    val running: Set<RunTerminalAction.Running>,
    val press: (TerminalId, TerminalAction) -> Unit,
) {
    fun isRunning(id: TerminalId, action: TerminalAction) = RunTerminalAction.Running(id, action.name) in running

    companion object {
        val None = TerminalActions(emptyList(), emptySet()) { _, _ -> }
    }
}

val LocalTerminalActions = staticCompositionLocalOf { TerminalActions.None }

/**
 * The project's action buttons for terminal [id]: icons only when [compact] (the name shows on hover), else icon and
 * name. A command that is still running shows "…" and cannot be pressed again until it ends.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TerminalActionBar(id: TerminalId, compact: Boolean, modifier: Modifier = Modifier) {
    val bar = LocalTerminalActions.current
    if (bar.actions.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (action in bar.actions) {
            val running = bar.isRunning(id, action)
            val label = when {
                compact -> if (running) "…" else action.badge
                running -> "${action.badge}  ${action.name}…"
                else -> "${action.badge}  ${action.name}"
            }
            val what = when (action.kind) {
                TerminalAction.Kind.Type -> "Types: ${action.text.trim()}"
                TerminalAction.Kind.Run -> "Runs: ${action.text.trim()}"
            }
            TooltipArea(
                tooltip = {
                    BasicText(
                        if (running) "${action.name} is running…" else "${action.name}\n$what",
                        Modifier.clip(RoundedCornerShape(6.dp)).background(AerieColors.boardHeader).padding(8.dp),
                        style = TextStyle(color = AerieColors.text, fontSize = 12.sp),
                    )
                },
                delayMillis = 300,
            ) {
                BasicText(
                    label,
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AerieColors.accent.copy(alpha = if (running) 0.08f else 0.16f))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .onPrimaryClick { if (!running) bar.press(id, action) }
                        .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 1.dp else 4.dp),
                    style = TextStyle(
                        color = AerieColors.accent.copy(alpha = if (running) 0.6f else 1f),
                        fontSize = if (compact) 12.sp else 12.sp, fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
