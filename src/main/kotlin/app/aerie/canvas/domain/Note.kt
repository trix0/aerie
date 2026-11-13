package app.aerie.canvas.domain

import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldRect
import app.aerie.shared.kernel.WorldSize

/** One part of a note: free text or a checklist item. */
sealed interface NoteBlock {
    val id: NoteItemId
    val text: String
}

/** Free text (any number of lines) between checklist items. */
data class NoteText(override val id: NoteItemId, override val text: String = "") : NoteBlock

/**
 * One line of a note's checklist: a task. Its [text] is its title, one line; [description] says more (any number of
 * lines, shown in its details). A linked item ([workspace] set) only shows that workspace's live status; it never
 * ticks itself. Its text may be empty while the user is typing it.
 */
data class ChecklistItem(
    override val id: NoteItemId,
    override val text: String,
    val done: Boolean = false,
    val workspace: TerminalId? = null,
    val description: String = "",
    /** What came of it, written when it is finished; blank: nothing yet. */
    val result: String = "",
    /** A link for it, e.g. its Jira ticket; blank: none. */
    val url: String = "",
) : NoteBlock {
    /** What an agent started from this task is asked to do: the title, the description, then the link. */
    val task: String
        get() = listOf(text, description, if (url.isBlank()) "" else "Link: $url").filter { it.isNotBlank() }.joinToString("\n\n")

    val details: TaskDetails get() = TaskDetails(text, description, result, url)
}

/** What a task's details dialog edits: its title (its line in the note), description, result and link. */
data class TaskDetails(val title: String, val description: String = "", val result: String = "", val url: String = "") {
    /** Trimmed and cut to size; a blank title becomes [oldTitle]. */
    fun cleaned(oldTitle: String) = TaskDetails(
        Note.cleanItemText(title).ifEmpty { oldTitle },
        description.trim().take(Note.MAX_TEXT),
        result.trim().take(Note.MAX_TEXT),
        cleanUrl(url),
    )

    companion object {
        private val SPACES = Regex("\\s+")
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

        /** No spaces; a link without a scheme (`jira.example.com/T-1`) gets `https://`. */
        fun cleanUrl(url: String): String {
            val u = url.replace(SPACES, "").take(MAX_URL)
            return if (u.isEmpty() || SCHEME.containsMatchIn(u)) u else "https://$u"
        }

        const val MAX_URL = 2_000
    }
}

/** Where the text cursor belongs after a change: in [block], [offset] characters in. */
data class NoteCursor(val block: NoteItemId, val offset: Int)

/**
 * A sticky note lying freely on the canvas (not inside a board): free text with checklist items anywhere in it.
 * The blocks always end with a text block (so there is room to write below the last item), and two text blocks are
 * never next to each other (they are merged).
 */
