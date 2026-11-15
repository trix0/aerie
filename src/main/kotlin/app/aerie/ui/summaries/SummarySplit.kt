package app.aerie.ui.summaries

import androidx.compose.foundation.VerticalScrollbar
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aerie.summaries.domain.EntryFilter
import app.aerie.summaries.domain.EntryKind
import app.aerie.summaries.domain.OutlinePoint
import app.aerie.summaries.domain.OutlineSection
import app.aerie.summaries.domain.Outlines
import app.aerie.summaries.domain.PointKind
import app.aerie.summaries.domain.Transcript
import app.aerie.summaries.domain.TranscriptEntry
import app.aerie.summaries.domain.TranscriptQuery
import app.aerie.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A terminal's conversation and its outline side by side: the transcript on the left (searchable), the outline on
 * the right; a click on an outline point scrolls the transcript to where it happened and highlights it. Follows the
 * conversation of [terminal] live: [load] is called about every second (off the UI thread) and returns the transcript, up to date
 * (null: the terminal has no conversation).
 */
@Composable
fun SummarySplit(
    terminal: Any,
    load: () -> Transcript?,
    modifier: Modifier = Modifier,
    claude: ClaudeSummary? = null,
    /** An entry to scroll to and highlight once it is loaded (e.g. a search hit), then [onFocused]. */
    focusEntry: String? = null,
    onFocused: () -> Unit = {},
    /** Why there is no conversation, as a heading and an explanation (the caller knows what runs in the terminal). */
    noConversation: Pair<String, String> = "No conversation yet" to
        "The summary reads the conversation Claude Code saves for this workspace. It appears once Claude has started here.",
    /** A search to start with (previews). */
    initialQuery: String = "",
) {
    val currentLoad by rememberUpdatedState(load)
    var transcript by remember { mutableStateOf<Transcript?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(terminal) {
        transcript = null
        loaded = false
        while (true) {
            val next = withContext(Dispatchers.IO) { runCatching { currentLoad() }.getOrNull() }
            if (next !== transcript) transcript = next
            loaded = true
            delay(1000)
        }
    }
    val current = transcript
    Box(modifier.clip(Radius.card).background(AerieColors.surface).border(1.dp, AerieColors.divider, Radius.card)) {
        when {
            !loaded -> Centered { Notice(NoticeKind.Progress, "Reading the conversation…") }
            current == null || current.isEmpty -> Centered {
                Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    SectionHeader(noConversation.first)
                    HelpText(noConversation.second)
                }
            }
            else -> Split(current, claude, focusEntry, onFocused, initialQuery)
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(Space.xl), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Split(transcript: Transcript, claude: ClaudeSummary?, focusEntry: String?, onFocused: () -> Unit, initialQuery: String) {
    val entries = remember(transcript) { transcript.entries.filter { !it.subAgent } }
    val outline = remember(transcript) { Outlines.of(transcript) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<String?>(null) }
    var queryText by remember { mutableStateOf(initialQuery) }
    var filters by remember { mutableStateOf(emptySet<EntryFilter>()) }
    val query = remember(queryText, filters) { TranscriptQuery.parse(queryText, filters) }
    val matches = remember(entries, query) { entries.indices.filter { query.matches(entries[it]) } }
    val matchIds = remember(matches) { matches.map { entries[it].id }.toSet() }
    var currentMatch by remember { mutableIntStateOf(0) }

    fun jumpTo(index: Int) {
        if (index !in entries.indices) return
        selected = entries[index].id
        scope.launch { list.animateScrollToItem(index, scrollOffset = -80) }
    }
    fun goToMatch(i: Int) {
        if (matches.isEmpty()) return
        currentMatch = (i + matches.size) % matches.size
        jumpTo(matches[currentMatch])
    }
    LaunchedEffect(query) { currentMatch = 0; if (matches.isNotEmpty()) goToMatch(0) }

    // Follow the conversation while the view is at its end; start at the end.
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(entries.size) {
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (shown == 0 || last >= shown - 2) list.scrollToItem((entries.size - 1).coerceAtLeast(0))
        shown = entries.size
    }
    // Opened at an entry (a search hit): go there once it is in the transcript.
    LaunchedEffect(focusEntry, entries.size) {
        val index = focusEntry?.let { id -> entries.indexOfFirst { it.id == id } } ?: -1
        if (index >= 0) {
            jumpTo(index)
            onFocused()
        }
    }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.6f).fillMaxHeight()) {
            SearchBar(
                queryText, { queryText = it }, filters, { filters = it },
                count = if (query.isEmpty) null else matches.size, current = currentMatch,
                onNext = { goToMatch(currentMatch + 1) }, onPrevious = { goToMatch(currentMatch - 1) },
            )
            HorizontalLine()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                SelectionContainer {
                    LazyColumn(
                        Modifier.fillMaxSize(), state = list,
                        contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.m),
                        verticalArrangement = Arrangement.spacedBy(Space.xs),
                    ) {
                        items(entries, key = { it.id }) { entry ->
                            val highlight = when {
                                entry.id == selected -> Highlight.Selected
                                matches.isNotEmpty() && entries.getOrNull(matches.getOrElse(currentMatch) { -1 })?.id == entry.id -> Highlight.Current
                                entry.id in matchIds -> Highlight.Match
                                else -> Highlight.None
                            }
                            EntryRow(entry, highlight, if (entry.id in matchIds) query.words else emptyList())
                        }
                    }
                }
                ScrollbarFor(list, Modifier.align(Alignment.CenterEnd))
            }
        }
        VerticalLine()
        Column(Modifier.weight(0.4f).fillMaxHeight()) {
            if (claude != null) {
                ClaudeSummaryPanel(claude, selected, Modifier.weight(0.45f).fillMaxWidth()) { point ->
                    jumpTo(entries.indexOfFirst { it.id in point.entries })
                }
                HorizontalLine()
            }
            OutlinePanel(outline, selected, matchIds, Modifier.weight(if (claude != null) 0.55f else 1f).fillMaxWidth()) { point ->
                jumpTo(entries.indexOfFirst { it.id == point.anchor })
            }
        }
    }
}

