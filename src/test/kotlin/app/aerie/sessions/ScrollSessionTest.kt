package app.aerie.sessions

import app.aerie.sessions.application.RunningTerminal
import app.aerie.sessions.application.ScrollSession
import app.aerie.sessions.application.SendInput
import app.aerie.sessions.application.SessionRegistry
import app.aerie.sessions.application.StartSession
import app.aerie.sessions.application.TerminalListener
import app.aerie.sessions.application.TerminalRuntime
import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.TerminalSize
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollSessionTest {
    /** A terminal with [history] lines above its screen; output arrives by raising it. */
    private class FakeTerminal(var history: Int, var alternate: Boolean = false) : RunningTerminal {
        val written = StringBuilder()
        override fun write(text: String) { written.append(text) }
        override fun resize(size: TerminalSize) = Unit
        override fun snapshot() = history(0)
        override fun history(scrollback: Int): ScreenSnapshot {
            val h = if (alternate) 0 else history
            return ScreenSnapshot.empty().copy(scrolledBack = scrollback.coerceIn(0, h), history = h, alternateScreen = alternate)
        }
        override fun stop() = Unit
    }

    private val terminal = FakeTerminal(history = 100)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessions = SessionRegistry(
        object : TerminalRuntime {
            override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener) = terminal
        },
        EventBus(), Clock.System, scope,
    )
    private val id = TerminalId("t_1")
    private val scroll = ScrollSession(sessions)
    private val handle = StartSession(sessions)(id, "", "~")

    @AfterTest fun cleanUp() = scope.cancel()

    /** Waits for the registry's next refresh (it runs every 33-250 ms). */
    private fun refreshed(): ScreenSnapshot {
        Thread.sleep(400)
        return handle.view.value
    }

    @Test fun `scrolling shows the history, clamped, and typing returns to the live screen`() {
        scroll.by(id, 5)
        assertEquals(5, refreshed().scrolledBack)
        scroll.by(id, 500)
        assertEquals(100, refreshed().scrolledBack)
        scroll.by(id, -40)
        assertEquals(60, refreshed().scrolledBack)

        SendInput(sessions, Clock.System)(id, "x")
        assertEquals(0, refreshed().scrolledBack)
    }

    @Test fun `while scrolled up, new output does not move the view`() {
        scroll.by(id, 10)
        assertEquals(10, refreshed().scrolledBack)
        terminal.history = 103 // three lines of output pushed the screen up
        scroll.by(id, 0)
        assertEquals(13, refreshed().scrolledBack)
    }

    @Test fun `on the alternate screen the wheel sends arrow keys`() {
        terminal.alternate = true
        scroll.by(id, 0)
        refreshed()
        scroll.by(id, 2)
        scroll.by(id, -1)
        assertEquals("\u001b[A\u001b[A\u001b[B", terminal.written.toString())
    }
}
