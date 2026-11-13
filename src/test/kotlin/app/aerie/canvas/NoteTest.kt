package app.aerie.canvas

import app.aerie.canvas.application.AddNoteItem
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.application.CanvasStore
import app.aerie.canvas.application.Canvases
import app.aerie.canvas.application.ConvertNoteLine
import app.aerie.canvas.application.CreateNote
import app.aerie.canvas.application.LinkNoteItem
import app.aerie.canvas.application.RemoveNoteItem
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CanvasEvent
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.NoteCursor
import app.aerie.canvas.domain.NoteText
import app.aerie.canvas.domain.TaskDetails
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.infrastructure.JsonCanvasRepository
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteTest {
    private val board = BoardId("a_impl")
    private val term = TerminalId("t_1")
    private val note = NoteId("n_1")
    private val first = NoteItemId("i_1")
    private val second = NoteItemId("i_2")

    /** "Ideas", then items Refund API and Docs, then the empty text block every note ends with. */
    private fun canvas() = Canvas()
        .createBoard(board, "Implementing", WorldPoint(0f, 0f)).canvas
        .addWorkspace(board, term, "Refund API", TerminalConfig("claude", "~/repo")).canvas
        .createNote(note, WorldPoint(1000f, 0f), "Ideas\n\n").canvas
        .addNoteItem(note, first, "Refund API").canvas
        .addNoteItem(note, second, "Docs").canvas

    private fun Canvas.n() = note(note)!!

    @Test fun `a new note is one text block and ends with text`() {
        val change = Canvas().createNote(note, WorldPoint(5f, 6f), "  Plan\nmore  \n\n")
        val blocks = change.canvas.n().blocks
        assertEquals(listOf("  Plan\nmore"), blocks.map { it.text })
        assertIs<NoteText>(blocks.single())
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteCreated(note)), change.events)
        assertTrue(Canvas().createNote(note, WorldPoint(0f, 0f)).canvas.n().isEmpty)
    }

    @Test fun `content reads and writes items as checkbox lines`() {
        val c = Canvas().createNote(note, WorldPoint(0f, 0f), "Plan\n- [ ] Refund API\n  - [x] Docs\nlater").canvas
        val blocks = c.n().blocks
        assertEquals(listOf("Plan", "Refund API", "Docs", "later"), blocks.map { it.text })
        assertEquals(listOf(false, true), c.n().items.map { it.done })
        assertEquals("Plan\n- [ ] Refund API\n- [x] Docs\nlater", c.n().content)
    }

    @Test fun `items are added at the end of the note or before an item, one line each`() {
        val third = NoteItemId("i_3")
        val c = canvas().addNoteItem(note, third, "  Write\n tests ", index = 0).canvas
        assertEquals(listOf(third, first, second), c.n().items.map { it.id })
        assertEquals("Write tests", c.n().item(third)!!.text)
        // Appending goes after the last item, not after the empty text block at the end.
        val blocks = canvas().n().blocks
        assertEquals(listOf("Ideas", "Refund API", "Docs", ""), blocks.map { it.text })
        assertIs<NoteText>(blocks.last())
    }

    @Test fun `a blank item text adds nothing`() {
        val c = canvas()
        assertEquals(c, c.addNoteItem(note, NoteItemId("i_x"), " \n ").canvas)
    }

    @Test fun `a line of text becomes an item and splits the text around it`() {
        val c = Canvas().createNote(note, WorldPoint(0f, 0f), "Plan\n• Refund API\nlater").canvas
        val text = c.n().blocks.single().id
        val split = c.noteLineToItem(note, text, "Plan\n• Refund API\nlater", 1, first).canvas.n()
        assertEquals(listOf("Plan", "Refund API", "later"), split.blocks.map { it.text })
        assertEquals(listOf(NoteText::class, ChecklistItem::class, NoteText::class), split.blocks.map { it::class })
        assertEquals(text, split.blocks.first().id)
    }

    @Test fun `the last line becomes an item and the note still ends with text`() {
        val c = Canvas().createNote(note, WorldPoint(0f, 0f), "Refund API").canvas
        val split = c.noteLineToItem(note, c.n().blocks.single().id, "Refund API", 0, first).canvas.n()
        assertEquals(listOf("Refund API", ""), split.blocks.map { it.text })
        assertIs<ChecklistItem>(split.blocks.first())
        assertIs<NoteText>(split.blocks.last())
    }

    @Test fun `an item turned back into text merges with the text around it and loses its link`() {
        val c = canvas().linkNoteItem(note, first, term).canvas
        val cursor = c.n().cursorForItemAsText(first)
        val change = c.noteItemToText(note, first)
        assertEquals(listOf("Ideas\nRefund API", "Docs", ""), change.canvas.n().blocks.map { it.text })
        assertEquals(NoteCursor(c.n().blocks.first().id, "Ideas".length + 1), cursor)
        assertTrue(CanvasEvent.NoteItemUnlinked(note, first, term) in change.events)
    }

    @Test fun `enter on an item adds an empty one after it`() {
        val new = NoteItemId("i_new")
        val c = canvas().insertNoteItemAfter(note, first, new).canvas
        assertEquals(listOf(first, new, second), c.n().items.map { it.id })
        assertEquals("", c.n().item(new)!!.text)
    }

    @Test fun `removing an item joins the text on both sides and the cursor goes before it`() {
        val c = Canvas().createNote(note, WorldPoint(0f, 0f), "a\n- [ ] x\nb").canvas
        val item = c.n().items.single().id
        assertEquals(NoteCursor(c.n().blocks.first().id, 1), c.n().cursorBefore(item))
        assertEquals(listOf("a\nb"), c.removeNoteBlock(note, item).canvas.n().blocks.map { it.text })
    }

    @Test fun `replacing the content keeps items whose text stays, with their link`() {
        val c = canvas().linkNoteItem(note, first, term).canvas
        val change = c.setNoteContent(note, "New intro\n- [x] Refund API\n- [ ] Tests")
        val items = change.canvas.n().items
        assertEquals(listOf("Refund API", "Tests"), items.map { it.text })
        assertEquals(first, items[0].id)
        assertEquals(term, items[0].workspace)
        assertTrue(items[0].done)
        assertTrue(change.events.none { it is CanvasEvent.NoteItemUnlinked })
    }

    @Test fun `editing blocks emits NoteEdited, item text stays one line`() {
        val c = canvas()
        val text = c.n().blocks.first().id
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteEdited(note)), c.editNoteBlock(note, text, "New").events)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteEdited(note)), c.setNoteItemDone(note, first, true).events)
        assertEquals("API docs", c.editNoteBlock(note, first, "API\ndocs").canvas.n().item(first)!!.text)
    }

    @Test fun `ticking an item that is already ticked changes nothing`() {
        val c = canvas().setNoteItemDone(note, first, true).canvas
        assertTrue(c.setNoteItemDone(note, first, true).events.isEmpty())
    }

    @Test fun `moving and resizing are not edits and keep a minimum size`() {
        val c = canvas()
        val moved = c.moveNote(note, WorldPoint(-40f, 30f))
        assertTrue(moved.events.isEmpty())
        assertEquals(WorldPoint(-40f, 30f), moved.canvas.n().bounds.origin)
        val tiny = c.setNoteBounds(note, WorldRect(0f, 0f, 10f, 10f)).canvas.n().bounds
        assertEquals(Note.MIN_SIZE, tiny.size)
    }

    @Test fun `an item links only to a workspace on the canvas`() {
        val c = canvas()
        val linked = c.linkNoteItem(note, first, term)
        assertEquals(term, linked.canvas.n().item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemLinked(note, first, term) in linked.events)
        assertEquals(c, c.linkNoteItem(note, first, TerminalId("t_gone")).canvas)
        val unlinked = linked.canvas.unlinkNoteItem(note, first)
        assertNull(unlinked.canvas.n().item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemUnlinked(note, first, term) in unlinked.events)
    }

    @Test fun `removing a workspace unlinks its items but keeps them`() {
        val c = canvas().linkNoteItem(note, first, term).canvas.setNoteItemDone(note, first, true).canvas
        val change = c.removeWorkspace(term)
        val item = change.canvas.n().item(first)!!
        assertNull(item.workspace)
        assertTrue(item.done)
        assertEquals(
            listOf(CanvasEvent.WorkspaceRemoved(term), CanvasEvent.NoteItemUnlinked(note, first, term)),
            change.events,
        )
    }

    @Test fun `removing a board unlinks items of its workspaces`() {
        val c = canvas().linkNoteItem(note, first, term).canvas
        val change = c.removeBoard(board)
        assertNull(change.canvas.n().item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemUnlinked(note, first, term) in change.events)
    }

    @Test fun `a note without a position goes right of boards and notes`() {
        val c = canvas()
        val spot = c.freeSpotForNote()
        val right = c.n().bounds.let { it.x + it.width }
        assertTrue(spot.x > right)
        assertEquals(0f, spot.y)
    }

    @Test fun `bringing a note to the front draws it last`() {
        val other = NoteId("n_2")
        val c = canvas().createNote(other, WorldPoint(0f, 900f)).canvas
        assertEquals(listOf(other, note), c.bringNoteToFront(note).notes.map { it.id })
    }

    @Test fun `removing a note emits NoteRemoved`() {
        val change = canvas().removeNote(note)
        assertTrue(change.canvas.notes.isEmpty())
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteRemoved(note)), change.events)
    }

    @Test fun `notes survive a save and load`() {
        val file = File.createTempFile("aerie-notes", ".json").also { it.deleteOnExit() }
        val c = canvas()
        val original = c.linkNoteItem(note, first, term).canvas.setNoteItemDone(note, second, true).canvas
            .editNoteBlock(note, c.n().blocks.first().id, "Line \"one\"\nline two").canvas
            .setNoteTitle(note, "Release").canvas.setNoteItemDetails(note, second, TaskDetails("Docs", "Write the\nuser guide", "Shipped in 1.2", "https://jira.example.com/T-1")).canvas
            .bringToFront(board)
        JsonCanvasRepository(file).save(original)
        assertEquals(original, JsonCanvasRepository(file).load())
    }

    @Test fun `a note has a one-line title`() {
        val c = canvas().setNoteTitle(note, "  Release\nplan ").canvas
        assertEquals("Release plan", c.n().title)
        assertEquals("", c.setNoteTitle(note, "   ").canvas.n().title)
    }

    @Test fun `a task has a description, kept when the note's content is rewritten, and given to its agent`() {
        val c = canvas().setNoteItemDetails(note, second, TaskDetails("User docs", "Cover install\nand upgrade")).canvas
        val item = c.n().item(second)!!
        assertEquals("User docs", item.text)
        assertEquals("User docs\n\nCover install\nand upgrade", item.task)
        assertEquals("Refund API", c.n().item(first)!!.task)
        assertEquals("User docs", c.setNoteItemDetails(note, second, TaskDetails("  ", "x")).canvas.n().item(second)!!.text, "a blank title keeps the old one")

        val rewritten = c.setNoteContent(note, "Ideas\n- [x] User docs\n- [ ] New").canvas.n()
        assertEquals("Cover install\nand upgrade", rewritten.items.first { it.text == "User docs" }.description)
    }

    @Test fun `a task has a result and a link, and the link goes to its agent too`() {
        val c = canvas().setNoteItemDetails(note, second, TaskDetails("Docs", "", " Done, see PR 12 ", " jira.example.com/browse/T-1 ")).canvas
        val item = c.n().item(second)!!
        assertEquals("Done, see PR 12", item.result)
        assertEquals("https://jira.example.com/browse/T-1", item.url, "a link without a scheme gets https")
        assertEquals("Docs\n\nLink: https://jira.example.com/browse/T-1", item.task)
        assertEquals("", c.setNoteItemDetails(note, second, TaskDetails("Docs", url = "  ")).canvas.n().item(second)!!.url)
    }

    @Test fun `a task moves to another place in the checklist`() {
        val third = NoteItemId("i_3")
        val c = canvas().addNoteItem(note, third, "Release").canvas
        fun order(x: Canvas) = x.n().items.map { it.text }
        assertEquals(listOf("Release", "Refund API", "Docs"), order(c.moveNoteItem(note, third, 0).canvas))
        assertEquals(listOf("Docs", "Refund API", "Release"), order(c.moveNoteItem(note, second, 0).canvas.moveNoteItem(note, first, 1).canvas))
        assertEquals(listOf("Docs", "Release", "Refund API"), order(c.moveNoteItem(note, first, 9).canvas))
        val moved = c.moveNoteItem(note, third, 0).canvas.n()
        assertTrue((moved.blocks.first() as NoteText).text.startsWith("Ideas"), "the text above the first task stays above it")
        assertIs<NoteText>(moved.blocks.last())
    }

    @Test fun `boards and notes share one stacking order`() {
        val c = canvas()
        val boardLayer = c.board(board)!!.layer
        assertTrue(c.n().layer > boardLayer, "a new note goes on top")
        val raised = c.bringToFront(board)
        assertTrue(raised.board(board)!!.layer > raised.n().layer, "a touched board comes above the note")
        assertEquals(raised, raised.bringToFront(board), "already on top: nothing changes")
        val back = raised.bringNoteToFront(note)
        assertTrue(back.n().layer > back.board(board)!!.layer)
        val other = NoteId("n_2")
        assertTrue(back.createNote(other, WorldPoint(0f, 0f)).canvas.note(other)!!.layer > back.n().layer)
    }

    // Use cases

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest fun tearDown() = scope.cancel()

    private fun canvases(start: Canvas): Canvases {
        val store = CanvasStore(object : CanvasRepository {
            override fun load() = start
            override fun save(canvas: Canvas) {}
        }, EventBus(), scope)
        return object : Canvases {
            override val active = store
            override fun of(project: ProjectId?) = if (project == null) store else null
            override fun holding(id: TerminalId) = store.takeIf { it.canvas.value.findWorkspace(id) != null }
        }
    }

    @Test fun `use cases report what did not work`() {
        val canvases = canvases(canvas())
        val created = assertNotNull(CreateNote(canvases)(text = "Todo"))
        assertNull(CreateNote(canvases)(project = ProjectId("p_other")))
        assertNotNull(AddNoteItem(canvases)(created, "Ship it"))
        assertNull(AddNoteItem(canvases)(created, "  "))
        assertNull(AddNoteItem(canvases)(NoteId("n_gone"), "x"))
        assertTrue(LinkNoteItem(canvases).link(note, first, term))
        assertFalse(LinkNoteItem(canvases).link(note, second, TerminalId("t_gone")))
        assertNull(RemoveNoteItem(canvases)(note, NoteItemId("i_gone")))
    }

    @Test fun `converting a line returns where the cursor goes`() {
        val canvases = canvases(canvas())
        val convert = ConvertNoteLine(canvases)
        val text = canvases.active.canvas.value.n().blocks.first().id
        val cursor = assertNotNull(convert.toItem(note, text, "Ideas\nShip", 1))
        assertEquals("Ship".length, cursor.offset)
        val back = assertNotNull(convert.toText(note, cursor.block))
        assertEquals(NoteCursor(text, "Ideas".length + 1), back)
    }

    @Test fun `selected lines become one task each, blank lines between them dropped`() {
        val c = Canvas().createNote(note, WorldPoint(0f, 0f), "Plan\n• Refund API\n\n- Docs\nlater").canvas
        val text = c.n().blocks.single().id
        val ids = listOf(first, second, NoteItemId("i_3"))
        val split = c.noteLinesToItems(note, text, "Plan\n• Refund API\n\n- Docs\nlater", 1, 3, ids).canvas.n()
        assertEquals(listOf("Plan", "Refund API", "Docs", "later"), split.blocks.map { it.text })
        assertEquals(listOf(first, second), split.items.map { it.id })
    }

    @Test fun `a task becomes a bulleted line, the cursor after its bullet`() {
        val canvases = canvases(canvas())
        val cursor = assertNotNull(ConvertNoteLine(canvases).toText(note, second, bullet = true))
        val blocks = canvases.active.canvas.value.n().blocks
        // It merges with the empty text block every note ends with.
        assertEquals(listOf("Ideas", "Refund API", "• Docs\n"), blocks.map { it.text })
        assertEquals(NoteCursor(second, Note.BULLET.length), cursor)
    }

    @Test fun `selected tasks become bulleted lines together, losing their links`() {
        val canvases = canvases(canvas().linkNoteItem(note, first, term).canvas)
        val cursor = assertNotNull(ConvertNoteLine(canvases).toText(note, listOf(second, first), bullet = true))
        val n = canvases.active.canvas.value.n()
        assertEquals(listOf("Ideas\n• Refund API\n• Docs\n"), n.blocks.map { it.text })
        assertTrue(n.items.isEmpty())
        assertEquals(NoteCursor(n.blocks.single().id, "Ideas\n".length + Note.BULLET.length), cursor)
    }

    @Test fun `converting several lines puts the cursor at the end of the last new task`() {
        val canvases = canvases(canvas())
        val text = canvases.active.canvas.value.n().blocks.first().id
        val cursor = assertNotNull(ConvertNoteLine(canvases).toItems(note, text, "Ideas\nShip\nTest", 1, 2))
        assertEquals("Test".length, cursor.offset)
        assertEquals(listOf("Ship", "Test", "Refund API", "Docs"), canvases.active.canvas.value.n().items.map { it.text })
    }
}
