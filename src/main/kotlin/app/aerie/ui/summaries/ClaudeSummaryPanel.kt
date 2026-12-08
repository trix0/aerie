package app.aerie.ui.summaries

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import app.aerie.summaries.application.SummaryState
import app.aerie.summaries.domain.SummaryPoint
import app.aerie.ui.common.*
import kotlinx.coroutines.delay

/**
 * What the summary panel shows and does: the [state] of the conversation's Claude summary, whether summaries are
 * [enabled] (Settings › Summaries), and the actions: update it now, keep it up to date even while not shown, and
 * [onAsk]: summarize the conversation about what the user wants to know from it (blank: what happened in it).
 */
class ClaudeSummary(
    val state: SummaryState,
    val enabled: Boolean,
    val onUpdate: () -> Unit,
    val onKeep: (Boolean) -> Unit,
    val onAsk: (String) -> Unit = {},
)

/** The Claude summary of a conversation: points that jump to what they cite, its status, and its controls. */
@Composable
fun ClaudeSummaryPanel(claude: ClaudeSummary, selected: String?, modifier: Modifier, onPoint: (SummaryPoint) -> Unit) {
    val state = claude.state
    val summary = state.summary
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.l, end = Space.s, top = Space.m, bottom = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text("Summary", style = AerieType.section, color = AerieColors.text)
                HelpText(statusLine(state, claude.enabled))
            }
            if (claude.enabled && summary?.coveredUpTo != null) {
                SymbolButton("⟳", if (state.running) "Updating…" else "Update now", { if (!state.running) claude.onUpdate() })
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            state.error?.let { Notice(NoticeKind.Error, it, Modifier.padding(bottom = Space.s)) }
            val made = summary?.coveredUpTo != null
            // Asking (again): open until a summary is made, and while the user changes the question.
            var asking by remember(summary?.focus, made) { mutableStateOf(false) }
            when {
                !claude.enabled -> HelpText(
                    "Summaries by Claude are off (Settings › Summaries). The outline below is made without AI.",
                    Modifier.padding(horizontal = Space.xs),
                )
                (!made && !state.running) || asking -> AskBox(
                    summary?.focus.orEmpty(),
                    onAsk = { asking = false; claude.onAsk(it) },
                    onCancel = if (made) ({ asking = false }) else null,
                )
                else -> {
                    FocusLine(summary?.focus, onChange = if (state.running) null else ({ asking = true }))
                    when {
                        summary == null || summary.points.isEmpty() -> when {
                            state.running -> Notice(NoticeKind.Progress, "Claude is reading the conversation and writing the summary…")
                            summary?.focus != null -> HelpText(
                                "Nothing in this conversation is about that yet.",
                                Modifier.padding(horizontal = Space.xs, vertical = Space.xs),
                            )
                            else -> HelpText("Nothing to summarize yet.", Modifier.padding(horizontal = Space.xs, vertical = Space.xs))
                        }
                        else -> summary.points.forEach { point -> SummaryPointRow(point, selected in point.entries) { onPoint(point) } }
                    }
                }
            }
        }
        if (claude.enabled && summary?.coveredUpTo != null) {
            Box(Modifier.padding(horizontal = Space.m, vertical = Space.xs)) {
                CheckRow(
                    summary.keep, claude.onKeep, "Keep summarized",
                    "Update after each of the agent's turns, even while this view is closed.",
                )
            }
        }
    }
}

/** Asks what the user wants to know from the conversation; the summary is written about that. */
@Composable
private fun AskBox(initial: String, onAsk: (String) -> Unit, onCancel: (() -> Unit)?) {
    var text by remember(initial) { mutableStateOf(initial) }
    Column(Modifier.padding(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Field(
            text, { text = it }, "What do you want to know from this conversation?",
            placeholder = "e.g. How does sync handle a conflict?",
            help = "Claude reads the whole conversation and writes only about that, each point linked to where it was said. " +
                "Leave it empty for what the agent was asked, did and left open. Written by your own Claude Code: it " +
                "counts toward your Claude usage.",
            singleLine = false, minLines = 2, maxLines = 5,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            PrimaryButton("Summarize with Claude", { onAsk(text.trim()) })
            if (onCancel != null) QuietButton("Cancel", onCancel)
        }
    }
}

/** What the summary is about, and a way to ask about something else ([onChange] null: not now). */
@Composable
private fun FocusLine(focus: String?, onChange: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.xs, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            HelpText(if (focus != null) "About" else "About the whole session")
            if (focus != null) Text(focus, style = AerieType.label, color = AerieColors.text)
        }
        if (onChange != null) QuietButton("Ask something else", onChange)
    }
}

@Composable
private fun SummaryPointRow(point: SummaryPoint, selected: Boolean, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().clip(Radius.control)
            .background(
                when {
                    selected -> AerieColors.accent.copy(alpha = 0.18f)
                    hovered -> AerieColors.hover
                    else -> Color.Transparent
                },
            )
            .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).onPrimaryClick(onClick)
            .padding(horizontal = Space.s, vertical = Space.xs + Space.xxs),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Text("•", Modifier.width(10.dp), style = AerieType.body, color = AerieColors.accent)
        Text(point.text, Modifier.weight(1f), style = AerieType.body, color = AerieColors.text)
    }
}

@Composable
private fun statusLine(state: SummaryState, enabled: Boolean): String {
    // Ticks each minute, so "3 min ago" stays true.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val made = state.summary?.madeAtMillis
    return when {
        !enabled -> "Off"
        state.running -> "Updating…"
        made == null -> "By Claude, from the conversation"
        else -> "Updated " + ago(now - made) + if (state.summary?.keep == true) " · kept up to date" else ""
    }
}

private fun ago(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 48 * 60 -> "${minutes / 60} h ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
}
