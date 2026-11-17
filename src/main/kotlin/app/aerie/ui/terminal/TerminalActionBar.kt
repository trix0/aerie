package app.aerie.ui.terminal

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.shadow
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
 * The project's action buttons for terminal [id], in their own box under the open terminal's title: pictures only (or
 * the name's first letter), the name and what the button does showing on hover. The box takes the whole width and the
 * buttons wrap onto more lines when there are many. A command that is still running is dimmed, marked with a dot, and
 * cannot be pressed again until it ends. Nothing shows when the project has no buttons.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TerminalActionBar(id: TerminalId, modifier: Modifier = Modifier) {
    val bar = LocalTerminalActions.current
    if (bar.actions.isEmpty()) return
    val buttonSize = 30.dp
    val iconSize = 20.dp
    FlowRow(
        modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AerieColors.surface)
            .border(1.dp, AerieColors.divider, RoundedCornerShape(8.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (action in bar.actions) {
            val running = bar.isRunning(id, action)
            val what = when (action.kind) {
                TerminalAction.Kind.Type -> "Types: ${action.text.trim()}"
                TerminalAction.Kind.Run -> "Runs: ${action.text.trim()}"
                TerminalAction.Kind.Script -> "Runs the script ${action.scriptName} in the terminal" + action.text.trim().let { if (it.isEmpty()) "" else " ($it)" }
            }
            val hover = remember { MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            TooltipArea(
                tooltip = {
                    Column(
                        Modifier.widthIn(max = 320.dp).shadow(8.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp))
                            .background(AerieColors.surface).border(1.dp, AerieColors.divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        BasicText(action.name.ifBlank { "Button" }, style = TextStyle(color = AerieColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
                        BasicText(if (running) "Running…" else what, style = TextStyle(color = AerieColors.textMuted, fontSize = 11.sp), maxLines = 3)
                    }
                },
                delayMillis = 250,
            ) {
                Box(
                    Modifier
                        .size(buttonSize)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (hovered && !running) AerieColors.hover else Color.Transparent)
                        .hoverable(hover)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .onPrimaryClick { if (!running) bar.press(id, action) }
                        .alpha(if (running) 0.5f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    ActionIcon(action, bar.iconFile, iconSize)
                    if (running) {
                        Box(Modifier.align(Alignment.BottomEnd).padding(2.dp).size(5.dp).clip(RoundedCornerShape(50)).background(AerieColors.working))
                    }
                }
            }
        }
    }
}
