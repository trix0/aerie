package app.aerie.ui.summaries

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aerie.summaries.application.SearchConversations
import app.aerie.summaries.domain.EntryFilter
import app.aerie.summaries.domain.EntryKind
import app.aerie.summaries.domain.TranscriptQuery
import app.aerie.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Search the agents' conversations of every workspace in the project (or of all projects): which agent touched a
 * file, ran a command, hit an error. Results by workspace; a click opens that workspace's summary at the match.
 * [search] runs off the UI thread with the query and whether to search all projects.
 */
@Composable
fun ConversationSearchDialog(
    projectName: String,
    search: (TranscriptQuery, Boolean) -> SearchConversations.Found,
    onOpen: (SearchConversations.Hit) -> Unit,
    onClose: () -> Unit,
    initialText: String = "",
) {
    var text by remember { mutableStateOf(initialText) }
    var filters by remember { mutableStateOf(emptySet<EntryFilter>()) }
    var allProjects by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<SearchConversations.Found?>(null) }
    var searching by remember { mutableStateOf(false) }
    val query = remember(text, filters) { TranscriptQuery.parse(text, filters) }
    LaunchedEffect(query, allProjects) {
        if (query.isEmpty) { found = null; return@LaunchedEffect }
        delay(250) // typing: wait for a pause
        searching = true
        found = withContext(Dispatchers.IO) { runCatching { search(query, allProjects) }.getOrNull() }
        searching = false
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    DialogFrame(
        "Search conversations", onClose, width = 820.dp, height = 640.dp, bodyPadding = PaddingValues(0.dp),
        subtitle = "What the agents were asked, said and did: prompts, answers, files, commands and their output.",
        footer = {
            val f = found
            HelpText(
                when {
                    searching -> "Searching…"
                    f == null -> "Type to search. \"Quotes\" find an exact phrase."
                    f.total == 0 -> "Nothing found."
                    f.total > f.hits.size -> "${f.total} matches, the first ${f.hits.size} shown."
                    else -> "${f.total} match${if (f.total == 1) "" else "es"}."
                },
                Modifier.weight(1f),
            )
            QuietButton("Close", onClose)
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                CompactTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = "Search, e.g. CartTotals or \"build failed\"")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    HelpText("Only:", Modifier.padding(end = Space.xs))
                    EntryFilter.entries.forEach { f -> Chip(f.label, f in filters) { filters = if (f in filters) filters - f else filters + f } }
                    Box(Modifier.weight(1f))
                    Segmented(listOf(false, true), allProjects, { if (it) "All projects" else projectName }, { allProjects = it })
                }
            }
            HorizontalLine()
            val hits = found?.hits.orEmpty()
            val grouped = remember(found) { hits.groupBy { it.target } }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = rememberLazyListState(),
                contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                items(grouped.entries.toList(), key = { it.key.terminal.value }) { (target, list) ->
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            Text(target.title, style = AerieType.label, color = AerieColors.text)
                            if (allProjects && target.project.isNotEmpty()) Text(target.project, style = AerieType.help, color = AerieColors.textMuted)
                            Text("${list.size}", style = AerieType.caption, color = AerieColors.textFaint)
                        }
                        list.forEach { hit -> HitRow(hit, query) { onOpen(hit) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        (if (on) "✓ " else "") + label,
        Modifier
            .clip(Radius.control)
            .background(if (on) AerieColors.accent.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, if (on) AerieColors.accent.copy(alpha = 0.6f) else AerieColors.control, Radius.control)
            .pointerHoverIcon(PointerIcon.Hand)
            .onPrimaryClick(onClick)
            .padding(horizontal = Space.s, vertical = Space.xxs),
        style = AerieType.help,
        color = if (on) AerieColors.text else AerieColors.textMuted,
    )
}

@Composable
private fun HitRow(hit: SearchConversations.Hit, query: TranscriptQuery, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val e = hit.entry
    val kind = when {
        e.kind == EntryKind.Prompt -> "You"
        e.kind == EntryKind.Question -> "Asks"
        e.kind == EntryKind.Answer -> "Agent"
        e.edits -> "Edit"
        e.runs -> "Command"
        else -> e.tool ?: "Tool"
    }
    Row(
        Modifier.fillMaxWidth().clip(Radius.control).background(if (hovered) AerieColors.hover else Color.Transparent)
            .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).onPrimaryClick(onClick)
            .padding(horizontal = Space.s, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        Text(kind, Modifier.width(64.dp), style = AerieType.caption, color = if (e.outcome?.failed == true) AerieColors.error else AerieColors.textMuted)
        Text(
            excerpt(e.text + (e.outcome?.let { "\n" + it.text } ?: ""), query),
            Modifier.weight(1f),
            style = if (e.kind == EntryKind.ToolCall) AerieType.mono else AerieType.help,
            color = AerieColors.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The part of [text] around the first searched word, on one line. */
private fun excerpt(text: String, query: TranscriptQuery): String {
    val flat = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
    val at = query.words.map { flat.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
    val start = (at - 60).coerceAtLeast(0)
    return (if (start > 0) "…" else "") + flat.substring(start).take(240)
}
