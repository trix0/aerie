package app.aerie.ui.terminal

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.projects.domain.TerminalAction
import app.aerie.shared.kernel.TerminalId
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.onPrimaryClick
import app.aerie.workspaces.application.RunTerminalAction
import org.jetbrains.skia.Image as SkiaImage
import java.io.File

/**
 * The project's terminal actions for the terminals drawn below, which are running, where their kept pictures are
 * ([iconFile]), and how to press one.
 */
class TerminalActions(
    val actions: List<TerminalAction>,
    val running: Set<RunTerminalAction.Running>,
    val iconFile: (String) -> File? = { null },
    val press: (TerminalId, TerminalAction) -> Unit,
) {
    fun isRunning(id: TerminalId, action: TerminalAction) = RunTerminalAction.Running(id, action.name) in running

    companion object {
        val None = TerminalActions(emptyList(), emptySet()) { _, _ -> }
    }
}

val LocalTerminalActions = staticCompositionLocalOf { TerminalActions.None }

/** The picture in [file], read once per file and change; null when it is missing or not a picture. */
@Composable
fun rememberPicture(file: File?): ImageBitmap? = remember(file?.path, file?.lastModified()) {
    file?.let {
        try {
            SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap()
        } catch (_: Exception) {
            null
        }
    }
}

/** A button's picture at [size], or the first letter of its name when it has none. */
@Composable
fun ActionIcon(action: TerminalAction, iconFile: (String) -> File?, size: Dp, color: Color = AerieColors.accent) {
    val picture = rememberPicture(action.icon.takeIf { it.isNotBlank() }?.let(iconFile))
    if (picture != null) {
        Image(picture, action.name, Modifier.size(size).clip(RoundedCornerShape(3.dp)), contentScale = ContentScale.Fit)
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            BasicText(action.letter, style = TextStyle(color = color, fontSize = (size.value * 0.75f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

/**
 * The project's action buttons for terminal [id]: pictures only when [compact] (the name shows on hover), else picture
 * and name. A command that is still running is dimmed and cannot be pressed again until it ends.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TerminalActionBar(id: TerminalId, compact: Boolean, modifier: Modifier = Modifier) {
    val bar = LocalTerminalActions.current
    if (bar.actions.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (action in bar.actions) {
            val running = bar.isRunning(id, action)
            val what = when (action.kind) {
                TerminalAction.Kind.Type -> "Types: ${action.text.trim()}"
                TerminalAction.Kind.Run -> "Runs: ${action.text.trim()}"
                TerminalAction.Kind.Script -> "Runs the script ${action.scriptName} in the terminal" + action.text.trim().let { if (it.isEmpty()) "" else " ($it)" }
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
                Row(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AerieColors.accent.copy(alpha = if (running) 0.08f else 0.16f))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .onPrimaryClick { if (!running) bar.press(id, action) }
                        .alpha(if (running) 0.6f else 1f)
                        .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 1.dp else 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ActionIcon(action, bar.iconFile, if (compact) 13.dp else 16.dp)
                    if (!compact) {
                        BasicText(
                            if (running) "${action.name}…" else action.name,
                            style = TextStyle(color = AerieColors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
