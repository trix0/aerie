package app.tasker.canvas

import app.tasker.canvas.application.AddNoteItem
import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.application.CanvasStore
import app.tasker.canvas.application.Canvases
import app.tasker.canvas.application.CreateNote
import app.tasker.canvas.application.LinkNoteItem
import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.CanvasEvent
import app.tasker.canvas.domain.Note
import app.tasker.canvas.domain.TerminalConfig
import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteTest {
    private val board = BoardId("a_impl")
    private val term = TerminalId("t_1")
    private val note = NoteId("n_1")
    private val first = NoteItemId("i_1")
    private val second = NoteItemId("i_2")

    private fun canvas() = Canvas()
        .createBoard(board, "Implementing", WorldPoint(0f, 0f)).canvas
        .addWorkspace(board, term, "Refund API", TerminalConfig("claude", "~/repo")).canvas
        .createNote(note, WorldPoint(1000f, 0f), "Ideas\n\n").canvas
        .addNoteItem(note, first, "Refund API").canvas
        .addNoteItem(note, second, "Docs").canvas

    @Test fun `a new note keeps its text without trailing blank lines`() {
        val change = Canvas().createNote(note, WorldPoint(5f, 6f), "  Plan\nmore  \n\n")
        assertEquals("  Plan\nmore", change.canvas.note(note)!!.text)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteCreated(note)), change.events)
    }

    @Test fun `items are added in order or at an index, one line each`() {
        val third = NoteItemId("i_3")
        val c = canvas().addNoteItem(note, third, "  Write\n tests ", index = 0).canvas
        assertEquals(listOf(third, first, second), c.note(note)!!.items.map { it.id })
        assertEquals("Write tests", c.note(note)!!.item(third)!!.text)
    }

    @Test fun `blank item text adds or changes nothing`() {
        val c = canvas()
        assertEquals(c, c.addNoteItem(note, NoteItemId("i_x"), " \n ").canvas)
        val edit = c.editNoteItem(note, first, "   ")
        assertEquals(c, edit.canvas)
        assertTrue(edit.events.isEmpty())
    }

    @Test fun `editing text and items emits NoteEdited`() {
        val c = canvas()
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteEdited(note)), c.editNoteText(note, "New").events)
        assertEquals(listOf<CanvasEvent>(CanvasEvent.NoteEdited(note)), c.setNoteItemDone(note, first, true).events)
        assertEquals("API", c.editNoteItem(note, first, "API").canvas.note(note)!!.item(first)!!.text)
        assertEquals(listOf(second), c.removeNoteItem(note, first).canvas.note(note)!!.items.map { it.id })
    }

    @Test fun `ticking an item that is already ticked changes nothing`() {
        val c = canvas().setNoteItemDone(note, first, true).canvas
        assertTrue(c.setNoteItemDone(note, first, true).events.isEmpty())
    }

    @Test fun `moving and resizing are not edits and keep a minimum size`() {
        val c = canvas()
        val moved = c.moveNote(note, WorldPoint(-40f, 30f))
        assertTrue(moved.events.isEmpty())
        assertEquals(WorldPoint(-40f, 30f), moved.canvas.note(note)!!.bounds.origin)
        val tiny = c.setNoteBounds(note, WorldRect(0f, 0f, 10f, 10f)).canvas.note(note)!!.bounds
        assertEquals(Note.MIN_SIZE, tiny.size)
    }

    @Test fun `an item links only to a workspace on the canvas`() {
        val c = canvas()
        val linked = c.linkNoteItem(note, first, term)
        assertEquals(term, linked.canvas.note(note)!!.item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemLinked(note, first, term) in linked.events)
        assertEquals(c, c.linkNoteItem(note, first, TerminalId("t_gone")).canvas)
        val unlinked = linked.canvas.unlinkNoteItem(note, first)
        assertNull(unlinked.canvas.note(note)!!.item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemUnlinked(note, first, term) in unlinked.events)
    }

    @Test fun `removing a workspace unlinks its items but keeps them`() {
        val c = canvas().linkNoteItem(note, first, term).canvas.setNoteItemDone(note, first, true).canvas
        val change = c.removeWorkspace(term)
        val item = change.canvas.note(note)!!.item(first)!!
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
        assertNull(change.canvas.note(note)!!.item(first)!!.workspace)
        assertTrue(CanvasEvent.NoteItemUnlinked(note, first, term) in change.events)
    }

    @Test fun `a note without a position goes right of boards and notes`() {
        val c = canvas()
        val spot = c.freeSpotForNote()
        val right = c.note(note)!!.bounds.let { it.x + it.width }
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
        val file = File.createTempFile("tasker-notes", ".json").also { it.deleteOnExit() }
        val original = canvas().linkNoteItem(note, first, term).canvas.setNoteItemDone(note, second, true).canvas
            .editNoteText(note, "Line \"one\"\nline two").canvas
        JsonCanvasRepository(file).save(original)
        assertEquals(original, JsonCanvasRepository(file).load())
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
    }
}
