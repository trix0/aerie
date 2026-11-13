package app.aerie.agents

import app.aerie.agents.domain.ClaudeScreen
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaudeScreenTest {
    @Test fun `claude's input box at the bottom counts, also in a shell workspace`() {
        // The bottom of a Shell workspace where the user ran `claude` (2026-11-13).
        val claude = listOf("", "", "─".repeat(80), "❯ open google.com in chrome", "─".repeat(80), "  ⏵⏵ auto mode on · 1 shell · ↓ to manage", "")
        assertTrue(ClaudeScreen.isShowing(claude))
    }

    @Test fun `a shell prompt does not count, nor a box that scrolled far up`() {
        assertFalse(ClaudeScreen.isShowing(listOf("PS C:\\Users\\ana> ls", "file.txt", "PS C:\\Users\\ana>")))
        val exited = listOf("─".repeat(20), "❯ old prompt") + List(15) { "output $it" } + "PS C:\\Users\\ana>"
        assertFalse(ClaudeScreen.isShowing(exited))
    }

    @Test fun `claude's box from before a restart does not count`() {
        val restored = listOf("─".repeat(80), "❯", "─".repeat(80), "  ⏵⏵ auto mode on · 1 shell", "── Output before the restart ──", "PS C:\\Users\\ana>")
        assertFalse(ClaudeScreen.isShowing(restored))
    }
}
