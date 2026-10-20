package app.tasker.sessions

import app.tasker.sessions.domain.ScreenLine
import app.tasker.sessions.domain.StyledRun
import app.tasker.sessions.domain.StyledText
import kotlin.test.Test
import kotlin.test.assertEquals

class StyledTextTest {
    private val fg = 0xFFD8DEE4.toInt()
    private val bg = 0xFF16181D.toInt()
    private val red = 0xFFFF0000.toInt()

    @Test fun `coloured runs get colour codes, plain runs stay plain`() {
        val lines = listOf(
            ScreenLine(listOf(StyledRun("ok ", fg, bg), StyledRun("FAIL", red, bg, bold = true), StyledRun("   ", fg, bg))),
            ScreenLine(listOf(StyledRun("plain   ", fg, bg))),
        )
        assertEquals(
            "ok \u001b[0;1;38;2;255;0;0mFAIL\u001b[0m\nplain",
            StyledText.encode(lines, fg, bg),
        )
    }

    @Test fun `wide character fillers are not saved`() {
        val line = ScreenLine(listOf(StyledRun("日${ScreenLine.WIDE_FILLER}本${ScreenLine.WIDE_FILLER}", fg, bg)))
        assertEquals("日本", StyledText.encode(listOf(line), fg, bg))
    }

    @Test fun `only colour codes survive reading a saved file back`() {
        val saved = "\u001b[0;31mred\u001b[0m\u001b[2J\u001b[?1049h\u001b]0;title\u0007a\u0008b\tc\r\n\u009bd"
        assertEquals("\u001b[0;31mred\u001b[0mab\tc\nd", StyledText.sanitize(saved))
    }
}