data class Note(
    val id: NoteId,
    val bounds: WorldRect,
    val blocks: List<NoteBlock> = listOf(NoteText(NoteItemId("${id.value}_text"))),
    /** Shown in the header; blank: none. */
    val title: String = "",
    /** Stacking order shared with boards: higher draws on top. */
    val layer: Int = 0,
) {
    val items: List<ChecklistItem> get() = blocks.filterIsInstance<ChecklistItem>()

    val isEmpty: Boolean get() = blocks.all { it is NoteText && it.text.isBlank() }

    /** The whole note as text: text blocks as they are, items as `- [ ] text` or `- [x] text` lines. */
    val content: String
        get() = blocks.joinToString("\n") { b ->
            when (b) {
                is NoteText -> b.text
                is ChecklistItem -> (if (b.done) "- [x] " else "- [ ] ") + b.text
            }
        }.trimEnd()

    fun item(id: NoteItemId): ChecklistItem? = items.firstOrNull { it.id == id }

    fun block(id: NoteItemId): NoteBlock? = blocks.firstOrNull { it.id == id }

    /**
     * Replaces everything with [content] (as [Note.content] writes it). Items whose text is still there keep their id
     * and workspace link.
     */
    fun withContent(content: String, newId: () -> NoteItemId = NoteItemId::new): Note {
        val unusedItems = items.toMutableList()
        val unusedTexts = blocks.filterIsInstance<NoteText>().map { it.id }.toMutableList()
        val parsed = mutableListOf<NoteBlock>()
        val text = StringBuilder()
        var inText = false
        fun flushText() {
            if (inText) parsed += NoteText(unusedTexts.removeFirstOrNull() ?: newId(), text.toString().take(MAX_TEXT))
            text.clear()
            inText = false
        }
        for (line in content.trimEnd().lines()) {
            val match = ITEM_LINE.matchEntire(line)
            if (match == null) {
                if (inText) text.append('\n')
                text.append(line)
                inText = true
                continue
            }
            flushText()
            val itemText = cleanItemText(match.groupValues[2])
            val done = match.groupValues[1].isNotBlank()
            val old = unusedItems.firstOrNull { it.text == itemText }?.also { unusedItems.remove(it) }
            parsed += old?.copy(done = done) ?: ChecklistItem(newId(), itemText, done)
        }
        flushText()
        return copy(blocks = parsed).normalized(newId)
    }

    /** Changes a block's text; an item's text is kept to one line. */
    fun editBlock(blockId: NoteItemId, text: String): Note = mapBlock(blockId) {
        when (it) {
            is NoteText -> it.copy(text = text.take(MAX_TEXT))
            is ChecklistItem -> it.copy(text = cleanItemText(text))
        }
    }

    /**
     * Turns line [line] of text block [blockId] (whose current text is [text]) into checklist item [itemId], splitting
     * the text around it. A leading bullet ("• ", "- ") is dropped.
     */
    fun lineToItem(blockId: NoteItemId, text: String, line: Int, itemId: NoteItemId, newId: () -> NoteItemId = NoteItemId::new): Note =
        linesToItems(blockId, text, line, line, listOf(itemId), newId)

    /**
     * Turns lines [first] to [last] of text block [blockId] (whose current text is [text]) into checklist items, one per
     * line, splitting the text around them; the items take their ids from [itemIds] in order. Of several lines, blank
     * ones are dropped (a single blank line still becomes an empty item, to type into). Leading bullets are dropped.
     */
    fun linesToItems(blockId: NoteItemId, text: String, first: Int, last: Int, itemIds: List<NoteItemId>, newId: () -> NoteItemId = NoteItemId::new): Note {
        val index = blocks.indexOfFirst { it.id == blockId && it is NoteText }
        if (index < 0) return this
        val lines = text.take(MAX_TEXT).split('\n')
        val from = first.coerceIn(0, lines.lastIndex)
        val to = last.coerceIn(from, lines.lastIndex)
        val picked = lines.subList(from, to + 1).let { range -> if (range.size == 1) range else range.filter { it.isNotBlank() }.ifEmpty { listOf("") } }
        require(itemIds.size >= picked.size) { "${picked.size} ids needed, ${itemIds.size} given" }
        val replacement = buildList {
            if (from > 0) add(NoteText(blockId, lines.subList(0, from).joinToString("\n")))
            picked.forEachIndexed { i, line -> add(ChecklistItem(itemIds[i], cleanItemText(line.removePrefix("• ").removePrefix("- ")))) }
            if (to < lines.lastIndex) add(NoteText(newId(), lines.subList(to + 1, lines.size).joinToString("\n")))
        }
        return copy(blocks = blocks.subList(0, index) + replacement + blocks.subList(index + 1, blocks.size)).normalized(newId)
    }

    /**
     * Turns a checklist item back into a line of text, merged with the text around it; with [bullet], a bulleted line
     * ("• "). Its tick and link are dropped.
     */
    fun itemToText(itemId: NoteItemId, bullet: Boolean = false, newId: () -> NoteItemId = NoteItemId::new): Note =
        itemsToText(setOf(itemId), bullet, newId)

    /** [itemToText] for several items at once (e.g. the tasks the user selected); ids not on the note are ignored. */
    fun itemsToText(itemIds: Set<NoteItemId>, bullet: Boolean = false, newId: () -> NoteItemId = NoteItemId::new): Note {
        if (items.none { it.id in itemIds }) return this
        return copy(
            blocks = blocks.map { b ->
                if (b is ChecklistItem && b.id in itemIds) NoteText(b.id, if (bullet) BULLET + b.text else b.text) else b
            },
        ).normalized(newId)
    }

    /** Where the cursor goes when [itemId] becomes text: the start of that line in the merged text block. */
    fun cursorForItemAsText(itemId: NoteItemId): NoteCursor? {
        val index = blocks.indexOfFirst { it.id == itemId }
        if (index < 0) return null
        val before = blocks.getOrNull(index - 1) as? NoteText ?: return NoteCursor(itemId, 0)
        return NoteCursor(before.id, before.text.length + 1)
    }

    /** Where the cursor goes when [blockId] is removed: the end of the block before it, else the start of the one after. */
    fun cursorBefore(blockId: NoteItemId): NoteCursor? {
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index < 0) return null
        blocks.getOrNull(index - 1)?.let { return NoteCursor(it.id, it.text.length) }
        return blocks.getOrNull(index + 1)?.let { NoteCursor(it.id, 0) }
    }

    /** Adds item [itemId] before the [index]th item, or at the end of the note when [index] is null or past the last item. */
    fun addItem(itemId: NoteItemId, text: String, index: Int? = null, newId: () -> NoteItemId = NoteItemId::new): Note {
        val item = ChecklistItem(itemId, cleanItemText(text))
        val before = index?.let { items.getOrNull(it.coerceAtLeast(0)) }
        val at = when {
            before != null -> blocks.indexOf(before)
            (blocks.last() as? NoteText)?.text?.isEmpty() == true -> blocks.lastIndex
            else -> blocks.size
        }
        return copy(blocks = blocks.toMutableList().apply { add(at, item) }).normalized(newId)
    }

    /** Adds an empty item right after block [after] (Enter at the end of an item). */
    fun insertItemAfter(after: NoteItemId, itemId: NoteItemId, newId: () -> NoteItemId = NoteItemId::new): Note {
        val index = blocks.indexOfFirst { it.id == after }
        if (index < 0) return this
        return copy(blocks = blocks.toMutableList().apply { add(index + 1, ChecklistItem(itemId, "")) }).normalized(newId)
    }

    /**
     * Moves item [itemId] to position [toIndex] among the items (0 = first; past the last puts it after the last item).
     * Text between items stays where it is relative to the other items.
     */
    fun moveItem(itemId: NoteItemId, toIndex: Int, newId: () -> NoteItemId = NoteItemId::new): Note {
        val item = item(itemId) ?: return this
        val rest = blocks.filter { it.id != itemId }
        val others = rest.filterIsInstance<ChecklistItem>()
        if (others.isEmpty()) return this
        val at = if (toIndex < others.size) rest.indexOf(others[toIndex.coerceAtLeast(0)]) else rest.indexOf(others.last()) + 1
        return copy(blocks = rest.toMutableList().apply { add(at, item) }).normalized(newId)
    }

    fun removeBlock(blockId: NoteItemId, newId: () -> NoteItemId = NoteItemId::new): Note {
        if (block(blockId) == null) return this
        return copy(blocks = blocks.filter { it.id != blockId }).normalized(newId)
    }

    fun mapItem(itemId: NoteItemId, transform: (ChecklistItem) -> ChecklistItem): Note =
        copy(blocks = blocks.map { if (it is ChecklistItem && it.id == itemId) transform(it) else it })

    private fun mapBlock(blockId: NoteItemId, transform: (NoteBlock) -> NoteBlock): Note =
        copy(blocks = blocks.map { if (it.id == blockId) transform(it) else it })

    /** Merges neighbouring text blocks and makes sure the note ends with a text block. */
    private fun normalized(newId: () -> NoteItemId): Note {
        val merged = mutableListOf<NoteBlock>()
        for (block in blocks) {
            val last = merged.lastOrNull()
            if (block is NoteText && last is NoteText) {
                merged[merged.lastIndex] = last.copy(text = (last.text + "\n" + block.text).take(MAX_TEXT))
            } else {
                merged += block
            }
        }
        if (merged.lastOrNull() !is NoteText) merged += NoteText(newId())
        return copy(blocks = merged)
    }

    companion object {
        val DEFAULT_SIZE = WorldSize(280f, 220f)
        val MIN_SIZE = WorldSize(160f, 100f)
        const val MAX_TEXT = 10_000
        const val MAX_ITEM_TEXT = 500

        /** What starts a bulleted line of text. */
        const val BULLET = "• "
        private val ITEM_LINE = Regex("""^\s*[-*] \[([ xX])] ?(.*)$""")
        private val LINE_BREAKS = Regex("\\s*[\\r\\n]+\\s*")

        /** Items are one line each. */
        fun cleanItemText(text: String) = text.replace(LINE_BREAKS, " ").trim().take(MAX_ITEM_TEXT)

        /** Titles are one line too. */
        fun cleanTitle(title: String) = title.replace(LINE_BREAKS, " ").trim().take(MAX_TITLE)

        const val MAX_TITLE = 120
    }
}
