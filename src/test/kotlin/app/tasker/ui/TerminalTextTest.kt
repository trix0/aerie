package app.tasker.ui

import app.tasker.ui.terminal.linkAt
import app.tasker.ui.terminal.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalTextTest {
    @Test fun `a double-click selects a whole path or word`() {
        val line = "error in src/main/App.kt:12 (see log)"
        assertEquals(9..26, wordAt(line, 15))
        assertEquals(0..4, wordAt(line, 0))
        assertEquals(29..31, wordAt(line, 30)) // "see" without the bracket
        assertNull(wordAt(line, 5))
        assertNull(wordAt(line, 99))
    }

    @Test fun `links are found under the pointer without the sentence's punctuation`() {
        val line = "Open https://example.com/a?b=1. Or (https://en.wikipedia.org/wiki/Tasker_(app)) now"
        assertEquals("https://example.com/a?b=1", linkAt(line, 10))
        assertNull(linkAt(line, 30)) // the full stop after it
        assertEquals("https://en.wikipedia.org/wiki/Tasker_(app)", linkAt(line, 40))
        assertNull(linkAt(line, 2))
    }
}
