package app.aerie.ui

import app.aerie.ui.canvas.TextEdit
import app.aerie.ui.canvas.selectedLines
import app.aerie.ui.canvas.toggleBullets
import kotlin.test.Test
import kotlin.test.assertEquals

class NoteBulletsTest {
    @Test fun `a cursor toggles the bullet of its own line and keeps its place`() {
        assertEquals(TextEdit("a\n• bc", 5, 5), toggleBullets("a\nbc", 3, 3))
        assertEquals(TextEdit("a\nbc", 3, 3), toggleBullets("a\n• bc", 5, 5))
    }

    @Test fun `a selection bullets every line it covers, blank ones aside, and then spans them`() {
        val text = "one\ntwo\n\nthree\nfour"
        // From inside "two" to inside "three".
        val edit = toggleBullets(text, 5, 11)
        assertEquals("one\n• two\n\n• three\nfour", edit.text)
        assertEquals(4 to "one\n• two\n\n• three".length, edit.start to edit.end)
    }

    @Test fun `when every selected line has a bullet they all lose it`() {
        assertEquals("• x\ny\nz", toggleBullets("• x\n• y\n• z", 4, 11).text)
        // Mixed lines: all get one.
        assertEquals("• y\n• z", toggleBullets("• y\nz", 0, 5).text)
    }

    @Test fun `a selection ending at the start of a line leaves that line out`() {
        assertEquals("• a\nb", toggleBullets("a\nb", 0, 2).text)
        assertEquals(0..0, selectedLines("a\nb", 0, 2))
        assertEquals(1..2, selectedLines("a\nb\nc", 3, 5))
    }
}
