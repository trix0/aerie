package app.aerie.tasks

import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskEdit
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskNaming
import app.aerie.tasks.domain.TaskOrigin
import app.aerie.tasks.domain.TaskRow
import app.aerie.tasks.domain.TaskState
import app.aerie.tasks.domain.TaskText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskListTest {
    private val day = 24L * 60 * 60 * 1000

    private fun TaskList.plus(title: String, now: Long = 0L): TaskList = add(title, now).first

    @Test fun `numbers count up from 1 and are never issued again, also after a delete`() {
        var list = TaskList().plus("a").plus("b").plus("c")
        assertEquals(listOf(1, 2, 3), list.tasks.map { it.number })
        list = list.delete(3, now = 5)
        val (after, task) = list.add("d", 6)
        assertEquals(4, task.number)
        assertEquals(listOf(1, 2, 4), after.tasks.map { it.number })
        assertEquals(listOf(3), after.deleted.map { it.number }) // kept, hidden
        assertEquals(5L, after.deleted.single().deletedAt)
    }

    @Test fun `a task from another system cannot be deleted, only parked`() {
        val (list, task) = TaskList().add("from the meeting", 0, origin = TaskOrigin("meeting", "row-4"))
        assertFailsWith<TaskException> { list.delete(task.number, 1) }
        assertEquals(TaskState.Parked, list.close(task.number, TaskState.Parked, "reassigned", 1).task(1)!!.state)
    }

    @Test fun `closing again updates the note and keeps the old one, reopening keeps it too`() {
        var list = TaskList().plus("fix login").close(1, TaskState.Done, "fixed the token refresh", now = 10)
        list = list.close(1, TaskState.Done, "fixed the token refresh; the retry was left out on purpose", now = 20)
        var t = list.task(1)!!
        assertEquals("fixed the token refresh; the retry was left out on purpose", t.note)
        assertEquals(listOf("fixed the token refresh"), t.noteHistory.map { it.note })
        assertEquals(10L, t.closedAt) // same state: still closed when it was

        list = list.close(1, TaskState.Done, "", now = 30) // a blank note keeps the note
        assertEquals("fixed the token refresh; the retry was left out on purpose", list.task(1)!!.note)

        list = list.reopen(1)
        t = list.task(1)!!
        assertEquals(TaskState.Open, t.state)
        assertEquals("", t.note)
        assertNull(t.closedAt)
        assertEquals(2, t.noteHistory.size)
        assertEquals(TaskState.Done, t.noteHistory.last().state)
    }

    @Test fun `closing as open is refused`() {
        assertFailsWith<TaskException> { TaskList().plus("a").close(1, TaskState.Open, "", 0) }
    }

    @Test fun `closed tasks drop out 14 days after closing unless shown`() {
        val list = TaskList().plus("old").plus("new").plus("open")
            .close(1, TaskState.Done, "x", now = 0).close(2, TaskState.Parked, "y", now = 10 * day)
        val shown = list.visibleBlocks(now = 15 * day, showClosed = false).map { (it as TaskRow).task.number }
        assertEquals(listOf(2, 3), shown)
        assertEquals(3, list.visibleBlocks(now = 15 * day, showClosed = true).size)
    }

    @Test fun `text between tasks keeps its place and deleting a task between two texts merges them`() {
        var list = TaskList().addText("x1", "Monday").plus("a")
        list = list.addText("x2", "Later").plus("b")
        assertEquals(listOf("x1", "#1", "x2", "#2"), list.blocks.map { it.key })
        list = list.add("between", 0, after = "x1").first
        assertEquals(listOf("x1", "#3", "#1", "x2", "#2"), list.blocks.map { it.key })
        list = list.delete(3, 1).delete(1, 1)
        assertEquals("Monday\nLater", (list.blocks.first() as TaskText).text)
        assertEquals(listOf("x1", "#2"), list.blocks.map { it.key })
    }

    @Test fun `tasks and text are rearranged, and text left next to text becomes one`() {
        var list = TaskList().plus("a").addText("x1", "Notes").plus("b")
        assertEquals(listOf("#1", "x1", "#2"), list.blocks.map { it.key })
        list = list.move("#2", 0)
        assertEquals(listOf("#2", "#1", "x1"), list.blocks.map { it.key })
        list = list.move("x1", 0)
        assertEquals(listOf("x1", "#2", "#1"), list.blocks.map { it.key })
        list = list.addText("x2", "More").move("#2", 3)
        assertEquals(listOf("x1", "#1", "x2", "#2"), list.blocks.map { it.key })
        list = list.move("#1", 3)
        assertEquals(listOf("x1", "#2", "#1"), list.blocks.map { it.key })
        assertEquals("Notes\nMore", (list.blocks.first() as TaskText).text)
    }

    @Test fun `rewording a task keeps its number and everything on it`() {
        val list = TaskList().plus("fix login").close(1, TaskState.Done, "done", 1)
            .edit(1, TaskEdit(title = "Fix the login\nbug", verdict = "token\nexpired", links = listOf(" jira.example.com/browse/ABC-1 ", "")))
        val t = list.task(1)!!
        assertEquals("Fix the login bug", t.title)
        assertEquals("token expired", t.verdict)
        assertEquals(listOf("https://jira.example.com/browse/ABC-1"), t.links)
        assertEquals("done", t.note)
    }

    @Test fun `import keeps numbers, reserves the skipped ones and starts after the highest`() {
        val tasks = listOf(Task(2, "two", added = 0), Task(5, "five", added = 0, state = TaskState.Done, note = "n", closedAt = 1))
        val list = TaskList().imported(tasks, reserve = setOf(3, 62), nextAtLeast = 10)
        assertEquals(63, list.next)
        assertEquals(listOf(2, 5), list.tasks.map { it.number })
        assertEquals(setOf(3, 62), list.reserved)

        // A reserved number comes back once, for the task it belonged to; new tasks never get it.
        val (withThree, three) = list.add("three again", 0, number = 3, origin = TaskOrigin("meeting"))
        assertEquals(3, three.number)
        assertEquals(63, withThree.next)
        assertFailsWith<TaskException> { withThree.add("again", 0, number = 3) }
        assertFailsWith<TaskException> { withThree.add("never issued", 0, number = 4) }
        assertEquals(63, withThree.add("new", 0).second.number)

        assertFailsWith<TaskException> { withThree.imported(emptyList(), emptySet()) } // only into a board that never issued
        assertFailsWith<TaskException> { TaskList().imported(tasks, reserve = setOf(2)) }
    }

    @Test fun `find matches the id, any alias, or words of the title`() {
        val list = TaskList().plus("Fix login timeout").add("Refund API", 0, aliases = listOf("MEET-17")).first
        assertEquals(1, list.find("T-1", "T").single().number)
        assertEquals(1, list.find("t-1", "T").single().number)
        assertEquals(2, list.find("meet-17", "T").single().number)
        assertEquals(1, list.find("login fix", "T").single().number)
        assertTrue(list.find("nothing", "T").isEmpty())
    }

    @Test fun `the slug is kept with every name the task was worked under`() {
        val list = TaskList().plus("a").setSlug(1, "abc-1").setSlug(1, null).setSlug(1, "abc-1-again")
        assertEquals("abc-1-again", list.task(1)!!.slug)
        assertEquals(listOf("abc-1", "abc-1-again"), list.task(1)!!.workedUnder)
    }

    @Test fun `the prefix can change only before any number was issued`() {
        assertFalse(TaskList().hasIssued)
        assertTrue(TaskList().plus("a").hasIssued)
        assertTrue(TaskList().plus("a").delete(1, 0).hasIssued)
    }

    @Test fun `prefixes are cleaned and checked`() {
        assertEquals("T", TaskBoardSpec.cleanPrefix("T"))
        assertEquals("T", TaskBoardSpec.cleanPrefix("t-number"))
        assertEquals("INT", TaskBoardSpec.cleanPrefix(" int- "))
        assertEquals("B2", TaskBoardSpec.cleanPrefix("B2-7"))
        assertNull(TaskBoardSpec.cleanPrefix(""))
        assertNull(TaskBoardSpec.cleanPrefix("7"))
        assertNull(TaskBoardSpec.cleanPrefix("T X"))
        assertNull(TaskBoardSpec.cleanPrefix("ABCDEFGHIJK"))
    }

    @Test fun `a workspace name comes from the Jira key, else the title without the task id`() {
        val withKey = Task(7, "Fix login", added = 0, links = listOf("https://jira.example.com/browse/ABC-123"))
        assertEquals("ABC-123", TaskNaming.nameSource(withKey, "T"))
        val plain = Task(7, "T-7 · Fix login", added = 0)
        assertEquals("Fix login", TaskNaming.nameSource(plain, "T"))
        val ownIdOnly = Task(7, "Look at T-7 again", added = 0)
        assertNull(TaskNaming.jiraKey(ownIdOnly, "T"))
    }
}
