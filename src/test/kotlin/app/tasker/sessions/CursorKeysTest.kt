package app.tasker.sessions

import app.tasker.sessions.domain.CursorKeys
import kotlin.test.Test
import kotlin.test.assertEquals

class CursorKeysTest {
    @Test fun `in application mode arrows, Home and End are sent as ESC O`() {
        assertEquals("\u001bOA\u001bOA", CursorKeys.toApplicationMode("\u001b[A\u001b[A"))
        assertEquals("\u001bOH\u001bOF\u001bOD", CursorKeys.toApplicationMode("\u001b[H\u001b[F\u001b[D"))
    }

    @Test fun `keys with modifiers and other text stay as they are`() {
        assertEquals("\u001b[1;5A", CursorKeys.toApplicationMode("\u001b[1;5A"))
        assertEquals("ls -la\r", CursorKeys.toApplicationMode("ls -la\r"))
    }
}