@Composable
private fun ScrollbarFor(state: LazyListState, modifier: Modifier) {
    VerticalScrollbar(rememberScrollbarAdapter(state), modifier.fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp))
}

@Composable
private fun SearchBar(
    text: String,
    onText: (String) -> Unit,
    filters: Set<EntryFilter>,
    onFilters: (Set<EntryFilter>) -> Unit,
    count: Int?,
    current: Int,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            CompactTextField(
                text, onText,
                Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        it.key == Key.Enter && it.isShiftPressed -> { onPrevious(); true }
                        it.key == Key.Enter || it.key == Key.DirectionDown -> { onNext(); true }
                        it.key == Key.DirectionUp -> { onPrevious(); true }
                        it.key == Key.Escape && text.isNotEmpty() -> { onText(""); true }
                        else -> false
                    }
                },
                placeholder = "Search the conversation (\"exact phrase\" works too)",
            )
            Text(
                when {
                    count == null -> ""
                    count == 0 -> "No matches"
                    else -> "${current + 1} of $count"
                },
                Modifier.width(84.dp), style = AerieType.help, color = if (count == 0) AerieColors.error else AerieColors.textMuted,
            )
            SymbolButton("↑", "Previous match (Shift+Enter)", onPrevious)
            SymbolButton("↓", "Next match (Enter)", onNext)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
            HelpText("Only:", Modifier.padding(end = Space.xs))
            EntryFilter.entries.forEach { f ->
                FilterChip(f.label, f in filters) { onFilters(if (f in filters) filters - f else filters + f) }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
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

private enum class Highlight { None, Match, Current, Selected }

@Composable
private fun EntryRow(entry: TranscriptEntry, highlight: Highlight, words: List<String>) {
    val background = when (highlight) {
        Highlight.Selected -> AerieColors.accent.copy(alpha = 0.18f)
        Highlight.Current -> AerieColors.needsInput.copy(alpha = 0.26f)
        Highlight.Match -> AerieColors.needsInput.copy(alpha = 0.10f)
        Highlight.None -> Color.Transparent
    }
    val shape = Radius.card
    when (entry.kind) {
        EntryKind.Prompt -> Column(
            Modifier.fillMaxWidth().padding(top = Space.m).clip(shape)
                .background(if (highlight == Highlight.None) AerieColors.accent.copy(alpha = 0.08f) else background)
                .border(1.dp, AerieColors.accent.copy(alpha = 0.25f), shape).padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            Text("YOU", style = AerieType.caption, color = AerieColors.accent)
            Text(marked(entry.text, words), style = AerieType.body, color = AerieColors.text)
        }
        EntryKind.Answer, EntryKind.Question -> Column(
            Modifier.fillMaxWidth().clip(shape).background(background).padding(horizontal = Space.m, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            if (entry.kind == EntryKind.Question) Text("ASKS YOU", style = AerieType.caption, color = AerieColors.needsInput)
            Text(marked(entry.text, words), style = AerieType.body, color = AerieColors.text)
            entry.outcome?.takeIf { entry.kind == EntryKind.Question }?.let { Text(marked("→ " + it.text, words), style = AerieType.help, color = AerieColors.textMuted) }
        }
        EntryKind.Interrupted -> Text(
            "■ " + entry.text,
            Modifier.fillMaxWidth().clip(shape).background(background).padding(horizontal = Space.m, vertical = Space.xs),
            style = AerieType.help.copy(fontStyle = FontStyle.Italic), color = AerieColors.textMuted,
        )
        EntryKind.ToolCall -> ToolRow(entry, background, words)
    }
}

@Composable
private fun ToolRow(entry: TranscriptEntry, background: Color, words: List<String>) {
    // A match only in the output or the full command: open, so the found word shows.
    val shownLine = if (entry.runs) entry.text.removePrefix("$ ") else entry.text
    var open by remember(entry.id, words) { mutableStateOf(words.isNotEmpty() && words.none { shownLine.contains(it, ignoreCase = true) }) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val failed = entry.outcome?.failed == true
    Column(
        Modifier.fillMaxWidth().clip(Radius.control)
            .background(if (background != Color.Transparent) background else if (hovered) AerieColors.hover else Color.Transparent)
            .hoverable(hover),
    ) {
        Row(
            Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand).onPrimaryClick { open = !open }
                .padding(horizontal = Space.m, vertical = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(toolSymbol(entry), Modifier.width(16.dp), style = AerieType.mono, color = if (failed) AerieColors.error else AerieColors.textMuted)
            Text(marked(shownLine, words), Modifier.weight(1f), style = AerieType.mono, color = AerieColors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                entry.outcome == null -> Text("running…", style = AerieType.caption, color = AerieColors.textFaint)
                failed -> Text("✕ failed", style = AerieType.caption, color = AerieColors.error)
            }
            Text(if (open) "▾" else "▸", style = AerieType.caption, color = AerieColors.textFaint)
        }
        if (open) {
            Column(Modifier.fillMaxWidth().padding(start = 36.dp, end = Space.m, bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                entry.target?.takeIf { it.contains('\n') || it.length > 80 }?.let { Text(it, style = AerieType.mono, color = AerieColors.text) }
                val output = entry.outcome?.text.orEmpty().trim()
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(Radius.control).background(AerieColors.surfaceSunken)
                        .padding(Space.s),
                ) {
                    Text(marked(output.ifEmpty { "(no output)" }, words), style = AerieType.mono, color = if (failed) AerieColors.error else AerieColors.text)
                }
            }
        }
    }
}

private fun toolSymbol(entry: TranscriptEntry): String = when {
    entry.edits -> "✎"
    entry.runs -> "$"
    entry.tool in setOf("Read", "Grep", "Glob", "LS") -> "⌕"
    entry.tool in setOf("WebFetch", "WebSearch") -> "↗"
    entry.tool in setOf("Task", "Agent") -> "⧉"
    else -> "•"
}

@Composable
private fun OutlinePanel(
    outline: List<OutlineSection>,
    selected: String?,
    matching: Set<String>,
    modifier: Modifier,
    onPoint: (OutlinePoint) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(outline.size) { if (outline.isNotEmpty()) list.scrollToItem(outline.size - 1) }
    Column(modifier.background(AerieColors.surfaceRaised.copy(alpha = 0.5f))) {
        Column(Modifier.padding(horizontal = Space.l, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text("Outline", style = AerieType.section, color = AerieColors.text)
            HelpText("What happened after each prompt, made from the conversation. Click a point to see it.")
        }
        HorizontalLine()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list,
                contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                items(outline) { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                        section.prompt?.let { PointRow(it, selected, matching, onPoint, prompt = true) }
                        section.points.forEach { PointRow(it, selected, matching, onPoint, prompt = false) }
                    }
                }
            }
            ScrollbarFor(list, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun PointRow(point: OutlinePoint, selected: String?, matching: Set<String>, onPoint: (OutlinePoint) -> Unit, prompt: Boolean) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val (symbol, color) = when (point.kind) {
        PointKind.Prompt -> "▶" to AerieColors.accent
        PointKind.Changed -> "✎" to AerieColors.textMuted
        PointKind.Ran -> "$" to AerieColors.textMuted
        PointKind.Failed -> "✕" to AerieColors.error
        PointKind.Question -> "?" to AerieColors.needsInput
        PointKind.Answer -> "↳" to AerieColors.textMuted
        PointKind.Interrupted -> "■" to AerieColors.textMuted
    }
    Row(
        Modifier.fillMaxWidth().clip(Radius.control)
            .background(
                when {
                    point.anchor == selected -> AerieColors.accent.copy(alpha = 0.18f)
                    hovered -> AerieColors.hover
                    else -> Color.Transparent
                },
            )
            .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).onPrimaryClick { onPoint(point) }
            .padding(start = if (prompt) Space.s else Space.xl, end = Space.s, top = Space.xs, bottom = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.Top,
    ) {
        Text(symbol, Modifier.width(14.dp), style = AerieType.label, color = color)
        Text(
            point.text, Modifier.weight(1f),
            style = if (prompt) AerieType.label else AerieType.help,
            color = if (prompt) AerieColors.text else if (point.kind == PointKind.Failed) AerieColors.error else AerieColors.textMuted,
            maxLines = if (prompt) 2 else 3, overflow = TextOverflow.Ellipsis,
        )
        // A point whose entry matches the search.
        if (point.anchor in matching) Box(Modifier.padding(top = 5.dp).size(7.dp).clip(CircleShape).background(AerieColors.needsInput))
    }
}

/** [text] with every place one of [words] appears (ignoring case) marked: amber background, bold. */
@Composable
private fun marked(text: String, words: List<String>): androidx.compose.ui.text.AnnotatedString {
    val mark = androidx.compose.ui.text.SpanStyle(
        background = AerieColors.needsInput.copy(alpha = 0.45f),
        color = AerieColors.text,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    )
    return remember(text, words, mark) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            for (word in words) {
                if (word.isEmpty()) continue
                var from = 0
                while (true) {
                    val at = text.indexOf(word, from, ignoreCase = true)
                    if (at < 0) break
                    addStyle(mark, at, at + word.length)
                    from = at + word.length
                }
            }
        }
    }
}
