package app.aerie.ui

import app.aerie.ui.terminal.TerminalLink
import app.aerie.ui.terminal.linkAt
import app.aerie.ui.terminal.linksIn
import app.aerie.ui.terminal.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalTextTest {
    private fun screenLine(vararg texts: String) =
        app.aerie.sessions.domain.ScreenLine(texts.map { app.aerie.sessions.domain.StyledRun(it, 0, 0) })

    @Test fun `links after a wide character are found at the cells they are drawn in`() {
        val f = app.aerie.sessions.domain.ScreenLine.WIDE_FILLER
        // Claude Code's dot, which JediTerm puts in two cells, then a link from column 3 on.
        val line = screenLine("⏺$f ", "see https://a.io")
        assertEquals(listOf(TerminalLink(7..18, "https://a.io")), app.aerie.ui.terminal.linksOn(line))
        assertEquals("https://a.io", linkAt(line, 7))
        assertNull(linkAt(line, 6))
        assertEquals(3..5, wordAt(line, 4)) // "see"
        assertEquals(0..1, wordAt(line, 1)) // both cells of the dot
    }

    @Test fun `a line without wide characters keeps its columns`() {
        val line = screenLine("go https://a.io now")
        assertEquals(listOf(TerminalLink(3..14, "https://a.io")), app.aerie.ui.terminal.linksOn(line))
        assertEquals(16..18, wordAt(line, 17))
    }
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

    @Test fun `every link on a line is found, for underlining`() {
        val line = "see http://a.io/x, and https://b.io."
        assertEquals(listOf(TerminalLink(4..16, "http://a.io/x"), TerminalLink(23..34, "https://b.io")), linksIn(line))
        assertEquals(emptyList(), linksIn("no links here"))
    }
}
